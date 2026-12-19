package com.mie.kreaworkbench.data.comfy

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.mie.kreaworkbench.R
import com.mie.kreaworkbench.data.api.ApiException
import com.mie.kreaworkbench.ui.locale.str
import com.mie.kreaworkbench.data.workflows.Specs
import com.mie.kreaworkbench.data.workflows.WorkflowStore
import com.mie.kreaworkbench.data.workflows.RESOLUTION_TAKEOVER_KEY
import com.mie.kreaworkbench.data.workflows.RESOLUTION_TAKEOVER_SIZE_KEY
import com.mie.kreaworkbench.data.workflows.ResolutionState
import com.mie.kreaworkbench.data.workflows.applyLoraStates
import com.mie.kreaworkbench.data.workflows.fallbackSizeTarget
import com.mie.kreaworkbench.data.workflows.officialResolutionSize
import com.mie.kreaworkbench.data.workflows.parseResolutionJson
import com.mie.kreaworkbench.data.workflows.wiredResolutionSelectorNodes
import com.mie.kreaworkbench.data.workflows.workflowHasResolutionSelector
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** 一张图的已填好工作流：seed 记进 comfy_prompts，width/height 供 per-image 尺寸记录。 */
data class BuiltFlow(
    val seed: Long,
    val wf: JSONObject,
    val width: Int,
    val height: Int,
)

/**
 * 导入工作流（mode == "custom"）的通用填参，对应 PC runner 的 replacements 语义：
 * 每张图解析一份新的工作流副本，先写 fixed_patches，再按 spec 顺序写值；
 * text/prompt_pool/select/file:image 的 mirror_to/also_patch 同值写到附加目标。
 * 出图顺序「尺寸在外层、批次在内层」，与 comfy_prompts 的 index 一致。
 */
