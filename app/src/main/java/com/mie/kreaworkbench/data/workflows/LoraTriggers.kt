package com.mie.kreaworkbench.data.workflows

import org.json.JSONObject
import java.util.Locale

/**
 * LoRA 触发词纯函数（r68）：匹配键归一化、输入清理、绑定 JSON 读写。
 * 只依赖 org.json 与 Kotlin/JDK 标准库，不引用 Android，方便单测直接调用。
 */

const val LORA_TRIGGERS_VERSION = 1
const val LORA_TRIGGER_MAX_CHARS = 500
const val LORA_PROMPT_CAP = 12000

/**
 * 全局绑定表的匹配键：
 * 1. 去掉首尾空白；
 * 2. 反斜杠 `\` 全部换成 `/`；
 * 3. 转小写（Locale.ROOT）。
 * 不同子目录下的同名文件保留路径差异，不合并。
 */
fun loraTriggerKey(fileName: String): String =
    fileName.trim().replace('\\', '/').lowercase(Locale.ROOT)

/** 文件名是否可用于绑定/触发（排除空串与 None）。 */
fun isUsableLoraFile(fileName: String): Boolean {
    val trimmed = fileName.trim()
    return trimmed.isNotEmpty() && !trimmed.equals("None", ignoreCase = true)
}

/** 输入时把换行换成空格，其余字符原样保留（含逗号与编辑中的尾随空格），最多 500 字。 */
fun sanitizeLoraTriggerInput(raw: String): String =
    raw.replace("\r\n", " ")
        .replace('\n', ' ')
        .replace('\r', ' ')
        .take(LORA_TRIGGER_MAX_CHARS)

/**
 * 更新内存绑定表：
 * - 无效文件名（空或 None）原样返回；
 * - 保存时去掉首尾空白；为空则删除该键。
 */
fun updateLoraTriggerBinding(
    bindings: Map<String, String>,
    fileName: String,
    rawTrigger: String,
): Map<String, String> {
    if (!isUsableLoraFile(fileName)) return bindings
    val key = loraTriggerKey(fileName)
    if (key.isEmpty()) return bindings
    val cleaned = sanitizeLoraTriggerInput(rawTrigger).trim()
    return if (cleaned.isEmpty()) bindings - key else bindings + (key to cleaned)
}

/**
 * 解析 `lora_triggers.json`：格式 `{"version":1,"bindings":{"<匹配键>":"<触发词>"}}`。
 * 文件内容损坏、非 JSON、缺少 bindings 或字段类型异常时返回空表，不抛错。
 */
fun parseLoraTriggersJson(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    return try {
        val root = JSONObject(raw)
        val bindings = root.optJSONObject("bindings") ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        val keys = bindings.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val value = bindings.opt(k) as? String ?: continue
            val normKey = loraTriggerKey(k)
            val trimmedVal = sanitizeLoraTriggerInput(value).trim()
            if (normKey.isNotEmpty() && trimmedVal.isNotEmpty()) {
                out[normKey] = trimmedVal
            }
        }
        out
    } catch (_: Exception) {
        emptyMap()
    }
}

/** 序列化为 `{"version":1,"bindings":{...}}`，按键排序输出，忽略空键或空值。 */
fun encodeLoraTriggersJson(bindings: Map<String, String>): String {
    val map = JSONObject()
    bindings.toSortedMap().forEach { (k, v) ->
        val normKey = loraTriggerKey(k)
        val trimmedVal = sanitizeLoraTriggerInput(v).trim()
        if (normKey.isNotEmpty() && trimmedVal.isNotEmpty()) {
            map.put(normKey, trimmedVal)
        }
    }
    return JSONObject()
        .put("version", LORA_TRIGGERS_VERSION)
        .put("bindings", map)
        .toString()
}

