package com.mie.kreaworkbench.data.workflows

import org.json.JSONArray
import org.json.JSONObject

/**
 * r66：「模型和采样」页按节点分卡用的纯函数。
 * 只读 API 工作流，不引用 Android，不改工作流、不改 LoRA 识别与提交。
 */

/** 连线引用：[字符串节点号, 数字输出槽]。 */
fun isLink(value: Any?): Boolean =
    value is JSONArray && value.length() == 2 && value.opt(0) is String && value.opt(1) is Number

/**
 * LoRA 加载器是否生效：节点存在，inputs.model 是连线，且连线指向的节点也存在。
 * Power 节点和单加载器节点共用这一判断；不看 clip、输出引用或槽的开关。
 */
fun loraLoaderActive(wf: JSONObject, nodeId: String): Boolean {
    val node = wf.optJSONObject(nodeId) ?: return false
    val link = node.optJSONObject("inputs")?.opt("model") ?: return false
    if (!isLink(link)) return false
    return wf.optJSONObject((link as JSONArray).optString(0)) != null
}

/** 节点显示名：_meta.title 去首尾空白后非空就用它，否则用 class_type。 */
fun nodeDisplayName(wf: JSONObject, nodeId: String): String {
    val node = wf.optJSONObject(nodeId) ?: return ""
    val title = node.optJSONObject("_meta")?.optString("title").orEmpty().trim()
    return title.ifBlank { node.optString("class_type") }
}

/**
 * LoRA 卡片标题里的来源名：model 连线直接指向的节点显示名。
 * 该上游是 GetNode / SetNode 且名字带 Get_ / Set_ 前缀时去掉一层前缀（去完为空则保留）；
 * 不做其它穿透。
 */
fun loraUpstreamName(wf: JSONObject, nodeId: String): String {
    val link = wf.optJSONObject(nodeId)?.optJSONObject("inputs")?.opt("model") ?: return ""
    if (!isLink(link)) return ""
    val upstreamId = (link as JSONArray).optString(0)
    val upstream = wf.optJSONObject(upstreamId) ?: return ""
    val name = nodeDisplayName(wf, upstreamId)
    if (baseClass(upstream.optString("class_type")) !in setOf("GetNode", "SetNode")) return name
    val stripped = when {
        name.startsWith("Get_") -> name.removePrefix("Get_")
        name.startsWith("Set_") -> name.removePrefix("Set_")
        else -> name
    }
    return stripped.ifBlank { name }
}

private val SAMPLER_NODE_CLASSES = setOf(
    "KSampler",
    "KSamplerAdvanced",
    "SamplerCustom",
    "SamplerCustomAdvanced",
    "QwenImage21FastSampler",
)

/** 采样器节点：class_type 的 baseClass 精确属于五种采样器之一（带 Sampling 的其它节点不算）。 */
fun isSamplerNode(wf: JSONObject, nodeId: String): Boolean {
    val node = wf.optJSONObject(nodeId) ?: return false
    return baseClass(node.optString("class_type")) in SAMPLER_NODE_CLASSES
}

/**
 * 本页可见采样器卡片的标题（nodeId → 标题）。输入只应包含有可见参数的采样器节点。
 * 基础名（节点显示名）唯一时直接用；重名时按 noise_seed → seed → latent_image 取直接上游显示名，
 * 区分名拿不到或加重名后仍重复则回退「基础名 · #节点号」。不穿透上游节点。
 */
fun samplerCardTitles(wf: JSONObject, samplerNodeIds: List<String>): Map<String, String> {
    val ids = samplerNodeIds.distinct()
    val baseNames = ids.associateWith { nodeDisplayName(wf, it) }
    val baseCounts = baseNames.values.groupingBy { it }.eachCount()
    val candidates = HashMap<String, String>()
    for (id in ids) {
        if (baseCounts.getValue(baseNames.getValue(id)) == 1) continue
        val distinguisher = samplerDistinguisher(wf, id)
        if (distinguisher.isNotBlank()) {
            candidates[id] = "${baseNames.getValue(id)} · $distinguisher"
        }
    }
    val titlesWithCandidate = ids.associateWith { id ->
        if (baseCounts.getValue(baseNames.getValue(id)) == 1) baseNames.getValue(id) else candidates[id]
    }
    val titleCounts = titlesWithCandidate.values.filterNotNull().groupingBy { it }.eachCount()
    val out = LinkedHashMap<String, String>()
    for (id in ids) {
        val base = baseNames.getValue(id)
        val candidate = titlesWithCandidate[id]
        out[id] = if (baseCounts.getValue(base) == 1) {
            base
        } else if (candidate != null && titleCounts[candidate] == 1) {
            candidate
        } else {
            "$base · #$id"
        }
    }
    return out
}

private fun samplerDistinguisher(wf: JSONObject, nodeId: String): String {
    val inputs = wf.optJSONObject(nodeId)?.optJSONObject("inputs") ?: return ""
    for (field in listOf("noise_seed", "seed", "latent_image")) {
        val link = inputs.opt(field)
        if (!isLink(link)) continue
        val name = nodeDisplayName(wf, (link as JSONArray).optString(0))
        if (name.isNotBlank()) return name
    }
    return ""
}
