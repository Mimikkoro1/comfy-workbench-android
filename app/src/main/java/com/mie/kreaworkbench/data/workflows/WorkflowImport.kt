package com.mie.kreaworkbench.data.workflows

import androidx.annotation.VisibleForTesting
import com.mie.kreaworkbench.KreaApp
import com.mie.kreaworkbench.R
import com.mie.kreaworkbench.data.api.strings
import com.mie.kreaworkbench.ui.locale.known
import com.mie.kreaworkbench.ui.locale.str
import org.json.JSONArray
import org.json.JSONObject

/**
 * 工作流导入的数据层：文件判型、spec 读取、校验（对应 PC workflow_validator 规则）、
 * 路 B 的 infer_spec 移植。全部纯函数，不碰网络不碰存储。
 */

enum class FileKind { DEFINITION, API_WORKFLOW, UI_WORKFLOW, UNKNOWN }

class ImportParseException(message: String) : Exception(message)

@VisibleForTesting
internal val KNOWN_TYPES = setOf(
    "text", "prompt_pool", "select", "model", "int", "int_random",
    "float", "bool", "image_sizes", "file:image", "file:video",
)

/** 按内容判断文件类型（PC 上工作流和定义同名，不能按文件名）。 */
fun classifyFile(name: String, text: String): Pair<FileKind, JSONObject> {
    val json = try {
        JSONObject(text)
    } catch (e: Exception) {
        val app = KreaApp.instance
        throw ImportParseException(app.str(R.string.err_bad_json, name, e.message ?: app.str(R.string.err_parse)))
    }
    return when {
        json.has("user_facing_inputs") && json.optJSONArray("user_facing_inputs") != null -> FileKind.DEFINITION to json
        isUiWorkflow(json) -> FileKind.UI_WORKFLOW to json
        isApiWorkflow(json) -> FileKind.API_WORKFLOW to json
        else -> FileKind.UNKNOWN to json
    }
}

/** ComfyUI 普通保存的「界面格式」：顶层 nodes 是数组，并且带 links 或 last_node_id。 */
fun isUiWorkflow(json: JSONObject): Boolean =
    json.optJSONArray("nodes") != null && (json.has("links") || json.has("last_node_id"))

/** API 格式工作流：顶层对象，至少一个值是带 class_type 和 inputs 的对象。 */
fun isApiWorkflow(json: JSONObject): Boolean {
    val keys = json.keys()
    while (keys.hasNext()) {
        val node = json.optJSONObject(keys.next()) ?: continue
        if (node.has("class_type") && node.has("inputs")) return true
    }
    return false
}

// ---------- spec 读取助手（未知键原样保留在 JSONObject 里，只按已知键取值） ----------

object Specs {
    /** r62：提示词输入上限（旧定义里的 max_chars 小于此值时按此值兜底）。 */
    const val TEXT_MAX_CHARS = 12000

    fun nodeId(o: JSONObject): String = o.optString("node_id")
    fun field(o: JSONObject): String = o.optString("field")
    fun key(o: JSONObject): String = "${nodeId(o)}|${field(o)}"
    fun type(o: JSONObject): String = o.optString("type", "text")
    fun label(o: JSONObject): String = o.optString("label").ifBlank { field(o) }
    fun nodeTitle(o: JSONObject): String = o.optString("node_title")
    fun tier(o: JSONObject): String = o.optString("tier", "basic")

    /**
     * r60：行主标题显示规则——参数字段名优先，节点标题只留在导入页分组头。
     * label 为空 / 等于字段名 / 等于「节点标题 · 字段」/ 以「 · 字段」结尾（导入自动生成的痕迹，
     * 含 node_title 已被 buildDefinition 剥掉的旧定义）都显示字段名；其余视为用户改名或人工短名，原样显示。
     * 导入页与生成页共用这一份，旧定义不必重新导入。
     */
    fun displayFieldLabel(label: String, field: String, nodeTitle: String = ""): String {
        val trimmed = label.trim()
        if (trimmed.isBlank() || trimmed == field) return field
        if (nodeTitle.isNotBlank() && trimmed == "$nodeTitle · $field") return field
        if (trimmed.endsWith(" · $field")) return field
        return trimmed
    }

    /** 模型类 spec 的展示优先级。定义里经常没有 class_type，所以同时看字段名和标签。 */
    fun modelTier(o: JSONObject): Int = modelDisplayOrder(o)
    fun help(o: JSONObject): String = o.optString("help")
    fun exampleKey(o: JSONObject): String = o.optString("example_key")
    fun maxChars(o: JSONObject): Int = maxOf(o.optInt("max_chars", TEXT_MAX_CHARS), TEXT_MAX_CHARS)
    fun randomDefault(o: JSONObject): Boolean = o.optBoolean("random_default", false)
    fun allowCustom(o: JSONObject): Boolean = o.optBoolean("allow_custom", false)

    fun min(o: JSONObject): Double? = if (o.has("min")) o.optDouble("min") else null
    fun max(o: JSONObject): Double? = if (o.has("max")) o.optDouble("max") else null
    fun step(o: JSONObject): Double? = if (o.has("step")) o.optDouble("step") else null

    fun defaultText(o: JSONObject): String = when (val d = o.opt("default")) {
        null -> ""
        is String -> d
        is JSONArray -> buildString {
            for (i in 0 until d.length()) {
                if (i > 0) append("\n")
                append(d.optString(i))
            }
        }
        else -> d.toString()
    }

    fun defaultNumber(o: JSONObject): Double = when (val d: Any? = o.opt("default")) {
        is Number -> d.toDouble()
        is String -> d.toDoubleOrNull() ?: 0.0
        else -> 0.0
    }

    fun defaultBool(o: JSONObject): Boolean = o.optBoolean("default", false)

    /** image_sizes 的 default 可能是 "WxH" 字符串或 ["WxH", ...] 数组。 */
    fun defaultSizes(o: JSONObject): List<String> = when (val d: Any? = o.opt("default")) {
        is String -> if (d.isBlank()) emptyList() else listOf(d.trim())
        is JSONArray -> buildList {
            for (i in 0 until d.length()) {
                val s = d.optString(i).trim()
                if (s.isNotBlank()) add(s)
            }
        }
        else -> emptyList()
    }

    /** select 的 choices：字符串数组或 {label,value} 数组，统一成 label→value。 */
    fun choices(o: JSONObject): List<Pair<String, String>> {
        val arr = o.optJSONArray("choices") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                when (val v = arr.opt(i)) {
                    is String -> add(v to v)
                    is JSONObject -> {
                        val label = v.optString("label").ifBlank { v.optString("value") }
                        add(label to v.optString("value"))
                    }
                }
            }
        }
    }

    /** image_sizes 的 presets：{label, value:"WxH"} 数组。 */
    fun sizePresets(o: JSONObject): List<Pair<String, String>> {
        val arr = o.optJSONArray("presets") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val value = p.optString("value")
                if (value.isNotBlank()) add(p.optString("label").ifBlank { value } to value)
            }
        }
    }

    /** 自定义宽高的夹紧范围：min/max_width/height，缺省 256..8192（旧存档 2560 上限同步放宽到 8192，满足 16MP 直出）。 */
    fun widthRange(o: JSONObject): IntRange {
        val lo = (if (o.has("min_width")) o.optInt("min_width", 256) else o.optInt("min", 256)).coerceAtLeast(16)
        val rawHi = (if (o.has("max_width")) o.optInt("max_width", 8192) else o.optInt("max", 8192))
        val hi = if (rawHi == 2560) 8192 else rawHi
        return lo..hi.coerceAtLeast(lo)
    }

    fun heightRange(o: JSONObject): IntRange {
        val lo = (if (o.has("min_height")) o.optInt("min_height", 256) else o.optInt("min", 256)).coerceAtLeast(16)
        val rawHi = (if (o.has("max_height")) o.optInt("max_height", 8192) else o.optInt("max", 8192))
        val hi = if (rawHi == 2560) 8192 else rawHi
        return lo..hi.coerceAtLeast(lo)
    }

    /** mirror_to / also_patch 的附加写入目标（统一按 [{node_id, field}] 读）。 */
    fun extraTargets(o: JSONObject): List<Pair<String, String>> {
        val arr = o.optJSONArray("mirror_to") ?: o.optJSONArray("also_patch") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val nid = t.optString("node_id")
                val f = t.optString("field")
                if (nid.isNotBlank() && f.isNotBlank()) add(nid to f)
            }
        }
    }

    /** fixed_patches：{node_id: {field: value}}。 */
    fun fixedPatches(wf: JSONObject): List<Triple<String, String, Any?>> = buildList {
        val fp = wf.optJSONObject("fixed_patches") ?: return@buildList
        val keys = fp.keys()
        while (keys.hasNext()) {
            val nid = keys.next()
            val fields = fp.optJSONObject(nid) ?: continue
            val fk = fields.keys()
            while (fk.hasNext()) {
                val f = fk.next()
                add(Triple(nid, f, fields.opt(f)))
            }
        }
    }
}

