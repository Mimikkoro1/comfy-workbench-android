package com.mie.kreaworkbench.data.workflows

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * r63：ComfyUI 官方 ResolutionSelector 的同款参数与算法（纯函数，JVM 可测）。
 * 来源：comfy_extras/nodes_resolution.py（ComfyUI v0.47.1）。
 * App 只在本地按官方公式算宽高，提交时写进落点节点的 width/height，不往工作流里插节点。
 */

/** 官方 ASPECT_RATIOS 表（按源码顺序；label 用官方英文原文，界面直接显示）。 */
data class AspectRatioOption(val label: String, val widthRatio: Int, val heightRatio: Int)

val RESOLUTION_ASPECT_RATIOS: List<AspectRatioOption> = listOf(
    AspectRatioOption("1:1 (Square)", 1, 1),
    AspectRatioOption("2:3 (Portrait Photo)", 2, 3),
    AspectRatioOption("3:2 (Photo)", 3, 2),
    AspectRatioOption("3:4 (Portrait Standard)", 3, 4),
    AspectRatioOption("4:3 (Standard)", 4, 3),
    AspectRatioOption("9:16 (Portrait Widescreen)", 9, 16),
    AspectRatioOption("16:9 (Widescreen)", 16, 9),
    AspectRatioOption("21:9 (Ultrawide)", 21, 9),
)

val RESOLUTION_ASPECT_LABELS: List<String> = RESOLUTION_ASPECT_RATIOS.map { it.label }

const val RESOLUTION_DEFAULT_ASPECT = "1:1 (Square)"
const val RESOLUTION_MP_MIN = 0.1
const val RESOLUTION_MP_MAX = 16.0
const val RESOLUTION_MULTIPLE_MIN = 8
const val RESOLUTION_MULTIPLE_MAX = 128
const val RESOLUTION_MULTIPLE_STEP = 4
const val RESOLUTION_MULTIPLE_DEFAULT = 8

/** last_values.json 顶层私有键（不进 values、不参与填参）。 */
const val RESOLUTION_JSON_KEY = "kwb_resolution"

/** r65：提交体私有键——自带接了线的 ResolutionSelector 的接管状态（aspect / mp / multiple / custom + size）。 */
const val RESOLUTION_TAKEOVER_KEY = "kwb_resolution_takeover"
const val RESOLUTION_TAKEOVER_SIZE_KEY = "size"

/** 选择器状态：比例 + 百万像素 + 对齐倍数 + 是否自定义宽高。 */
data class ResolutionState(
    val aspect: String = RESOLUTION_DEFAULT_ASPECT,
    val megapixels: Double = 1.0,
    val multiple: Int = RESOLUTION_MULTIPLE_DEFAULT,
    val custom: Boolean = false,
)

/** restore 的结果：选择器状态 + 最终要提交的 "WxH"。 */
data class ResolutionRestore(val state: ResolutionState, val size: String)

fun aspectOption(label: String): AspectRatioOption? = RESOLUTION_ASPECT_RATIOS.firstOrNull { it.label == label }

/**
 * 官方公式：
 *   total_pixels = megapixels * 1024 * 1024
 *   scale = sqrt(total_pixels / (w_ratio * h_ratio))
 *   width  = round(w_ratio * scale / multiple) * multiple
 *   height = round(h_ratio * scale / multiple) * multiple
 * Python round 是四舍六入五成双 → Math.rint（不是 kotlin.math.round）。
 * 比例未知 / 数值非法返回 null。
 */
fun officialResolutionSize(aspect: String, megapixels: Double, multiple: Int): Pair<Int, Int>? {
    val opt = aspectOption(aspect) ?: return null
    if (!megapixels.isFinite() || megapixels <= 0.0) return null
    if (multiple <= 0) return null
    val totalPixels = megapixels * 1024.0 * 1024.0
    val scale = sqrt(totalPixels / (opt.widthRatio.toDouble() * opt.heightRatio.toDouble()))
    val width = (Math.rint(opt.widthRatio * scale / multiple) * multiple).toInt()
    val height = (Math.rint(opt.heightRatio * scale / multiple) * multiple).toInt()
    if (width <= 0 || height <= 0) return null
    return width to height
}