suspend fun buildCustomWorkflows(ctx: Context, body: JSONObject): List<BuiltFlow> {
    val workflowId = body.optString("workflow_id")
    val (wfJson, defJson) = WorkflowStore(ctx).get(workflowId)
        ?: throw ApiException(ctx.str(R.string.err_workflow_deleted), network = false)
    val specs = defJson.optJSONArray("user_facing_inputs") ?: JSONArray()
    val n = body.optInt("batch_count", 1).coerceIn(1, 8)
    val baseSeed = body.optLong("seed", 0L)
    val randomize = body.optBoolean("seed_random", true)
    val values = body.optJSONObject("values") ?: JSONObject()
    // LoRA 开关 / 强度（round16）+ 文件名 / 添加的槽（r59）：老 body 没有这些键 → null → 行为不变
    val loraStates = body.optJSONObject("kwb_lora")
    val loraStrengths = body.optJSONObject("kwb_lora_strength")
    val loraFiles = body.optJSONObject("kwb_lora_file")
    val loraAddedKeys = body.optJSONArray("kwb_lora_added")
    val fixedPatches = Specs.fixedPatches(defJson)

    // r63：尺寸计划（纯函数 planCustomSizes）：选中尺寸（image_sizes spec 的 values 是 "WxH" 数组）、
    // r62 兜底落点与兜底尺寸；body 带 kwb_resolution_exact（r63 选择器状态非自定义）时结果原样写，不做 align16。
    // r65：自带接了线的 ResolutionSelector 时，非自定义写选择器三个输入（连线不动），自定义只在提交副本里
    // 把接到选择器的 width/height 连线换成数字（绝不改写存盘工作流）；没有 image_sizes spec 就单尺寸走 batch_count 张。
    val plan = planCustomSizes(specs, wfJson, body)
    val sizes: List<Pair<Int, Int>> = plan.sizes
    // r62：内置尺寸兜底——定义里没有 image_sizes、工作流没有 ResolutionSelector 时才认 body 的私有键
    val fallbackTarget = plan.fallbackTarget
    val fallbackSize: Pair<Int, Int>? = plan.fallbackSize

    val firstIntRandom = firstSpec(specs, "int_random")
    val result = ArrayList<BuiltFlow>(sizes.size * n)
    for ((w, h) in sizes) { // 尺寸在外层
        repeat(n) { // 批次在内层
            val wf = JSONObject(wfJson.toString())
            for ((nid, field, value) in fixedPatches) {
                wf.optJSONObject(nid)?.optJSONObject("inputs")?.putOpt(field, value)
            }
            var recordSeed = 0L
            for (i in 0 until specs.length()) {
                val spec = specs.optJSONObject(i) ?: continue
                val nid = Specs.nodeId(spec)
                val field = Specs.field(spec)
                val node = wf.optJSONObject(nid) ?: continue
                val inputs = node.optJSONObject("inputs") ?: continue
                val key = "$nid|$field"
                val raw = values.opt(key)
                when (Specs.type(spec)) {
                    "text", "prompt_pool" -> {
                        val text = (raw as? String)?.trim().takeUnless { it.isNullOrEmpty() }
                            ?: Specs.defaultText(spec)
                        inputs.put(field, text)
                        mirrorTo(spec, wf, text)
                    }
                    "select" -> {
                        val text = (raw as? String)?.trim().takeUnless { it.isNullOrEmpty() }
                            ?: Specs.defaultText(spec).trim()
                        if (text.isNotBlank()) {
                            inputs.put(field, text)
                            mirrorTo(spec, wf, text)
                        }
                    }
                    "file:image" -> {
                        val name = (raw as? String)?.trim().orEmpty()
                        if (name.isNotBlank()) {
                            inputs.put(field, name)
                            mirrorTo(spec, wf, name)
                        }
                    }
                    // 参考视频（round17）：values 已被引擎写成 kwb_mobile/<name>；空值保持工作流原值
                    "file:video" -> {
                        val name = (raw as? String)?.trim().orEmpty()
                        if (name.isNotBlank()) {
                            inputs.put(field, name)
                            mirrorTo(spec, wf, name)
                        }
                    }
                    "model" -> {
                        val name = (raw as? String)?.trim().takeUnless { it.isNullOrEmpty() }
                            ?: Specs.defaultText(spec).trim()
                        if (name.isNotBlank()) inputs.put(field, name)
                    }
                    "int" -> {
                        val v = clampNumber(raw, Specs.defaultNumber(spec), Specs.min(spec), Specs.max(spec)).toLong()
                        inputs.put(field, v)
                        mirrorTo(spec, wf, v)
                    }
                    "int_random" -> {
                        val seed = if (randomize) Random.nextLong(1, 1_000_000_000_000L) else baseSeed + result.size
                        inputs.put(field, seed)
                        mirrorTo(spec, wf, seed)
                        if (firstIntRandom != null && Specs.nodeId(firstIntRandom) == nid && Specs.field(firstIntRandom) == field) {
                            recordSeed = seed
                        }
                    }
                    "float" -> {
                        val v = clampNumber(raw, Specs.defaultNumber(spec), Specs.min(spec), Specs.max(spec))
                        inputs.put(field, v)
                        mirrorTo(spec, wf, v)
                    }
                    "bool" -> {
                        val v = raw as? Boolean ?: Specs.defaultBool(spec)
                        inputs.put(field, v)
                        mirrorTo(spec, wf, v)
                    }
                    "image_sizes" -> {
                        if (w >= 0 && h >= 0) {
                            inputs.put("width", w)
                            inputs.put("height", h)
                            if (inputs.has("batch_size")) inputs.put("batch_size", 1)
                        }
                    }
                }
            }
            // r62：兜底尺寸写入落点节点（与 image_sizes 分支同款：有 batch_size 就一并置 1）
            if (fallbackSize != null && fallbackTarget != null) {
                applyFallbackSize(wf, fallbackTarget, fallbackSize)
            }
            // r65：内置选择器接管——必须在普通参数写入之后，旧参数页存的值不会盖掉接管值
            plan.takeover?.let { applyResolutionTakeover(wf, it) }
            // LoRA 最后写（round16/r59）：先注入 added 槽，再按 关闭(0) > 自动强度框 > 旧暴露参数 / mirror_to > 工作流原值
            applyLoraStates(wf, loraStates, loraStrengths, loraFiles, loraAddedKeys)
            val outW = plan.takeover?.resultSize?.first ?: fallbackSize?.first ?: w
            val outH = plan.takeover?.resultSize?.second ?: fallbackSize?.second ?: h
            result.add(BuiltFlow(seed = recordSeed, wf = wf, width = outW.coerceAtLeast(0), height = outH.coerceAtLeast(0)))
        }
    }
    return result
}