// ---------- 输出类型（round6：image | text | video） ----------

/** class_type 去掉「|」及其后面的部分（ShowAnything|Mie → ShowAnything）。 */
fun baseClass(classType: String): String = classType.substringBefore('|').trim()

/**
 * 模型和采样页的固定顺序：扩散模型 0、文本编码器 1、VAE 2、LoRA 3，其余 4。
 * class_type 优先（spec 上有，或从工作流节点补）；没有就看字段名和标签。
 * 视觉编码器不算文本编码器。
 */
fun modelDisplayOrder(spec: JSONObject, workflow: JSONObject? = null): Int {
    val fromNode = workflow?.optJSONObject(Specs.nodeId(spec))?.optString("class_type").orEmpty()
    val cls = baseClass(spec.optString("class_type").ifBlank { fromNode }).lowercase()
    val field = Specs.field(spec).lowercase()
    val label = Specs.label(spec).lowercase()
    val vision = "vision" in cls || "clip_vision" in field || "视觉" in label
    if (vision) return 4
    val diffusion = cls in DIFFUSION_CLASSES ||
        field in setOf("unet_name", "ckpt_name") ||
        "扩散" in label || "diffusion" in label
    if (diffusion) return 0
    val text = cls in TEXT_ENCODER_CLASSES ||
        field == "clip_name" || field.startsWith("clip_name") ||
        "文本编码" in label || "text encoder" in label
    if (text) return 1
    val vae = cls == "vaeloader" || field == "vae_name" || label == "vae" || label.endsWith(" vae")
    if (vae) return 2
    val lora = "lora" in cls || field == "lora_name" || field == "lora" || "lora" in label
    if (lora) return 3
    return 4
}

private val DIFFUSION_CLASSES = setOf(
    "unetloader",
    "unetloadergguf",
    "checkpointloadersimple",
    "checkpointloader",
)

private val TEXT_ENCODER_CLASSES = setOf(
    "cliploader",
    "cliploadergguf",
    "dualcliploader",
    "triplecliploader",
)

private val TEXT_OUTPUT_CLASSES = setOf("ShowAnything", "ShowText", "PreviewAny", "ShowString")
private val VIDEO_OUTPUT_CLASSES = setOf("VHS_VideoCombine", "SaveVideo", "SaveWEBM")

/** 文本输出节点 id 列表（class 基名匹配）。 */
fun textOutputNodes(wf: JSONObject): List<String> = outputNodesOf(wf, TEXT_OUTPUT_CLASSES)

/** 视频输出节点 id 列表（class 基名匹配）。 */
fun videoOutputNodes(wf: JSONObject): List<String> = outputNodesOf(wf, VIDEO_OUTPUT_CLASSES)

private fun outputNodesOf(wf: JSONObject, classes: Set<String>): List<String> = buildList {
    val keys = wf.keys()
    while (keys.hasNext()) {
        val nid = keys.next()
        val node = wf.optJSONObject(nid) ?: continue
        if (baseClass(node.optString("class_type")) in classes) add(nid)
    }
}

/** 按输出节点推断类型：video > text > image。 */
fun inferOutputKind(wf: JSONObject): String = when {
    videoOutputNodes(wf).isNotEmpty() -> "video"
    textOutputNodes(wf).isNotEmpty() -> "text"
    else -> "image"
}

/** definition 的输出类型：kwb_output 优先 → output_kind → 默认 image（旧定义）。 */
fun outputKindOf(defJson: JSONObject): String {
    val k = defJson.optString("kwb_output")
    if (k in setOf("image", "text", "video")) return k
    val kind = defJson.optString("output_kind")
    if (kind in setOf("image", "text", "video")) return kind
    return "image"
}

/** 抽卡只服务文生图：输出是图片，且没有任何参考图 / 参考视频槽（file:image / file:video）。
 * 图生图、视频、打标（文本输出）以及其它输出类型一律 false。抽卡控件只许问这一个函数。 */
fun isTextToImageWorkflow(outputKind: String, specs: Iterable<JSONObject>): Boolean {
    if (outputKind != "image") return false
    for (spec in specs) {
        val t = Specs.type(spec)
        if (t == "file:image" || t == "file:video") return false
    }
    return true
}

/** 视频尺寸「保持参考图原始分辨率」。不是 WxH，parseSizes 会跳过。 */
const val VIDEO_SIZE_SOURCE = "source"

/** 视频「自定义尺寸」的默认值：720P。 */
const val VIDEO_SIZE_720P = "1280x720"

/** 生成页输出尺寸说明（图片：预设或自定义）。结尾不加标点。 */
const val HELP_OUTPUT_SIZE = "可选预设尺寸，或填入自定义尺寸"

/** 视频没有预设尺寸，和图片共用 image_sizes 的说明位时用这句。 */
const val HELP_OUTPUT_SIZE_VIDEO = "填入自定义尺寸，或保持参考图原始分辨率。"

/** 生成页种子说明，对应「随机 / 固定」两个按钮。 */
const val HELP_SEED = "选「随机」每张图自动换种子；选「固定」使用上面的数值。"

private const val HELP_OUTPUT_SIZE_OLD = "勾选多个预设尺寸，或填自定义宽×高（每个尺寸出一张图）。"
/** 上一版输出尺寸说明，末尾多了句号。已导入的定义里可能还是这句。 */
private const val HELP_OUTPUT_SIZE_DOT = "可选预设尺寸，或填入自定义尺寸。"
private const val HELP_SEED_OLD = "勾上「随机」则每张图各自随机；不勾则用固定数值。"

private fun isImageOutputSizeHelp(help: String): Boolean =
    help == HELP_OUTPUT_SIZE || help == HELP_OUTPUT_SIZE_OLD || help == HELP_OUTPUT_SIZE_DOT

/**
 * 生成页展示用的说明。已导入的定义里若还是旧句，这里换成新句，不改存盘内容。
 * 视频的尺寸说明若仍是图片那句（旧句、带句号的上一版，或新句），换成没有预设的说法。
 */
fun shownHelp(spec: JSONObject, outputKind: String): String {
    val help = Specs.help(spec)
    if (Specs.type(spec) == "image_sizes" && outputKind == "video" && isImageOutputSizeHelp(help)) {
        return HELP_OUTPUT_SIZE_VIDEO
    }
    return when (help) {
        HELP_OUTPUT_SIZE_OLD, HELP_OUTPUT_SIZE_DOT -> HELP_OUTPUT_SIZE
        HELP_SEED_OLD -> HELP_SEED
        else -> help
    }
}

/** 原始分辨率的提醒线：spec 写了 max_width/max_height 就用它，否则 1280（720P 长边）。 */
fun videoSourceWarnLimit(spec: JSONObject): Pair<Int, Int> {
    val w = if (spec.has("max_width")) spec.optInt("max_width", 1280).coerceAtLeast(16) else 1280
    val h = if (spec.has("max_height")) spec.optInt("max_height", 1280).coerceAtLeast(16) else 1280
    return w to h
}

// ---------- 校验（PC workflow_validator 规则，列出全部问题） ----------

/**
 * 统计 user_facing_inputs 里每种文件槽的数量：{"file:image": n, "file:video": m}，
 * 没有的键为 0。纯函数，validateDefinition 与单测共用。
 */
fun fileSlotCounts(specs: JSONArray?): Map<String, Int> {
    val counts = linkedMapOf("file:image" to 0, "file:video" to 0)
    if (specs != null) {
        for (i in 0 until specs.length()) {
            val spec = specs.optJSONObject(i) ?: continue
            when (Specs.type(spec)) {
                "file:image", "file:video" -> counts[Specs.type(spec)] = (counts.getValue(Specs.type(spec))) + 1
            }
        }
    }
    return counts
}