/** 百万像素夹到 0.1 – 16.0，保留两位小数；NaN / 无穷回默认 1.0。 */
fun clampResolutionMegapixels(value: Double): Double {
    if (!value.isFinite()) return 1.0
    val clamped = value.coerceIn(RESOLUTION_MP_MIN, RESOLUTION_MP_MAX)
    return Math.round(clamped * 100.0) / 100.0
}

/** 对齐倍数夹到 8 – 128，按步进 4 吸附到最近的合法值（12 的合法倍数为 8, 12, …, 128）。 */
fun clampResolutionMultiple(value: Int): Int {
    val steps = Math.round((value - RESOLUTION_MULTIPLE_MIN).toDouble() / RESOLUTION_MULTIPLE_STEP)
    val snapped = RESOLUTION_MULTIPLE_MIN + steps.toInt() * RESOLUTION_MULTIPLE_STEP
    return snapped.coerceIn(RESOLUTION_MULTIPLE_MIN, RESOLUTION_MULTIPLE_MAX)
}

/** 合法化任意来源的状态：非法比例 → 默认；mp / multiple 夹紧；custom 原样。 */
fun sanitizeResolutionState(aspect: String?, megapixels: Double?, multiple: Int?, custom: Boolean): ResolutionState {
    val a = aspect?.takeIf { aspectOption(it) != null } ?: RESOLUTION_DEFAULT_ASPECT
    return ResolutionState(
        aspect = a,
        megapixels = clampResolutionMegapixels(megapixels ?: Double.NaN),
        multiple = clampResolutionMultiple(multiple ?: RESOLUTION_MULTIPLE_DEFAULT),
        custom = custom,
    )
}

private val SIZE_LITERAL = Regex("^(\\d+)[xX×](\\d+)$")

/** 解析 "WxH" 字面量（不夹紧、不对齐）；非法返回 null。 */
fun parseSizeLiteral(raw: String?): Pair<Int, Int>? {
    val s = raw?.trim() ?: return null
    val m = SIZE_LITERAL.find(s) ?: return null
    val w = m.groupValues[1].toIntOrNull() ?: return null
    val h = m.groupValues[2].toIntOrNull() ?: return null
    if (w <= 0 || h <= 0) return null
    return w to h
}

/**
 * 3.2 反推：由旧宽高得到选择器状态。
 *  - 比例：官方 8 项里宽高比最接近的（对数差）。
 *  - 百万像素：W × H ÷ (1024 × 1024)，保留两位小数，夹到 0.1 – 16.0。
 *  - multiple：先试 8，再扫 8..128 步进 4，找能正好算出 W × H 的。
 *  - 都找不到 → custom=true（调用方保留旧精确宽高，提交仍走 align16）。
 */
fun deriveResolutionState(width: Int, height: Int): ResolutionState {
    if (width <= 0 || height <= 0) return ResolutionState()
    val ratio = width.toDouble() / height.toDouble()
    val aspect = RESOLUTION_ASPECT_RATIOS.minByOrNull {
        abs(ln(ratio) - ln(it.widthRatio.toDouble() / it.heightRatio.toDouble()))
    } ?: return ResolutionState()
    val mp = (Math.round(width.toDouble() * height.toDouble() / (1024.0 * 1024.0) * 100.0) / 100.0)
        .coerceIn(RESOLUTION_MP_MIN, RESOLUTION_MP_MAX)
    var first: Int? = null
    for (m in RESOLUTION_MULTIPLE_MIN..RESOLUTION_MULTIPLE_MAX step RESOLUTION_MULTIPLE_STEP) {
        if (officialResolutionSize(aspect.label, mp, m) == (width to height)) {
            if (m == RESOLUTION_MULTIPLE_DEFAULT) return ResolutionState(aspect.label, mp, m, custom = false)
            if (first == null) first = m
        }
    }
    if (first != null) return ResolutionState(aspect.label, mp, first, custom = false)
    return ResolutionState(aspect.label, mp, RESOLUTION_MULTIPLE_DEFAULT, custom = true)
}

/** 状态 → last_values 私有键 kwb_resolution 的对象。 */
fun resolutionStateToJson(state: ResolutionState): JSONObject = JSONObject()
    .put("aspect", if (aspectOption(state.aspect) != null) state.aspect else RESOLUTION_DEFAULT_ASPECT)
    .put("mp", clampResolutionMegapixels(state.megapixels))
    .put("multiple", clampResolutionMultiple(state.multiple))
    .put("custom", state.custom)