private fun keyOf(spec: JSONObject): String = "${Specs.nodeId(spec)}|${Specs.field(spec)}"

/** r63：一次提交的尺寸计划（纯函数，JVM 可测）。sizes 里 (-1, -1) 是「没有 image_sizes 不写尺寸」的占位。 */
internal data class CustomSizePlan(
    val sizes: List<Pair<Int, Int>>,
    val fallbackTarget: String?,
    val fallbackSize: Pair<Int, Int>?,
    val takeover: ResolutionTakeoverPlan? = null,
)

/**
 * r65：自带接了线的 ResolutionSelector 工作流的接管提交计划。
 *  - customSize == null：把 state 三个输入写进每个接了线的选择器（本身是连线的输入不覆盖）。
 *  - customSize != null：把接到这些选择器的 width/height 连线换成这两个数字；不写选择器三个输入。
 * resultSize 供 BuiltFlow 记录本次尺寸（非自定义为官方公式结果，自定义为 align16 后的宽高）。
 */
@VisibleForTesting
internal data class ResolutionTakeoverPlan(
    val selectors: List<String>,
    val state: ResolutionState?,
    val resultSize: Pair<Int, Int>,
    val customSize: Pair<Int, Int>?,
)

/**
 * r63：由定义、工作流与提交体算出本次提交要写的尺寸。
 *  - r65：工作流自带接了线的 ResolutionSelector → 走 [planResolutionTakeover]；旧任务体没有
 *    kwb_resolution_takeover 时仍不写任何尺寸 / 参数（与之前一样）。
 *  - 否则有 image_sizes spec：读 values 里的 "WxH"；exact=true 时不 align16（官方公式结果只保证是 multiple 的倍数），
 *    否则照旧 parseSizes → align16；没选时退回工作流节点当前宽高（同样受 exact 控制）。
 *  - r62 兜底：fallbackTarget 非空时解析 body.kwb_fallback_size（exact 规则相同）。
 */
@VisibleForTesting
internal fun planCustomSizes(defSpecs: JSONArray, wfJson: JSONObject, body: JSONObject): CustomSizePlan {
    val exact = body.optBoolean("kwb_resolution_exact", false)
    val noSize = CustomSizePlan(listOf((-1) to (-1)), null, null)
    if (wiredResolutionSelectorNodes(wfJson).isNotEmpty()) {
        val takeover = planResolutionTakeover(wfJson, body) ?: return noSize
        return CustomSizePlan(listOf((-1) to (-1)), null, null, takeover)
    }
    val sizesSpec = firstSpec(defSpecs, "image_sizes")
    val fallbackTarget = fallbackSizeTargetOf(defSpecs, wfJson)
    val fallbackSize: Pair<Int, Int>? = if (fallbackTarget != null) fallbackSizeOf(body) else null
    val sizes: List<Pair<Int, Int>> = if (sizesSpec != null) {
        val values = body.optJSONObject("values")
        parseSizes(values?.optJSONArray(keyOf(sizesSpec)), exact)
            ?.takeIf { it.isNotEmpty() }
            ?: run {
                // 没选尺寸：退回工作流当前值
                val inputs = wfJson.optJSONObject(sizesSpec.optString("node_id"))?.optJSONObject("inputs")
                val w0 = (inputs?.opt("width") as? Number)?.toInt()
                val h0 = (inputs?.opt("height") as? Number)?.toInt()
                val w = w0?.let { if (exact) it else it.align16() }
                val h = h0?.let { if (exact) it else it.align16() }
                if (w != null && h != null) listOf(w to h) else emptyList()
            }
    } else {
        listOf((-1) to (-1)) // 占位：没有 image_sizes 时不写尺寸
    }
    return CustomSizePlan(sizes, fallbackTarget, fallbackSize)
}