/** 返回全部问题；空列表 = 通过。defJson 定义、wfJson API 工作流。 */
fun validateDefinition(defJson: JSONObject, wfJson: JSONObject): List<String> {
    val problems = mutableListOf<String>()
    val app = KreaApp.instance

    when (outputKindOf(defJson)) {
        "text" -> if (textOutputNodes(wfJson).isEmpty()) {
            problems.add(app.str(R.string.err_no_text_node))
        }
        "video" -> if (videoOutputNodes(wfJson).isEmpty()) {
            problems.add(app.str(R.string.err_no_video_node))
        }
        else -> if (imageSaverNodes(wfJson).isEmpty()) {
            // 出图节点：支持 SaveImage / SaveImageAdvanced / PreviewImage（含模糊兜底）
            problems.add(app.str(R.string.err_no_image_node))
        }
    }

    val specs = defJson.optJSONArray("user_facing_inputs")
    if (specs == null || specs.length() == 0) {
        problems.add(app.str(R.string.err_no_inputs))
        return problems
    }

    val slotCounts = fileSlotCounts(specs)
    val unsupported = mutableListOf<String>()
    for (i in 0 until specs.length()) {
        val spec = specs.optJSONObject(i) ?: continue
        val label = app.known(Specs.label(spec))
        val type = Specs.type(spec)
        val nid = Specs.nodeId(spec)
        val field = Specs.field(spec)

        if (type !in KNOWN_TYPES) {
            unsupported.add(app.str(R.string.err_bad_type, label, type))
            continue
        }

        val node = wfJson.optJSONObject(nid)
        if (node == null) {
            problems.add(app.str(R.string.err_node_missing, label, nid))
            continue
        }
        val inputs = node.optJSONObject("inputs") ?: JSONObject()
        if (type == "image_sizes") {
            // field 固定叫 sizes，实际改的是 width/height/batch_size
            if (!inputs.has("width") || !inputs.has("height")) {
                problems.add(app.str(R.string.err_node_no_size, label, nid))
            }
        } else if (!inputs.has(field)) {
            problems.add(app.str(R.string.err_node_no_field, label, nid, field))
        }
        for ((tnid, tfield) in Specs.extraTargets(spec)) {
            val tnode = wfJson.optJSONObject(tnid)
            if (tnode == null) {
                problems.add(app.str(R.string.err_extra_missing, label, tnid))
                continue
            }
            if (tnode.optJSONObject("inputs")?.has(tfield) != true) {
                problems.add(app.str(R.string.err_extra_no_field, label, tnid, tfield))
            }
        }
    }
    if (slotCounts.getValue("file:image") > 1) {
        problems.add(app.str(R.string.err_one_image, slotCounts.getValue("file:image")))
    }
    if (slotCounts.getValue("file:video") > 1) {
        problems.add(app.str(R.string.err_one_video, slotCounts.getValue("file:video")))
    }
    if (unsupported.isNotEmpty()) {
        problems.add(app.str(R.string.err_unsupported_types, unsupported.joinToString(app.str(R.string.list_sep))))
    }

    // fixed_patches 的节点必须存在（fixed_patches 是定义的顶层键，PC runner 同位置）
    for ((nid, field, _) in Specs.fixedPatches(defJson)) {
        if (wfJson.optJSONObject(nid) == null) {
            problems.add(app.str(R.string.err_patch_missing, nid))
        } else if (wfJson.optJSONObject(nid)?.optJSONObject("inputs")?.has(field) != true) {
            problems.add(app.str(R.string.err_patch_no_field, nid, field))
        }
    }
    return problems
}

/**
 * 出图节点候选：class_type 精确匹配 SaveImage / SaveImageAdvanced / PreviewImage，
 * 外加模糊兜底（class_type 忽略大小写包含 saveimage / previewimage）；
 * 组内按节点号数字升序，跨组优先级 SaveImage > SaveImageAdvanced > PreviewImage > 其他模糊命中。
 */
fun imageSaverNodes(wf: JSONObject): List<String> {
    val byRank = Array(4) { ArrayList<String>() }
    val keys = wf.keys()
    while (keys.hasNext()) {
        val nid = keys.next()
        val node = wf.optJSONObject(nid) ?: continue
        val cls = baseClass(node.optString("class_type"))
        if (cls.isBlank()) continue
        val lower = cls.lowercase()
        val rank = when {
            cls == "SaveImage" -> 0
            cls == "SaveImageAdvanced" -> 1
            cls == "PreviewImage" -> 2
            "saveimage" in lower || "previewimage" in lower -> 3
            else -> -1
        }
        if (rank < 0) continue
        byRank[rank].add(nid)
    }
    return byRank.flatMap { group -> group.distinct().sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE } }
}

/** 自动选输出节点：按 imageSaverNodes 的优先级取第一个。 */
fun pickOutputNode(wf: JSONObject): String = imageSaverNodes(wf).firstOrNull() ?: ""

// ---------- r62：工作流分辨率选择器 / 内置尺寸兜底落点 ----------

/**
 * r62 / r65：找出所有「接了线」的 ResolutionSelector 节点号：它的输出接到了另一个节点的
 * width 或 height。按节点号升序（数字优先，非数字排后）。孤立、没接线或只接到其它字段的不算。
 */
fun wiredResolutionSelectorNodes(wf: JSONObject): List<String> {
    val out = ArrayList<String>()
    val keys = wf.keys()
    while (keys.hasNext()) {
        val sid = keys.next()
        val selector = wf.optJSONObject(sid) ?: continue
        if (baseClass(selector.optString("class_type")) != "ResolutionSelector") continue
        var wired = false
        val consumerKeys = wf.keys()
        outer@ while (consumerKeys.hasNext()) {
            val cid = consumerKeys.next()
            if (cid == sid) continue
            val inputs = wf.optJSONObject(cid)?.optJSONObject("inputs") ?: continue
            val inputKeys = inputs.keys()
            while (inputKeys.hasNext()) {
                val field = inputKeys.next()
                if (field != "width" && field != "height") continue
                val v = inputs.opt(field)
                if (v is JSONArray && v.length() == 2 && v.opt(0) is String && v.opt(1) is Number &&
                    v.optString(0) == sid
                ) {
                    wired = true
                    break@outer
                }
            }
        }
        if (wired) out.add(sid)
    }
    return out.sortedWith(compareBy<String> { it.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it })
}

/**
 * r62：工作流里存在接了线的 ResolutionSelector
 * → 视为「工作流自带分辨率选择器」（r65 起由内置选择器接管）。
 * 孤立、没接线的 ResolutionSelector 不算（否则会把唯一能改尺寸的内置控件藏掉）。
 */
fun workflowHasResolutionSelector(wf: JSONObject): Boolean = wiredResolutionSelectorNodes(wf).isNotEmpty()

/**
 * r62：没有 ResolutionSelector 时，找可写字面量 width/height 的尺寸节点：
 * class 属于 SIZE_LATENT_CLASSES 或 ImageResizeKJv2，且 width、height 都是数字。
 * 多个时取节点顺序第一个（节点号升序，与 inferSpecs 一致）。找不到返回 null。
 */
fun fallbackSizeTarget(wf: JSONObject): String? {
    val ids = wf.keys().asSequence().toList().sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
    for (nid in ids) {
        val node = wf.optJSONObject(nid) ?: continue
        val cls = baseClass(node.optString("class_type"))
        if (cls !in SIZE_LATENT_CLASSES && cls != "ImageResizeKJv2") continue
        val inputs = node.optJSONObject("inputs") ?: continue
        if (inputs.opt("width") is Number && inputs.opt("height") is Number) return nid
    }
    return null
}

// ---------- 路 B：infer_spec 移植 ----------

/** 候选字段：spec JSON 带 runtime 字段（confidence/current_value/node_title/enabled/_merge_key/class_type）。 */
data class Candidate(val spec: JSONObject, val nodeName: String)

private val SIZE_LATENT_CLASSES = setOf(
    "EmptySD3LatentImage", "EmptyFlux2LatentImage", "EmptyLatentImage", "EmptyLatentImageCustomPresets",
)

