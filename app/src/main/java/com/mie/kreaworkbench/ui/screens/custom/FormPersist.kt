package com.mie.kreaworkbench.ui.screens.custom

import com.mie.kreaworkbench.data.workflows.Specs
import com.mie.kreaworkbench.data.workflows.RESOLUTION_JSON_KEY
import com.mie.kreaworkbench.data.workflows.ResolutionState
import com.mie.kreaworkbench.data.workflows.resolutionStateToJson
import org.json.JSONArray
import org.json.JSONObject

/**
 * r61：表单刷盘的准入判定与 last_values 文档组装——纯逻辑、无 Android 依赖（JVM 可测）。
 *
 * 背景（断线重连后切工作流参数「回溯」）：断线窗口里「内存现值」和「盘上 last_values」被拆开
 * ——旧实现 loading 包住选项网络、flush 在 loading 时取消防抖且不写盘、换绑只在防抖还活着时
 * 才刷盘。切工作流时上一工作流的新参数不落盘，restore 读回旧快照。三个准入函数用
 * [CustomModel] 的 loadedId（restore 完成后内存表单所属的工作流 id）裁决，不再看
 * 「choices 是否拉完」：选项网络挂多久都不影响编辑落盘与换绑刷盘。
 */
internal object FormPersist {

    /** persist() 能否挂防抖 job：必须有绑定 id，且该 id 的表单已 restore 完成。
     *  表单未就绪时拍快照会拍到上一工作流的残值/空表单——宁可丢这一次编辑，不串写、不盖盘。 */
    fun canSchedulePersist(boundId: String?, loadedId: String?): Boolean =
        boundId != null && boundId == loadedId

    /** flushPersist / onCleared 是否应当立即写盘：确有挂起编辑 + 绑定 id 的表单已就绪。
     *  r58.1 原则不变：restore 未完成时内存可能是空表单或上一工作流的残值，不许盖盘上的好数据。 */
    fun shouldFlushNow(boundId: String?, loadedId: String?, pending: Boolean, specsEmpty: Boolean): Boolean =
        pending && !specsEmpty && boundId != null && boundId == loadedId

    /** bind() 换绑时 previous 是否要写盘：previous 表单已 restore 完成。
     *  与旧实现的关键差别：不再要求「防抖 job 还活着」——断线窗口里防抖可能已被 flush
     *  取消过（旧路径取消且不写盘），或防抖已跑完而盘上仍是更早的快照，这两种情况
     *  以前都会丢编辑 → 切换后 restore 读回旧值（参数回溯）。 */
    fun shouldFlushPrevious(previous: String?, loadedId: String?, specsEmpty: Boolean): Boolean =
        previous != null && !specsEmpty && previous == loadedId

    /** 快照写盘前的最后核验：快照 id 必须仍是当前已就绪表单的 id；其间发生过换绑就丢弃，防串写。 */
    fun snapshotStillValid(snapId: String, loadedId: String?): Boolean = snapId == loadedId
}

/** 换绑 / flush / 防抖共用的落盘载荷：调度当下拍的 (id, 文档)，写盘用快照、不读后来的活内存。 */
internal data class FormSnapshot(val id: String, val doc: JSONObject)

/**
 * 从表单内存状态组 last_values 文档（persistNow 与快照共用）。
 * 入参即拷贝：返回的 JSONObject 不持有任何传入集合的引用，之后内存被 restore/换绑改掉
 * 也不影响这份文档（快照语义）。
 */
internal fun buildLastValuesDoc(
    specs: List<JSONObject>,
    textValues: Map<String, String>,
    boolValues: Map<String, Boolean>,
    randomOn: Map<String, Boolean>,
    sizesSelected: List<String>,
    batchSize: Int,
    drawCat: String,
    drawInc: String,
    drawExc: String,
    loraOn: Map<String, Boolean>,
    loraStrength: Map<String, String>,
    loraFile: Map<String, String>,
    loraAdded: List<String>,
    /** r63：官方样式分辨率选择器状态；null（视频 / 自带 ResolutionSelector）不写私有键。 */
    resolution: ResolutionState? = null,
): JSONObject {
    val values = JSONObject()
    for (spec in specs) {
        val key = Specs.key(spec)
        when (Specs.type(spec)) {
            "text", "prompt_pool", "select", "model" -> values.put(key, textValues[key].orEmpty())
            "int", "int_random" -> values.put(key, textValues[key]?.toLongOrNull() ?: 0L)
            "float" -> values.put(key, textValues[key]?.toDoubleOrNull() ?: 0.0)
            "bool" -> values.put(key, boolValues[key] ?: false)
            "image_sizes" -> values.put(key, JSONArray(sizesSelected))
        }
    }
    val randoms = JSONObject()
    randomOn.forEach { (k, v) -> randoms.put(k, v) }
    // LoRA 私有键（round16）：不进 values（否则会被当成 spec 值）；强度只存合法有限的数字
    val loraOnDoc = JSONObject()
    loraOn.forEach { (k, v) -> loraOnDoc.put(k, v) }
    val loraStrengthDoc = JSONObject()
    loraStrength.forEach { (k, v) ->
        v.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { loraStrengthDoc.put(k, it) }
    }
    // r59：文件名（空串不存）与添加的槽，同属不进 values 的私有键
    val loraFileDoc = JSONObject()
    loraFile.forEach { (k, v) -> if (v.isNotBlank()) loraFileDoc.put(k, v) }
    val loraAddedArr = JSONArray()
    loraAdded.forEach { loraAddedArr.put(it) }
    val doc = JSONObject()
        .put("values", values)
        .put("sizes", JSONArray(sizesSelected))
        .put("random", randoms)
        .put("batch", batchSize)
        .put(
            "kwb_draw_filter",
            JSONObject().put("cat", drawCat).put("inc", drawInc).put("exc", drawExc),
        )
        .put("kwb_lora_on", loraOnDoc)
        .put("kwb_lora_strength", loraStrengthDoc)
        .put("kwb_lora_file", loraFileDoc)
        .put("kwb_lora_added", loraAddedArr)
    // r63：选择器状态（aspect / mp / multiple / custom）存私有键 kwb_resolution，
    // 不进 values、不参与填参；提交用的仍是 sizesSelected 的 "WxH"，提交链路与存档格式不变。
    if (resolution != null) doc.put(RESOLUTION_JSON_KEY, resolutionStateToJson(resolution))
    return doc
}