/**
 * r65：自带选择器的接管计划（纯函数）。body 没有 kwb_resolution_takeover → null（旧任务体不写尺寸）。
 * 非自定义：state 写进每个接线的选择器；自定义：按旧自定义规则 parseSizes → align16 解析 size，
 * 并把接到选择器的 width/height 连线换成数字。自定义 size 缺失/非法 → 退回选择器状态，保证尺寸确定。
 */
@VisibleForTesting
internal fun planResolutionTakeover(wf: JSONObject, body: JSONObject): ResolutionTakeoverPlan? {
    val selectors = wiredResolutionSelectorNodes(wf)
    if (selectors.isEmpty()) return null
    val raw = body.optJSONObject(RESOLUTION_TAKEOVER_KEY) ?: return null
    val state = parseResolutionJson(raw) ?: return null
    val custom = if (state.custom) {
        parseSizes(JSONArray().put(raw.optString(RESOLUTION_TAKEOVER_SIZE_KEY)), exact = false)?.firstOrNull()
    } else {
        null
    }
    if (custom != null) return ResolutionTakeoverPlan(selectors, null, custom, custom)
    val plain = if (state.custom) state.copy(custom = false) else state
    val size = officialResolutionSize(plain.aspect, plain.megapixels, plain.multiple) ?: (1024 to 1024)
    return ResolutionTakeoverPlan(selectors, plain, size, null)
}

/**
 * r65：把接管计划写进本次提交用的工作流副本（调用方已在普通参数写入之后调用）。
 *  - 非自定义：把 aspect_ratio / megapixels / multiple 写进每个接了线的选择器；若该输入本身是连线
 *    （JSONArray）则保留原连线，不覆盖。宽高连线不动。
 *  - 自定义：只把值为「连到这些选择器」的 width / height 换成自定义数字；其它字段、选择器参数不动。
 */
@VisibleForTesting
internal fun applyResolutionTakeover(wf: JSONObject, plan: ResolutionTakeoverPlan) {
    val custom = plan.customSize
    if (custom != null) {
        val (w, h) = custom
        val keys = wf.keys()
        while (keys.hasNext()) {
            val nid = keys.next()
            if (nid in plan.selectors) continue
            val inputs = wf.optJSONObject(nid)?.optJSONObject("inputs") ?: continue
            for ((field, value) in listOf("width" to w, "height" to h)) {
                val v = inputs.opt(field) ?: continue
                if (v is JSONArray && v.length() == 2 && v.opt(0) is String && v.opt(1) is Number &&
                    v.optString(0) in plan.selectors
                ) {
                    inputs.put(field, value)
                }
            }
        }
        return
    }
    val state = plan.state ?: return
    for (sid in plan.selectors) {
        val inputs = wf.optJSONObject(sid)?.optJSONObject("inputs") ?: continue
        putSelectorInput(inputs, "aspect_ratio", state.aspect)
        putSelectorInput(inputs, "megapixels", state.megapixels)
        putSelectorInput(inputs, "multiple", state.multiple)
    }
}

/** r65：接管值写入选择器输入；该输入本身是连线（JSONArray）时保持原连线。 */
private fun putSelectorInput(inputs: JSONObject, field: String, value: Any) {
    if (inputs.opt(field) is JSONArray) return
    inputs.put(field, value)
}