private val LOADER_MAP = mapOf(
    "CheckpointLoaderSimple" to ("ckpt_name" to "大模型"),
    "UNETLoader" to ("unet_name" to "扩散模型"),
    "UnetLoaderGGUF" to ("unet_name" to "扩散模型"),
    "VAELoader" to ("vae_name" to "VAE"),
    "CLIPLoader" to ("clip_name" to "文本编码器"),
    "CLIPVisionLoader" to ("clip_name" to "视觉编码器"),
    "LoraLoader" to ("lora_name" to "LoRA"),
    "LoraLoaderModelOnly" to ("lora_name" to "LoRA"),
    "LatentUpscaleModelLoader" to ("model_name" to "放大模型"),
)

/** 视频上传槽（round17）：class 基名 → 视频文件字段。VHS_LoadVideoPath 等路径类不在表里。 */
private val VIDEO_LOADER_FIELDS = mapOf(
    "VHS_LoadVideo" to "video",
    "VHS_LoadVideoFFmpeg" to "video",
    "LoadVideo" to "file",
)

/** 参考视频槽的说明（knownText 有英文映射）。 */
const val HELP_VIDEO_INPUT = "上传本次生成使用的视频。"

/** VHS 读帧参数只对这两个上传类节点生效（baseClass 匹配）；核心 LoadVideo 没有。 */
private val VHS_FRAME_PARAM_CLASSES = setOf("VHS_LoadVideo", "VHS_LoadVideoFFmpeg")

/** 读帧参数 int 槽：medium / kwb_gen，默认勾选看 enabled。 */
private fun intFrameSpec(
    base: JSONObject,
    value: Number,
    nodeTitle: String,
    label: String,
    help: String,
    min: Int,
    max: Int,
    enabled: Boolean,
): JSONObject = base.put("type", "int").put("default", value.toLong()).put("kwb_gen", true)
    .put("confidence", "medium").put("current_value", value)
    .put("node_title", nodeTitle).put("enabled", enabled)
    .put("min", min).put("max", max).put("step", 1)
    .put("label", label).put("help", help)

/** force_rate：JSON 整数写 int / Long，带小数写 float / Double。 */
private fun frameSpecByValue(
    base: JSONObject,
    value: Number,
    nodeTitle: String,
    label: String,
    help: String,
    min: Int,
    max: Int,
    enabled: Boolean,
): JSONObject {
    val isFloat = value is Double || value is Float
    return base.put("type", if (isFloat) "float" else "int")
        .put("default", if (isFloat) value.toDouble() else value.toLong())
        .put("kwb_gen", true)
        .put("confidence", "medium").put("current_value", value)
        .put("node_title", nodeTitle).put("enabled", enabled)
        .put("min", min).put("max", max).put("step", 1)
        .put("label", label).put("help", help)
}

/** 对 API 工作流的每个节点每个 input 按顺序推断，命中即停；返回按节点号+字段顺序的候选列表。 */
fun inferSpecs(wf: JSONObject): List<Candidate> {
    val out = ArrayList<Candidate>()
    val linkedSeeds = ArrayList<Any?>()
    val nodeIds = wf.keys().asSequence().toList().sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
    for (nid in nodeIds) {
        val node = wf.optJSONObject(nid) ?: continue
        val classType = node.optString("class_type")
        val inputs = node.optJSONObject("inputs") ?: continue
        val nodeTitle = node.optJSONObject("_meta")?.optString("title").orEmpty()
            .ifBlank { classType }
        val loraFileField = loraFileFieldOf(classType, inputs)
        val fieldKeys = inputs.keys().asSequence().toList()
        for (field in fieldKeys) {
            val value = inputs.opt(field) ?: continue
            val spec = inferOne(nid, field, value, classType, nodeTitle, loraFileField, wf)
            if (spec != null) {
                out.add(Candidate(spec, nodeTitle))
            } else if ((field == "seed" || field == "noise_seed") && isLinkValue(value)) {
                // r44：种子连线（规则 1 原本直接丢弃）记下来，等全部节点扫完向上追一跳
                linkedSeeds.add(value)
            }
        }
    }
    // r44：种子连线追一跳；与直连候选同 node|field 的不重复（同一来源被多条连线指到时也只留一个）
    val seenKeys = out.mapTo(HashSet()) { Specs.key(it.spec) }
    for (value in linkedSeeds) {
        val cand = linkedSeedCandidate(wf, value) ?: continue
        if (!seenKeys.add(Specs.key(cand.spec))) continue
        out.add(cand)
    }
    val merged = mergeImageSizes(mergeSameNameFields(out))
    // r44：采样器最小集默认勾选（只改 enabled，置信度/导入页排序不动）；
    // start_at_step / end_at_step 等拼接参数保持不勾，乱改会破坏两段采样
    for (c in merged) {
        val spec = c.spec
        if (baseClass(spec.optString("class_type")) in SAMPLER_CLASSES &&
            Specs.field(spec) in SAMPLER_DEFAULT_ON_FIELDS
        ) {
            spec.put("enabled", true)
        }
    }
    return merged
}

/** r44：KSampler / KSamplerAdvanced 导入默认勾选的最小字段集。 */
private val SAMPLER_CLASSES = setOf("KSampler", "KSamplerAdvanced")
private val SAMPLER_DEFAULT_ON_FIELDS = setOf("steps", "cfg", "sampler_name", "scheduler")

/** 连线引用：["节点id", 输出序号]。 */
private fun isLinkValue(value: Any?): Boolean =
    value is JSONArray && value.length() == 2 && value.opt(0) is String && value.opt(1) is Number

/**
 * r44：种子连线向上追一跳（只对 seed / noise_seed）。来源节点是「种子类」——class 含 seed，
 * 或有名为 seed / value / int 的字面数字字段——且该字段是字面值（不是连线）时，把来源节点的
 * 那个字段产成 int_random 候选（沿用规则 5 的形状，node_title 用来源节点标题）。
 * 来源本身还是连线（SimpleMath+ 之类运算节点）就到此为止，返回 null，不再追、不报错。
 */
private fun linkedSeedCandidate(wf: JSONObject, value: Any?): Candidate? {
    val link = value as? JSONArray ?: return null
    if (link.length() != 2 || link.opt(0) !is String || link.opt(1) !is Number) return null
    val srcId = link.optString(0)
    if (srcId.isBlank()) return null
    val src = wf.optJSONObject(srcId) ?: return null
    val srcInputs = src.optJSONObject("inputs") ?: return null
    val srcClass = src.optString("class_type")
    val srcTitle = src.optJSONObject("_meta")?.optString("title").orEmpty().ifBlank { srcClass }
    var foundField: String = ""
    var foundValue: Number = 0
    for (f in listOf("seed", "value", "int")) {
        val v = srcInputs.opt(f)
        if (v is Number) {
            foundField = f
            foundValue = v
            break
        }
    }
    if (foundField.isEmpty() && baseClass(srcClass).contains("seed", ignoreCase = true)) {
        val keys = srcInputs.keys()
        while (keys.hasNext() && foundField.isEmpty()) {
            val f = keys.next()
            val v = srcInputs.opt(f)
            if (v is Number) {
                foundField = f
                foundValue = v
            }
        }
    }
    if (foundField.isEmpty()) return null
    val spec = JSONObject()
    spec.put("node_id", srcId)
    spec.put("field", foundField)
    spec.put("class_type", srcClass)
    spec.put("type", "int_random")
    spec.put("default", foundValue.toLong())
    spec.put("random_default", true)
    spec.put("confidence", "high")
    spec.put("current_value", foundValue)
    spec.put("node_title", srcTitle)
    spec.put("enabled", true)
    spec.put("min", 0)
    spec.put("max", 9223372036854775807L)
    spec.put("step", 1)
    spec.put("label", "种子值")
    spec.put("help", HELP_SEED)
    return Candidate(spec, srcTitle)
}

/**
 * 同名字段合并（round6）：同一 class 基名、同字段、同类型、同当前值的候选（例如 Wan 工作流
 * 两个 KSamplerAdvanced 的 noise_seed/steps/cfg/sampler_name/scheduler）合并成一个 spec，
 * 其余节点写进 mirror_to，运行时一个控件同时写多个节点。值不同（如 start_at_step）不合并。
 */