/**
 * 读 kwb_resolution 对象。缺字段 / 非法值不崩：比例退回默认，mp 缺省或非法 → 1.0，
 * multiple 缺省或非法 → 8，custom 缺省 false。
 */
fun parseResolutionJson(obj: JSONObject?): ResolutionState? {
    if (obj == null) return null
    val aspect = obj.optString("aspect").takeIf { aspectOption(it) != null } ?: RESOLUTION_DEFAULT_ASPECT
    val mp = if (obj.has("mp")) {
        val d = obj.optDouble("mp", Double.NaN)
        if (d.isFinite() && d > 0.0) clampResolutionMegapixels(d) else 1.0
    } else {
        1.0
    }
    val multiple = if (obj.has("multiple")) {
        val i = obj.optInt("multiple", RESOLUTION_MULTIPLE_DEFAULT)
        clampResolutionMultiple(i)
    } else {
        RESOLUTION_MULTIPLE_DEFAULT
    }
    return ResolutionState(aspect, mp, multiple, custom = obj.optBoolean("custom", false))
}

/**
 * restore 时的分辨率决策（3.2 读取顺序）：
 * 1) 有 kwb_resolution → 直接用（非自定义按公式重算尺寸；自定义保留存档精确宽高）。
 * 2) 没有 → 取旧 "WxH"（savedSizes 第一个可解析项）；没有则取节点当前宽高；反推。
 *    r62 及更早的提交端 parseSizes 会先把宽高向下对齐 16、下限 64——旧存档实际出图是这对「生效宽高」。
 *    反推用生效宽高（多数旧预设本就是 16 的倍数，结果与原始宽高一致；1728×972 的生效值是 1728×960），
 *    保证升级后选择器/自定义算出的尺寸与 r62 实际提交的尺寸完全一致。
 * 3) 都没有 → 官方默认 1:1 / 1.0 / 8 → 1024x1024。
 */
private fun legacySubmitSize(width: Int, height: Int): Pair<Int, Int> =
    ((width / 16) * 16).coerceAtLeast(64) to ((height / 16) * 16).coerceAtLeast(64)

fun restoreResolution(
    saved: JSONObject?,
    savedSizes: List<String>,
    nodeWidth: Int?,
    nodeHeight: Int?,
): ResolutionRestore {
    val savedWh = savedSizes.asSequence().mapNotNull { parseSizeLiteral(it) }.firstOrNull()
    val nodeWh = if (nodeWidth != null && nodeHeight != null && nodeWidth > 0 && nodeHeight > 0) {
        nodeWidth to nodeHeight
    } else {
        null
    }
    val fallbackDefault = ResolutionRestore(ResolutionState(), "1024x1024")
    val stored = saved?.optJSONObject(RESOLUTION_JSON_KEY)?.let { parseResolutionJson(it) }
    if (stored != null) {
        if (stored.custom) {
            val wh = savedWh ?: nodeWh ?: return fallbackDefault
            val eff = legacySubmitSize(wh.first, wh.second)
            return ResolutionRestore(stored, "${eff.first}x${eff.second}")
        }
        val size = officialResolutionSize(stored.aspect, stored.megapixels, stored.multiple) ?: return fallbackDefault
        return ResolutionRestore(stored, "${size.first}x${size.second}")
    }
    val wh = savedWh ?: nodeWh ?: return fallbackDefault
    val eff = legacySubmitSize(wh.first, wh.second)
    val derived = deriveResolutionState(eff.first, eff.second)
    return ResolutionRestore(derived, "${eff.first}x${eff.second}")
}

/**
 * r65：自带接了线的 ResolutionSelector 工作流，内置选择器的初始状态：
 * 1) 已有 kwb_resolution → 直接用它（自定义保留存档 sizes 的生效宽高；非自定义按公式算）。
 * 2) 否则读选择器节点三个输入（aspect_ratio / megapixels / multiple）；以前在参数页改过的值
 *    存在 last_values 的 values「节点id|字段」里，存在则盖过节点原值。
 * 3) 读不到或非法 → 官方默认 1:1 / 1.0 / 8（比例必须是官方 8 项之一，mp / multiple 走夹紧）。
 * 节点输入本身是连线（JSONArray）视作读不到，回默认。
 */