/**
 * 按「模型和采样」页从上到下的顺序收集本次生效且需要注入的触发词列表（r69）：
 * 1. 仅限生效加载器（loraLoaderActive），按节点号数字升序；
 * 2. 同 Power 节点内按槽号数字升序（含添加出来的槽）；
 * 3. 开关开着、当前文件有效且非 None、全局绑定非空；
 * 4. 同一个 LoRA 文件（按匹配键）在多个槽开着时只取第一次出现。
 */
fun activeLoraTriggers(
    wf: JSONObject?,
    entries: List<LoraEntry>,
    loraOn: Map<String, Boolean>,
    bindings: Map<String, String>,
    fileOf: (LoraEntry) -> String,
): List<String> {
    if (wf == null || entries.isEmpty() || bindings.isEmpty()) return emptyList()
    val ordered = entries
        .filter { loraLoaderActive(wf, it.nodeId) }
        .sortedWith(
            compareBy(
                { it.nodeId.toIntOrNull() ?: Int.MAX_VALUE },
                { it.nodeId },
                { loraSlotNumber(it.slot) ?: Int.MAX_VALUE },
                { it.slot.orEmpty() },
            ),
        )
    val seenFiles = HashSet<String>()
    val result = ArrayList<String>()
    for (entry in ordered) {
        val on = loraOn[entry.key] ?: entry.defaultOn
        if (!on) continue
        val file = fileOf(entry)
        if (!isUsableLoraFile(file)) continue
        val fileKey = loraTriggerKey(file)
        if (!seenFiles.add(fileKey)) continue
        val trigger = bindings[fileKey]?.trim().orEmpty()
        if (trigger.isNotEmpty()) result.add(trigger)
    }
    return result
}

/**
 * 把触发词拼到底文字最前面（r69）：
 * - 逐字区分大小写去重：底文字已包含该触发词，或前面已加入的触发词已包含它 → 跳过；
 * - 触发词本身以 `,` `，` `;` `；` 结尾时只补一个空格，否则补 `, `；
 * - 底为空时不留末尾多余的 `, ` 或空格；
 * - 没有触发词需要加入时返回 base 原文（逐字不变）；
 * - 加入后超过 maxChars 从末尾截断（触发词保留在最前面）。
 */
fun prependLoraTriggers(
    triggers: List<String>,
    base: String,
    maxChars: Int = LORA_PROMPT_CAP,
): String {
    val kept = ArrayList<String>()
    for (raw in triggers) {
        val t = raw.trim()
        if (t.isEmpty()) continue
        if (base.contains(t)) continue
        if (kept.any { it.contains(t) }) continue
        kept.add(t)
    }
    if (kept.isEmpty()) return base
    val effectiveBase = if (base.isBlank()) "" else base
    val sb = StringBuilder()
    for ((i, t) in kept.withIndex()) {
        sb.append(t)
        if (i < kept.lastIndex || effectiveBase.isNotEmpty()) {
            val last = t.last()
            if (last == ',' || last == '，' || last == ';' || last == '；') {
                sb.append(' ')
            } else {
                sb.append(", ")
            }
        }
    }
    if (effectiveBase.isNotEmpty()) sb.append(effectiveBase)
    return sb.toString().take(maxChars)
}

/**
 * 计算本次提交是否需要用带触发词的提示词覆盖 values/body.prompt（r69）：
 * - 普通生成时若框里为空（或仅空白），以工作流默认提示词 defaultPrompt 为底；
 * - 临时词 / 高级抽卡（isOverride=true）直接以 shownPrompt 为底；
 * - 没有实际新加触发词时返回 null，调用方不改动提交内容。
 */
fun applyLoraTriggers(
    triggers: List<String>,
    shownPrompt: String,
    defaultPrompt: String,
    isOverride: Boolean,
    maxChars: Int = LORA_PROMPT_CAP,
): String? {
    if (triggers.isEmpty()) return null
    val base = if (isOverride) {
        shownPrompt
    } else {
        shownPrompt.trim().takeIf { it.isNotEmpty() } ?: defaultPrompt
    }
    val merged = prependLoraTriggers(triggers, base, maxChars)
    return if (merged != base) merged else null
}