private fun mergeSameNameFields(candidates: List<Candidate>): List<Candidate> {
    data class Ref(val nid: String, val field: String)
    val consumed = HashSet<Candidate>()
    val out = ArrayList<Candidate>(candidates.size)
    for (c in candidates) {
        if (c in consumed) continue
        val spec = c.spec
        val field = Specs.field(spec)
        val type = spec.optString("type")
        val cls = baseClass(spec.optString("class_type"))
        val value = spec.opt("current_value")
        if (field.isBlank() || type == "image_sizes" || cls.isBlank()) {
            out.add(c)
            continue
        }
        val same = candidates.filter {
            it !== c && it !in consumed &&
                Specs.field(it.spec) == field &&
                it.spec.optString("type") == type &&
                baseClass(it.spec.optString("class_type")) == cls &&
                sameValue(it.spec.opt("current_value"), value)
        }
        if (same.isEmpty()) {
            out.add(c)
            continue
        }
        same.forEach { consumed.add(it) }
        val targets = JSONArray()
        for (s in same) targets.put(JSONObject().put("node_id", Specs.nodeId(s.spec)).put("field", field))
        val merged = JSONObject(spec.toString())
        val existing = merged.optJSONArray("mirror_to") ?: JSONArray()
        for (i in 0 until targets.length()) existing.put(targets.opt(i))
        merged.put("mirror_to", existing)
        out.add(Candidate(merged, c.nodeName))
    }
    return out
}

private fun sameValue(a: Any?, b: Any?): Boolean = when {
    a is Number && b is Number -> a.toDouble() == b.toDouble()
    else -> a?.toString() == b?.toString() && a != null
}

/**
 * r59 E：占位按钮 spec（字段名以 ➕ 开头，如 rgthree 的「➕ Add Lora」）——导入推断不再生成；
 * 运行时过滤是给已导入的旧定义（不要求重导）：不渲染、不进主提示词判定、提交时不写回
 * （保持工作流原值 ""）。导入推断里「值为 JSONObject 不生成」的另一半在运行时不需要：
 * 那类输入当年就不会生成 spec。
 */
fun isPlaceholderSpec(spec: JSONObject): Boolean = Specs.field(spec).startsWith("➕")

/** 推断单个 input；null = 不该暴露给用户。规则顺序见 PC wizard.infer_spec。
 *  附带运行时键 class_type（buildDefinition 保存时照旧剥离），供路 B combo 升级查 /object_info 用。 */
private fun inferOne(
    nid: String,
    field: String,
    value: Any?,
    classType: String,
    nodeTitle: String,
    loraFileField: String? = null,
    wf: JSONObject? = null,
): JSONObject? {
    // r59 E：前端按钮占位（rgthree 的「➕ Add Lora」等）不是用户可编辑文本；值为 JSONObject 的槽
    // （Power Lora Loader 的 lora_N、头部件）交给运行时 LoRA 层——两类一律不生成 spec。
    if (field.startsWith("➕") || value is JSONObject) return null

    // 1. 连线引用 [字符串, 整数]
    if (value is JSONArray && value.length() == 2 &&
        value.opt(0) is String && value.opt(1) is Number
    ) {
        return null
    }
    val base = JSONObject()
        .put("node_id", nid)
        .put("field", field)
        .put("class_type", classType)

    // 2/3. 文件槽（高）
    if (classType == "LoadImage" && field == "image") {
        return base.put("type", "file:image").put("default", value ?: "")
            .put("confidence", "high").put("current_value", value ?: "")
            .put("node_title", nodeTitle).put("enabled", true)
            .put("help", "上传本次生成使用的参考图片。")
    }
    // 视频槽（round17）：VHS_LoadVideo / VHS_LoadVideoFFmpeg / 核心 LoadVideo，baseClass 匹配
    // 兼容「|xxx」后缀；两个同值节点由 mergeSameNameFields 合并成一个 spec + mirror_to。
    if (VIDEO_LOADER_FIELDS[baseClass(classType)] == field) {
        return base.put("type", "file:video").put("default", value ?: "")
            .put("confidence", "high").put("current_value", value ?: "")
            .put("node_title", nodeTitle).put("enabled", true)
            .put("label", "参考视频")
            .put("help", HELP_VIDEO_INPUT)
    }

    // 3b. VHS 读帧参数（round17）：只对两个上传类 VHS 节点，值必须是数字（连线在规则 1 已滤掉）；
    // 放在通用数字规则（8）之前。生成页只显示勾选了的行（默认勾「最多帧数」「跳过开头帧数」）。
    if (value is Number && baseClass(classType) in VHS_FRAME_PARAM_CLASSES) {
        val frameSpec = when {
            field == "frame_load_cap" ->
                intFrameSpec(base, value, nodeTitle, "最多帧数", "0 = 读取全部帧", 0, 100000, enabled = true)
            field == "skip_first_frames" ->
                intFrameSpec(base, value, nodeTitle, "跳过开头帧数", "从视频开头跳过的帧数", 0, 100000, enabled = true)
            field == "select_every_nth" ->
                intFrameSpec(base, value, nodeTitle, "每 N 帧取 1 帧", "1 = 每帧都取", 1, 100, enabled = false)
            field == "force_rate" ->
                frameSpecByValue(base, value, nodeTitle, "强制帧率", "0 = 保持原帧率", 0, 60, enabled = false)
            field == "start_time" && baseClass(classType) == "VHS_LoadVideoFFmpeg" ->
                base.put("type", "float").put("default", value.toDouble()).put("kwb_gen", true)
                    .put("confidence", "medium").put("current_value", value)
                    .put("node_title", nodeTitle).put("enabled", false)
                    .put("min", 0).put("max", 100000).put("step", 0.1)
                    .put("label", "开始时间（秒）").put("help", "从第几秒开始读")
            else -> null
        }
        if (frameSpec != null) return frameSpec
    }

    // 4. 加载器模型字段（高，tier=model）
    LOADER_MAP[classType]?.let { (loaderField, label) ->
        if (field == loaderField) {
            return base.put("type", "model").put("default", value ?: "")
                .put("tier", "model").put("confidence", "high")
                .put("current_value", value ?: "").put("node_title", nodeTitle)
                .put("enabled", true).put("label", label)
        }
    }

    // 4b. 第三方单 LoRA 加载器（round16）：类名含 lora、有数字强度字段、文件字段是字符串 →
    //     产出与 LOADER_MAP 完全相同形状的 model spec（下拉选项照旧走 /object_info/<cls>）
    if (loraFileField != null && field == loraFileField && value is String) {
        return base.put("type", "model").put("default", value)
            .put("tier", "model").put("confidence", "high")
            .put("current_value", value).put("node_title", nodeTitle)
            .put("enabled", true).put("label", "LoRA")
    }

    // 5. seed / noise_seed → int_random（高）
    if (field == "seed" || field == "noise_seed") {
        return base.put("type", "int_random").put("default", (value as? Number)?.toLong() ?: 0L)
            .put("random_default", true).put("confidence", "high")
            .put("current_value", value ?: 0).put("node_title", nodeTitle).put("enabled", true)
            .put("min", 0).put("max", 9223372036854775807L).put("step", 1)
            .put("label", "种子值")
            .put("help", HELP_SEED)
    }

    // 6. 尺寸 latent 的 width/height → image_sizes（合并，高）；field 保持 width/height，
    //    由 mergeImageSizes 配对后统一改成 sizes
    //    round6：ImageResizeKJv2 的 width/height 同样进「尺寸与张数」卡片
    if ((classType in SIZE_LATENT_CLASSES || baseClass(classType) == "ImageResizeKJv2") &&
        (field == "width" || field == "height")
    ) {
        return base.put("type", "image_sizes")
            .put("default", 0) // 占位，mergeImageSizes 里重写为 "WxH"
            .put("confidence", "high").put("current_value", value ?: 0)
            .put("node_title", nodeTitle).put("enabled", true)
            .put("_merge_key", nid).put("label", "输出尺寸")
            .put("help", HELP_OUTPUT_SIZE)
    }

    // 6b. 视频参数：WanImageToVideo.length → 帧数、VHS_VideoCombine.frame_rate → 帧率，
    //     放生成页（kwb_gen 标记，不进设置页）
    if (value is Number && field == "length" && baseClass(classType) == "WanImageToVideo") {
        return base.put("type", "int").put("default", value.toLong()).put("kwb_gen", true)
            .put("confidence", "high").put("current_value", value)
            .put("node_title", nodeTitle).put("enabled", true)
            .put("min", 5).put("max", 241).put("step", 1)
            .put("label", "帧数")
            .put("help", "总帧数；Wan 建议 4n+1，帧越多越慢越吃显存。")
    }
    if (value is Number && field == "frame_rate" && baseClass(classType) == "VHS_VideoCombine") {
        return base.put("type", "int").put("default", value.toLong()).put("kwb_gen", true)
            .put("confidence", "high").put("current_value", value)
            .put("node_title", nodeTitle).put("enabled", true)
            .put("min", 1).put("max", 60).put("step", 1)
            .put("label", "帧率")
            .put("help", "合成视频的播放帧率（fps）。")
    }

    // 7. bool（低）
    if (value is Boolean) {
        return base.put("type", "bool").put("default", value)
            .put("confidence", "low").put("current_value", value)
            .put("node_title", nodeTitle).put("enabled", false)
            .put("label", field)
    }

    // 8. 数字（低）：整数 int，小数 float
    if (value is Number) {
        val isFloat = value is Double || value is Float
        val typ = if (isFloat) "float" else "int"
        val def: Any = if (isFloat) value.toDouble() else value.toLong()
        return base.put("type", typ).put("default", def)
            .put("confidence", "low").put("current_value", value)
            .put("node_title", nodeTitle).put("enabled", false)
            .put("label", field)
    }

    // 9/10. 字符串
    if (value is String) {
        // r62：按 conditioning 连线判正负向（不再只看节点标题）。可能是提示词的字段：
        // CLIPTextEncode.text、类名含 TextEncode 的 prompt / negative_prompt，以及连线上游文本节点
        // （例：PrimitiveStringMultiline.value 接到 CLIPTextEncode.text —— 它能顺着连线追到角色）。
        val cls = baseClass(classType)
        val isTextEncode = cls.contains("TextEncode", ignoreCase = true)
        val isClipText = classType == "CLIPTextEncode" && field == "text"
        val isEncodePrompt = isTextEncode && field == "prompt"
        val directPrompt = isClipText || isEncodePrompt || (isTextEncode && field == "negative_prompt")
        val role = wf?.let { promptRoleOf(it, nid) }
        if (directPrompt || role != null) {
            val titleNegative = nodeTitle.contains("negative", ignoreCase = true) ||
                nodeTitle.contains("负向") || nodeTitle.contains("负面")
            // r62 B.1/B.2/B.3：negative_prompt / 连线判 NEGATIVE → 负向；连线判 null 才用标题兜底
            val negative = (isTextEncode && field == "negative_prompt") ||
                role == PromptRole.NEGATIVE ||
                (role == null && titleNegative)
            if (negative) {
                return base.put("type", "text").put("default", value)
                    .put("confidence", "high").put("current_value", value)
                    .put("node_title", nodeTitle).put("enabled", true)
                    .put("kwb_negative", true)
                    .put("max_chars", Specs.TEXT_MAX_CHARS).put("label", "负向提示词")
                    .put("help", "不希望出现的内容；留空则保持工作流原值。")
            }
            // r62 B.5：正向长度 > 20 沿用 prompt_pool；≤ 20 但连线判 POSITIVE 也算提示词；
            // 连线判不出来的短文本保持原样（low text）
            if (role == PromptRole.POSITIVE || ((isClipText || isEncodePrompt) && value.length > 20)) {
                return base.put("type", "prompt_pool").put("default", value)
                    .put("confidence", "medium").put("current_value", value)
                    .put("node_title", nodeTitle).put("enabled", true)
                    .put("max_chars", Specs.TEXT_MAX_CHARS).put("label", "提示词")
                    .put("help", "描述希望生成的内容、风格与构图。")
            }
        }
        return base.put("type", "text").put("default", value)
            .put("confidence", "low").put("current_value", value)
            .put("node_title", nodeTitle).put("enabled", false)
            .put("max_chars", Specs.TEXT_MAX_CHARS).put("label", field)
    }
    return null
}