private fun firstSpec(specs: JSONArray, type: String): JSONObject? {
    for (i in 0 until specs.length()) {
        val spec = specs.optJSONObject(i) ?: continue
        if (Specs.type(spec) == type) return spec
    }
    return null
}

/**
 * r62：该工作流是否走内置尺寸兜底——定义里没有 image_sizes、工作流没有接到 width/height 的
 * ResolutionSelector、且能找到可写字面量宽高的尺寸节点。返回落点节点 id；不兜底返回 null。
 */
@VisibleForTesting
internal fun fallbackSizeTargetOf(defSpecs: JSONArray, wf: JSONObject): String? {
    if (firstSpec(defSpecs, "image_sizes") != null) return null
    if (workflowHasResolutionSelector(wf)) return null
    return fallbackSizeTarget(wf)
}

/**
 * r62：body 里的兜底尺寸 "WxH"。没有/非法返回 null。
 * r63：body 带 kwb_resolution_exact=true 时按原数字（下限 64，不再 align16）；否则照旧 align16。
 */
@VisibleForTesting
internal fun fallbackSizeOf(body: JSONObject): Pair<Int, Int>? {
    val raw = body.optString("kwb_fallback_size").trim()
    if (raw.isEmpty()) return null
    val exact = body.optBoolean("kwb_resolution_exact", false)
    return parseSizes(JSONArray().put(raw), exact)?.firstOrNull()
}

/** r62：把兜底尺寸写进落点节点（与 image_sizes 分支同款：有 batch_size 就一并置 1）。 */
@VisibleForTesting
internal fun applyFallbackSize(wf: JSONObject, target: String, size: Pair<Int, Int>) {
    val inputs = wf.optJSONObject(target)?.optJSONObject("inputs") ?: return
    inputs.put("width", size.first)
    inputs.put("height", size.second)
    if (inputs.has("batch_size")) inputs.put("batch_size", 1)
}

private fun mirrorTo(spec: JSONObject, wf: JSONObject, value: Any) {
    for ((nid, field) in Specs.extraTargets(spec)) {
        wf.optJSONObject(nid)?.optJSONObject("inputs")?.put(field, value)
    }
}

/** min/max 夹紧（spec 没写就不夹）；值缺失/非法退 spec.default（再退 0）。 */
private fun clampNumber(raw: Any?, fallback: Double, min: Double?, max: Double?): Double {
    var out = when (raw) {
        is Number -> raw.toDouble()
        is String -> raw.toDoubleOrNull()
        else -> null
    } ?: fallback
    min?.let { if (out < it) out = it }
    max?.let { if (out > it) out = it }
    return out
}

/**
 * "WxH" 数组 → (w,h) 列表；解析不了的条目跳过。
 * exact=false（默认，老 body / 自定义宽高）：向下对齐 16、下限 64（老行为不变）。
 * exact=true（r63 选择器状态）：原样保留宽高（官方公式结果只保证是 multiple 的倍数，不能再 align16），下限 64。
 */
@VisibleForTesting
internal fun parseSizes(arr: JSONArray?, exact: Boolean = false): List<Pair<Int, Int>>? {
    if (arr == null) return null
    val out = ArrayList<Pair<Int, Int>>()
    for (i in 0 until arr.length()) {
        val s = arr.optString(i).trim().lowercase()
        val m = Regex("^(\\d+)x(\\d+)$").find(s) ?: continue
        val rawW = m.groupValues[1].toIntOrNull() ?: continue
        val rawH = m.groupValues[2].toIntOrNull() ?: continue
        val w = if (exact) rawW else rawW.align16()
        val h = if (exact) rawH else rawH.align16()
        if (w >= 64 && h >= 64) out.add(w to h)
    }
    return out
}

/** 导入工作流不做 256..2560 的内置夹紧，只对齐 16、下限 64。 */
@VisibleForTesting
internal fun Int.align16(): Int = ((this / 16) * 16).coerceAtLeast(64)