fun restoreTakeoverResolution(
    saved: JSONObject?,
    savedSizes: List<String>,
    selectorNodeId: String,
    selectorInputs: JSONObject?,
): ResolutionRestore {
    val stored = saved?.optJSONObject(RESOLUTION_JSON_KEY)?.let { parseResolutionJson(it) }
    if (stored != null) {
        if (stored.custom) {
            val wh = savedSizes.asSequence().mapNotNull { parseSizeLiteral(it) }.firstOrNull()
            val size = wh?.let { legacySubmitSize(it.first, it.second) } ?: (1024 to 1024)
            return ResolutionRestore(stored, "${size.first}x${size.second}")
        }
        val size = officialResolutionSize(stored.aspect, stored.megapixels, stored.multiple) ?: (1024 to 1024)
        return ResolutionRestore(stored, "${size.first}x${size.second}")
    }
    val values = saved?.optJSONObject("values")
    fun pick(field: String): Any? {
        val key = "$selectorNodeId|$field"
        if (values != null && values.has(key)) {
            val v = values.opt(key)
            if (v != null && v != JSONObject.NULL) return v
        }
        val v = selectorInputs?.opt(field)
        return if (v != null && v != JSONObject.NULL) v else null
    }
    val aspect = (pick("aspect_ratio") as? String)?.trim()
    val mp = (pick("megapixels") as? Number)?.toDouble()
        ?: (pick("megapixels") as? String)?.toDoubleOrNull()
    val multiple = (pick("multiple") as? Number)?.toInt()
        ?: (pick("multiple") as? String)?.toIntOrNull()
    val state = sanitizeResolutionState(aspect, mp, multiple, custom = false)
    val size = officialResolutionSize(state.aspect, state.megapixels, state.multiple) ?: (1024 to 1024)
    return ResolutionRestore(state, "${size.first}x${size.second}")
}

/**
 * r63：图片工作流是否启用 App 的官方样式选择器。
 * r65：工作流自带接了线的 ResolutionSelector 的图片工作流也启用——内置选择器接管；
 * 视频永不启用（沿用 VideoSizeRow）；
 * 其余有 image_sizes 定义或 r62 兜底落点（fallbackNode != null）的图片工作流启用。
 */
fun appResolutionSelectorApplies(
    outputKind: String,
    hasImageSizesSpec: Boolean,
    fallbackNode: String?,
    workflowHasOwnSelector: Boolean,
): Boolean = outputKind != "video" && (workflowHasOwnSelector || hasImageSizesSpec || fallbackNode != null)

/** r65：接管后「模型和采样」页不显示的三个 ResolutionSelector 输入字段。 */
val RESOLUTION_SELECTOR_TAKEOVER_FIELDS: Set<String> = setOf("aspect_ratio", "megapixels", "multiple")

/**
 * r65：图片工作流自带接了线的 ResolutionSelector 时，由「尺寸与张数」的内置选择器接管；
 * 返回读取来源节点（节点号升序第一个）。视频永不接管；孤立节点不算。
 */
fun resolutionTakeoverSelectorNode(outputKind: String, wf: JSONObject?): String? =
    if (outputKind == "video") null else wf?.let { wiredResolutionSelectorNodes(it).firstOrNull() }

/** r65：接管后要从「模型和采样」页藏掉的 spec key（只藏显示，不改 definition / 导入勾选）。 */
fun resolutionTakeoverHiddenSpecKeys(outputKind: String, wf: JSONObject?): Set<String> {
    if (outputKind == "video" || wf == null) return emptySet()
    return wiredResolutionSelectorNodes(wf).flatMap { sid ->
        RESOLUTION_SELECTOR_TAKEOVER_FIELDS.map { "$sid|$it" }
    }.toSet()
}

/**
 * r63：提交体是否写 kwb_resolution_exact（选择器状态、非自定义 → true，提交端不对结果做 align16）。
 * 自定义状态 / 视频（resolutionState 为 null）→ false；r65 起自带 ResolutionSelector 也走内置选择器。
 */
fun resolutionExactFlag(resolution: ResolutionState?): Boolean = resolution != null && !resolution.custom