/** 同一节点的 width/height 候选合并成一个 image_sizes spec（field=sizes，default="WxH"）。 */
private fun mergeImageSizes(candidates: List<Candidate>): List<Candidate> {
    val merged = ArrayList<Candidate>()
    val consumed = HashSet<Candidate>()
    for (c in candidates) {
        if (c in consumed) continue
        if (c.spec.optString("type") != "image_sizes") {
            merged.add(c)
            continue
        }
        val nid = c.spec.optString("node_id")
        val otherField = if (c.spec.optString("field") == "width") "height" else "width"
        val other = candidates.firstOrNull {
            it !== c && it !in consumed && it.spec.optString("type") == "image_sizes" &&
                it.spec.optString("node_id") == nid && it.spec.optString("field") == otherField
        }
        consumed.add(c)
        other?.let { consumed.add(it) }
        val widthC = if (c.spec.optString("field") == "width") c else other
        val heightC = if (widthC === c) other else c
        val w = (widthC?.spec?.opt("current_value") as? Number)?.toInt() ?: 0
        val h = (heightC?.spec?.opt("current_value") as? Number)?.toInt() ?: 0
        val spec = c.spec
        spec.put("field", "sizes")
        spec.put("default", "${w}x${h}")
        merged.add(Candidate(spec, c.nodeName))
    }
    return merged
}

// ---------- r62：提示词正负向（按连线判断） ----------

enum class PromptRole { POSITIVE, NEGATIVE }

/** 连线角色判定的最大深度（防环）。 */
private const val PROMPT_ROLE_MAX_DEPTH = 8

/** 节点 node 的哪些输入字段的连线指向 srcId。 */
private fun fieldsLinkedTo(node: JSONObject, srcId: String): List<String> {
    val inputs = node.optJSONObject("inputs") ?: return emptyList()
    val out = ArrayList<String>()
    val keys = inputs.keys()
    while (keys.hasNext()) {
        val field = keys.next()
        val v = inputs.opt(field)
        if (v is JSONArray && v.length() == 2 && v.opt(0) is String && v.opt(1) is Number &&
            v.optString(0) == srcId
        ) {
            out.add(field)
        }
    }
    return out
}

/** srcId 的输出被哪些下游节点的哪些输入引用。 */
private fun downstreamLinks(wf: JSONObject, srcId: String): List<Pair<String, List<String>>> {
    val out = ArrayList<Pair<String, List<String>>>()
    if (srcId.isBlank()) return out
    val keys = wf.keys()
    while (keys.hasNext()) {
        val cid = keys.next()
        if (cid == srcId) continue
        val cnode = wf.optJSONObject(cid) ?: continue
        val fields = fieldsLinkedTo(cnode, srcId)
        if (fields.isNotEmpty()) out.add(cid to fields)
    }
    return out
}

private fun isPositiveInput(field: String): Boolean = field.startsWith("positive", ignoreCase = true)
private fun isNegativeInput(field: String): Boolean = field.startsWith("negative", ignoreCase = true)
private fun isConditioningInput(field: String): Boolean = field.startsWith("conditioning", ignoreCase = true)

/**
 * 顺着 conditioning 连线往下游走：到达某节点的 negative 输入 → NEGATIVE；到达 positive 输入 → POSITIVE。
 * 中间节点（ConditioningZeroOut / ControlNet / FluxGuidance 等，输入字段以 conditioning 开头）继续往下追；
 * 深度上限 8 并记录已访问节点防环。同一节点既追到 positive 又追到 negative（Krea2 的正向经
 * ConditioningZeroOut 生成空负向）→ 按 POSITIVE。两边都追不到 → null。
 */
private fun conditioningRoleOf(
    wf: JSONObject,
    nodeId: String,
    depth: Int,
    visited: MutableSet<String>,
): PromptRole? {
    if (depth > PROMPT_ROLE_MAX_DEPTH) return null
    if (!visited.add(nodeId)) return null
    var positive = false
    var negative = false
    for ((cid, fields) in downstreamLinks(wf, nodeId)) {
        var matched = false
        for (f in fields) {
            if (isPositiveInput(f)) {
                positive = true
                matched = true
            } else if (isNegativeInput(f)) {
                negative = true
                matched = true
            }
        }
        if (positive) return PromptRole.POSITIVE
        if (matched) continue
        // 中间节点：只沿 conditioning 方向的输入继续往下追
        if (fields.any { isConditioningInput(it) }) {
            when (conditioningRoleOf(wf, cid, depth + 1, visited)) {
                PromptRole.POSITIVE -> positive = true
                PromptRole.NEGATIVE -> negative = true
                null -> {}
            }
            if (positive) return PromptRole.POSITIVE
        }
    }
    return when {
        positive -> PromptRole.POSITIVE
        negative -> PromptRole.NEGATIVE
        else -> null
    }
}

private fun isTextEncodeClass(cls: String): Boolean = cls.contains("TextEncode", ignoreCase = true)

/**
 * 提示词文本在上游文本节点而不是编码节点本身时（例：PrimitiveStringMultiline.value →
 * CLIPTextEncode.text）：只顺着文本字段（字段名含 text/prompt/string）往下游追到文本编码节点，
 * 再按编码节点的 conditioning 角色判断。深度上限 8 防环；追不到返回 null。
 */
private fun textSourceRoleOf(
    wf: JSONObject,
    nodeId: String,
    depth: Int,
    visited: MutableSet<String>,
): PromptRole? {
    if (depth > PROMPT_ROLE_MAX_DEPTH) return null
    if (!visited.add(nodeId)) return null
    var positive = false
    var negative = false
    for ((cid, fields) in downstreamLinks(wf, nodeId)) {
        val cnode = wf.optJSONObject(cid) ?: continue
        val encoder = isTextEncodeClass(baseClass(cnode.optString("class_type")))
        for (f in fields) {
            val lower = f.lowercase()
            val textish = lower.contains("prompt") || lower.contains("text") || lower.contains("string")
            if (!textish) continue
            val role = if (encoder) {
                conditioningRoleOf(wf, cid, depth + 1, HashSet())
            } else {
                textSourceRoleOf(wf, cid, depth + 1, visited)
            }
            when (role) {
                PromptRole.POSITIVE -> positive = true
                PromptRole.NEGATIVE -> negative = true
                null -> {}
            }
            if (positive) return PromptRole.POSITIVE
        }
    }
    return when {
        positive -> PromptRole.POSITIVE
        negative -> PromptRole.NEGATIVE
        else -> null
    }
}

/**
 * r62：顺着 conditioning / 文本连线判断 nodeId 在提示词流里的角色。
 * 先看本节点（编码节点 / conditioning 节点），追不到再看它是不是上游文本节点。判不出来返回 null。
 */
fun promptRoleOf(wf: JSONObject, nodeId: String): PromptRole? {
    if (nodeId.isBlank() || wf.optJSONObject(nodeId) == null) return null
    conditioningRoleOf(wf, nodeId, 0, HashSet())?.let { return it }
    return textSourceRoleOf(wf, nodeId, 0, HashSet())
}

/**
 * r62：spec 的正负向。negative_prompt 字段固定负向（Qwen 的正负向在同一个编码节点上，
 * 节点级角色是 POSITIVE）；其余按节点连线角色，判不出来返回 null。
 */
fun specPromptRole(wf: JSONObject, spec: JSONObject): PromptRole? =
    if (Specs.field(spec) == "negative_prompt") PromptRole.NEGATIVE
    else promptRoleOf(wf, Specs.nodeId(spec))

/**
 * r62：已导入工作流的运行时正负向纠正（只改内存，不回写 definition.json）。
 * 对每个 text / prompt_pool spec 按 workflow.json 的连线重新判角色：
 * NEGATIVE 且没标 kwb_negative → 复制并补 kwb_negative=true；
 * POSITIVE 且标了 kwb_negative → 复制并去掉（防止误标）；
 * 判不出来 → 保持定义原样。负向随后从「编辑提示词」弹窗移到上方「负向提示词」折叠卡。
 */
fun correctPromptRoles(specs: List<JSONObject>, wf: JSONObject): List<JSONObject> = specs.map { spec ->
    val type = Specs.type(spec)
    if (type != "text" && type != "prompt_pool") return@map spec
    when (specPromptRole(wf, spec)) {
        PromptRole.NEGATIVE ->
            if (spec.optBoolean("kwb_negative")) spec
            else JSONObject(spec.toString()).put("kwb_negative", true)
        PromptRole.POSITIVE ->
            if (!spec.optBoolean("kwb_negative")) spec
            else JSONObject(spec.toString()).apply { remove("kwb_negative") }
        null -> spec
    }
}

/**
 * 路 B 组合升级（inferSpecs 之后调用）：对每个 type=="text" 的候选查
 * object_info[class_type].input.required[field]，是字符串列表 → 改 type="select"、
 * 写私有键 kwb_combo = "<class_type>|<field>"。置信度/默认勾选不变（低、不勾）。
 *
 * r44：combo 声明兼容两种格式——老 `[[...]]`（required[field][0] 是字符串数组）与
 * 新 `["COMBO", {"options":[...]}]`（新版 ComfyUI schema，之前只认老格式导致 Moss 工作流的
 * aspect_ratio 升不了级、停在 type=text，参数页整行不渲染）。
 * object_info 拉不到（离线导入 / 节点没装）时，已知的 combo 字段退回内置选项兜底
 * （同样升级成 select + kwb_combo + choices），保证参数页这一行不整行消失；
 * 在线时 kwb_combo 的真实枚举优先，choices 只是保底。
 * 路 A 不做升级（不经过这个函数）。
 */
fun upgradeCombos(candidates: List<Candidate>, objectInfo: JSONObject?): List<Candidate> {
    return candidates.map { cand ->
        val spec = cand.spec
        if (spec.optString("type") != "text") return@map cand
        val cls = spec.optString("class_type")
        val field = Specs.field(spec)
        if (cls.isBlank() || field.isBlank()) return@map cand
        val options = objectInfo?.let { comboOptions(it, cls, field) }.orEmpty()
        if (options.isNotEmpty()) {
            spec.put("type", "select")
            spec.put("kwb_combo", "$cls|$field")
            return@map cand
        }
        val fallback = comboFallbackChoices(cls, field)
        if (fallback.isNotEmpty()) {
            spec.put("type", "select")
            spec.put("kwb_combo", "$cls|$field")
            spec.put("choices", JSONArray(fallback))
            return@map cand
        }
        cand
    }
}

/**
 * object_info[class].input.required[field] 的字符串选项列表。
 * 老格式：required[field] = [[...字符串数组...]]；新格式：["COMBO", {"options":[...]}]。
 * 都不是（数字/开关类声明）返回空列表。
 */
internal fun comboOptions(objectInfo: JSONObject, cls: String, field: String): List<String> {
    val declared = objectInfo.optJSONObject(cls)?.optJSONObject("input")
        ?.optJSONObject("required")?.optJSONArray(field) ?: return emptyList()
    if (declared.length() == 0) return emptyList()
    return when (val first = declared.opt(0)) {
        is JSONArray -> first.strings().filter { it.isNotBlank() }
        is String ->
            if (first == "COMBO") {
                declared.optJSONObject(1)?.optJSONArray("options")?.strings()
                    ?.filter { it.isNotBlank() }.orEmpty()
            } else {
                emptyList()
            }
        else -> emptyList()
    }
}

/** ResolutionSelector.aspect_ratio 在 object_info 拿不到时的兜底选项；真实列表以服务器返回为准。 */
private val ASPECT_RATIO_FALLBACK = listOf(
    "1:1 (Square)",
    "2:3 (Portrait Photo)",
    "3:2 (Landscape Photo)",
    "16:9 (Widescreen)",
    "9:16 (Mobile Portrait)",
)

private fun comboFallbackChoices(cls: String, field: String): List<String> =
    if (baseClass(cls) == "ResolutionSelector" && field == "aspect_ratio") ASPECT_RATIO_FALLBACK else emptyList()

/**
 * r49 运行时兜底：把 KSampler 系的 sampler_name / scheduler 从 text 升级成 select + kwb_combo。
 * combo 升级只发生在导入那一刻（联网拉到 object_info 才升级）；离线导入、节点探测失败静默跳过、
 * 或 r44 之前（只认老 COMBO 格式）导入的定义——包括内置模板的 seed 定义——这两个字段永远停在
 * type=text，而 r44 又把它们加进了默认勾选集，于是混进生成页「编辑提示词」弹窗（prompts 过滤
 * 只认 text/prompt_pool），「模型和采样」页（只渲染 select/int/float/bool）反而没有它们。
 * 绑定定义时跑一遍本函数，不管定义是哪条路、哪个年代存进来的，这两个字段都以 select 形态
 * 落到「模型和采样」页：选项在线实时拉（kwb_combo），拉不到退 r42 本地缓存，再退下面的内置列表。
 *
 * 类来源：buildDefinition 存盘即剥 class_type，所以 **定义里的 spec 没有 class_type**，必须从
 * [workflow]（workflow.json）按 node_id 查节点；节点不在图里再退 spec 自带（导入中态/手写定义），
 * 仍认不出就不升。只升 type，不动值/标签/置信度/mirror_to；已是 select（或非采样器系的同名字段）
 * 原样返回。QwenImage21FastSampler 输入形状与 KSampler 一致（r44 默认勾选集不含它，这里只补下拉）。
 */
fun upgradeSamplerComboSpecs(specs: List<JSONObject>, workflow: JSONObject? = null): List<JSONObject> = specs.map { spec ->
    val field = Specs.field(spec)
    if (Specs.type(spec) != "text" || field !in SAMPLER_COMBO_FIELDS) return@map spec
    val cls = workflow?.optJSONObject(Specs.nodeId(spec))?.optString("class_type").orEmpty()
        .ifBlank { spec.optString("class_type") }
    if (baseClass(cls) !in SAMPLER_COMBO_CLASSES) return@map spec
    JSONObject(spec.toString())
        .put("type", "select")
        .put("kwb_combo", "$cls|$field")
        .let { upgraded ->
            val choices = upgraded.optJSONArray("choices")
            if (choices != null && choices.length() > 0) upgraded
            else upgraded.put("choices", JSONArray(SAMPLER_COMBO_FALLBACK[field]!!))
        }
}

/** KSampler 系的两个下拉字段（r44 默认勾选集去掉数字类的 steps/cfg 后剩下的两个文本字段）。 */
private val SAMPLER_COMBO_FIELDS = setOf("sampler_name", "scheduler")

/** r49 下拉升级覆盖的采样器类：KSampler 系 + 同输入形状的 Qwen 快速采样器。 */
private val SAMPLER_COMBO_CLASSES = SAMPLER_CLASSES + "QwenImage21FastSampler"

/** ComfyUI 内置枚举（comfy.samplers.KSampler.SAMPLERS / SCHEDULERS，取各版本都有的稳定集），保底用。 */
private val SAMPLER_COMBO_FALLBACK = mapOf(
    "sampler_name" to listOf(
        "euler", "euler_ancestral", "heun", "heunpp2", "dpm_2", "dpm_2_ancestral", "lms",
        "dpm_fast", "dpm_adaptive", "dpmpp_2s_ancestral", "dpmpp_sde", "dpmpp_2m", "dpmpp_2m_sde",
        "dpmpp_3m_sde", "ddpm", "lcm", "ipndm", "ipndm_v", "deis", "res_multistep", "er_sde",
    ),
    "scheduler" to listOf(
        "normal", "karras", "exponential", "sgm_uniform", "simple", "ddim_uniform",
        "beta", "linear_quadratic", "kl_optimal",
    ),
)

/**
 * 路 B 保存：把勾选并排好序的候选 spec 转成 PC 同格式定义。
 * 去掉运行时字段（class_type/confidence/current_value/node_title/enabled/_merge_key），
 * combo 升级写入的 kwb_combo 不在剥离名单里、保留在 definition（运行时实时拉选项的依据），
 * default 已在 UI 层从工作流当前值取好。
 */
fun buildDefinition(
    displayName: String,
    workflowFileName: String,
    outputNode: String,
    orderedSpecs: List<JSONObject>,
    outputKind: String = "image",
): JSONObject {
    val kind = if (outputKind in setOf("image", "text", "video")) outputKind else "image"
    val specs = JSONArray()
    for (raw in orderedSpecs) {
        val spec = JSONObject(raw.toString())
        for (k in listOf("class_type", "confidence", "current_value", "node_title", "enabled", "_merge_key")) {
            spec.remove(k)
        }
        if (spec.optString("type") == "image_sizes") {
            spec.put("field", "sizes")
            spec.put("allow_custom", true)
            // 视频和图片共用这一字段；保存时把图片那句说明换成没有预设的说法
            if (kind == "video" && isImageOutputSizeHelp(spec.optString("help"))) {
                spec.put("help", HELP_OUTPUT_SIZE_VIDEO)
            }
        }
        specs.put(spec)
    }
    return JSONObject()
        .put("workflow_file", workflowFileName)
        .put("display_name", displayName)
        .put("category", kind)
        .put("group", "图像")
        .put("output_kind", kind)
        .put("kwb_output", kind)
        .put("kwb_output_node", outputNode)
        .put("user_facing_inputs", specs)
}

/** 路 A 导入：定义缺 kwb_output_node 时按规则自动定并写回（返回新对象，不动原定义）。 */
fun withAutoOutputNode(defJson: JSONObject, wfJson: JSONObject): JSONObject {
    if (defJson.optString("kwb_output_node").isNotBlank()) return defJson
    val out = JSONObject(defJson.toString())
    val node = pickOutputNode(wfJson)
    if (node.isNotBlank()) out.put("kwb_output_node", node)
    return out
}

/**
 * 导出用：深拷贝 definition，按 last_values.json 覆盖每个 spec 的 default——
 * 即「带当前保存后的参数」的 definition 快照（text/prompt_pool/select/model→values[key]；
 * int/float→当前值；int_random→当前值且 random_default=当前开关；bool→当前值；
 * image_sizes→当前选中，1 个写 "WxH" 字符串、多个写数组、空则保留原 default）。
 * fixed_patches 不动；workflow.json 原样导出（运行时本来就会被 spec 覆盖）。
 */
fun exportDefinition(defJson: JSONObject, saved: JSONObject): JSONObject {
    val out = JSONObject(defJson.toString())
    // LoRA 开关 / 强度（round16）+ 文件名 / 添加的槽（r59）：last_values 里的私有键原样拷进导出
    // 定义顶层，没有就不动（保留 def 原有的）。PC 端忽略未知顶层键。
    saved.optJSONObject("kwb_lora_on")?.let { out.put("kwb_lora_on", JSONObject(it.toString())) }
    saved.optJSONObject("kwb_lora_strength")?.let { out.put("kwb_lora_strength", JSONObject(it.toString())) }
    saved.optJSONObject("kwb_lora_file")?.let { out.put("kwb_lora_file", JSONObject(it.toString())) }
    saved.optJSONArray("kwb_lora_added")?.let { out.put("kwb_lora_added", JSONArray(it.toString())) }
    val values = saved.optJSONObject("values") ?: JSONObject()
    val randoms = saved.optJSONObject("random") ?: JSONObject()
    val sizes = saved.optJSONArray("sizes")
    val specs = out.optJSONArray("user_facing_inputs") ?: return out
    for (i in 0 until specs.length()) {
        val spec = specs.optJSONObject(i) ?: continue
        val key = Specs.key(spec)
        when (Specs.type(spec)) {
            "text", "prompt_pool", "select", "model" ->
                if (values.has(key)) spec.put("default", values.optString(key))
            "int", "int_random" -> {
                if (values.has(key)) spec.put("default", values.optLong(key))
                if (Specs.type(spec) == "int_random" && randoms.has(key)) {
                    spec.put("random_default", randoms.optBoolean(key))
                }
            }
            "float" -> if (values.has(key)) spec.put("default", values.optDouble(key))
            "bool" -> if (values.has(key)) spec.put("default", values.optBoolean(key))
            "image_sizes" -> {
                if (sizes != null && sizes.length() > 0) {
                    if (sizes.length() == 1) {
                        spec.put("default", sizes.optString(0))
                    } else {
                        spec.put("default", JSONArray(sizes.toString()))
                    }
                }
            }
        }
    }
    return out
}

/** 导出文件名：display_name 过滤非法字符（\ / : * ? " < > | 及控制符），去结尾点和空格，空则回退。 */
fun safeExportName(display: String): String {
    val cleaned = display
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
        .trimEnd('.', ' ')
    return cleaned.ifBlank { "workflow" }
}
