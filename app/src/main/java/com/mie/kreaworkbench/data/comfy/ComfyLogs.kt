package com.mie.kreaworkbench.data.comfy

import org.json.JSONArray
import org.json.JSONObject

/** ComfyUI 终端日志的一条原始记录：`t` 时间戳，`m` 为 stdout/stderr 原文。 */
data class ComfyLogEntry(val t: String, val m: String)

/** 手机竖屏格式化后的单行日志分类。 */
enum class LogLineKind {
    NORMAL,
    INFO,
    PROGRESS,
    SUCCESS,
    WARN,
    ERROR,
}

/** 手机竖屏格式化后的单行日志。 */
data class FormattedLogLine(
    val text: String,
    val kind: LogLineKind,
)

private val ANSI_CSI_REGEX = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")
private val BARE_SGR_REGEX = Regex("""\[(?:\d{1,3}(?:;\d{1,3})*)m""")
private val TQDM_REGEX = Regex("""(\d{1,3})%\|[^|\r\n]*\|\s*(\d+/\d+)\s*\[([^\]]*)\]""")

/** `/internal/logs/raw` 与 WS `logs` 共用的 entries 解析。坏条目跳过，不抛。 */
fun parseLogEntries(arr: JSONArray?): List<ComfyLogEntry> {
    if (arr == null || arr.length() == 0) return emptyList()
    val out = ArrayList<ComfyLogEntry>(arr.length())
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        out.add(ComfyLogEntry(t = o.optString("t"), m = o.optString("m")))
    }
    return out
}

/** GET `/internal/logs/raw` 的 JSON。缺 entries 当空列表。 */
fun parseRawLogs(json: JSONObject): List<ComfyLogEntry> =
    parseLogEntries(json.optJSONArray("entries"))

/**
 * 解析 `/ws` 文本帧。只认 `type=logs`；其它类型返回 null。
 * 载荷在 `data.entries`。
 */
fun parseWsLogsMessage(text: String): List<ComfyLogEntry>? {
    val o = try {
        JSONObject(text)
    } catch (_: Exception) {
        return null
    }
    if (o.optString("type") != "logs") return null
    val data = o.optJSONObject("data") ?: return emptyList()
    return parseLogEntries(data.optJSONArray("entries"))
}

/**
 * 从 `/ws` 的 `status` 帧取出 `queue_remaining`。
 * 形状：`{type:status, data:{status:{exec_info:{queue_remaining:N}}}}`。
 */
fun parseWsQueueRemaining(text: String): Int? {
    val o = try {
        JSONObject(text)
    } catch (_: Exception) {
        return null
    }
    if (o.optString("type") != "status") return null
    val data = o.optJSONObject("data") ?: return null
    return queueRemainingOf(data)
}

fun queueRemainingOf(data: JSONObject): Int? {
    val status = data.optJSONObject("status") ?: data
    val exec = status.optJSONObject("exec_info") ?: return null
    if (!exec.has("queue_remaining")) return null
    return exec.optInt("queue_remaining")
}

/** GET `/queue` 快照里 running + pending 条数，作 WS status 的兜底。 */
fun queueRemainingFromQueueJson(q: JSONObject): Int =
    (q.optJSONArray("queue_running")?.length() ?: 0) +
        (q.optJSONArray("queue_pending")?.length() ?: 0)

/** 把 entries 的 `m` 按到达顺序原样拼成终端文本，供底层缓冲与兼容保留。 */
fun rawLogText(entries: List<ComfyLogEntry>): String {
    if (entries.isEmpty()) return ""
    val sb = StringBuilder()
    for (e in entries) sb.append(e.m)
    return sb.toString()
}

/** 剥离 ANSI 终端转义色码（含可能丢失 ESC 前缀的 `[32m` / `[0m`）。 */
fun stripAnsiCodes(raw: String): String =
    BARE_SGR_REGEX.replace(ANSI_CSI_REGEX.replace(raw, ""), "")

/**
 * 将原始终端日志整理为适合手机竖屏阅读的清晰行列表：
 * 1. 剥离 ANSI 色码；
 * 2. 模拟终端 `\r` 原地覆写，避免 tqdm 进度条把每一步都堆在屏幕上；
 * 3. 即使多条 tqdm 粘在同一行，也只保留最新进度，并去掉宽方块条精简为竖屏单行；
 * 4. 连续的进度行合并为最新一条（直到进入下一段日志），避免刷屏；
 * 5. 按语义分类，便于界面着色区分。
 */
fun formatLogsForMobile(raw: String, maxLines: Int = 500): List<FormattedLogLine> {
    if (raw.isBlank()) return emptyList()
    val cleaned = stripAnsiCodes(raw).replace("\r\n", "\n")
    val out = ArrayList<FormattedLogLine>()

    for (logical in cleaned.split('\n')) {
        val afterCr = if ('\r' in logical) {
            logical.split('\r').lastOrNull { it.isNotBlank() } ?: ""
        } else {
            logical
        }
        val line = afterCr.trim()
        if (line.isEmpty()) continue

        val tqdmMatches = TQDM_REGEX.findAll(line).toList()
        if (tqdmMatches.isNotEmpty()) {
            val last = tqdmMatches.last()
            val pct = last.groupValues[1]
            val steps = last.groupValues[2]
            val timing = last.groupValues[3].trim()
            val compact = if (timing.isNotEmpty()) {
                "$pct%  $steps  [$timing]"
            } else {
                "$pct%  $steps"
            }
            val item = FormattedLogLine(compact, LogLineKind.PROGRESS)
            if (out.isNotEmpty() && out.last().kind == LogLineKind.PROGRESS) {
                out[out.lastIndex] = item
            } else {
                out.add(item)
            }
            continue
        }

        val kind = classifyLogLine(line)
        val display = if (line.startsWith("[INFO]")) {
            line.removePrefix("[INFO]").trimStart()
        } else {
            line
        }
        if (display.isNotEmpty()) {
            out.add(FormattedLogLine(display, kind))
        }
    }

    return if (out.size > maxLines) out.takeLast(maxLines) else out
}

private fun classifyLogLine(line: String): LogLineKind {
    val lower = line.lowercase()
    return when {
        "prompt executed in" in lower -> LogLineKind.SUCCESS
        "traceback" in lower ||
            "exception" in lower ||
            "error" in lower ||
            "out of memory" in lower ||
            "failed" in lower -> LogLineKind.ERROR
        "warning" in lower || "[warn]" in lower -> LogLineKind.WARN
        line.startsWith("[INFO]") -> LogLineKind.INFO
        else -> LogLineKind.NORMAL
    }
}

/**
 * 内存日志缓冲：按条数和字符数双上限丢掉最旧的，防止长时间监听把内存撑爆。
 */
class ComfyLogBuffer(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxChars: Int = DEFAULT_MAX_CHARS,
) {
    private val items = ArrayList<ComfyLogEntry>()
    private var chars = 0

    @Synchronized
    fun replace(entries: List<ComfyLogEntry>) {
        items.clear()
        chars = 0
        appendLocked(entries)
    }

    @Synchronized
    fun append(entries: List<ComfyLogEntry>) {
        appendLocked(entries)
    }

    @Synchronized
    fun clear() {
        items.clear()
        chars = 0
    }

    @Synchronized
    fun snapshot(): List<ComfyLogEntry> = items.toList()

    @Synchronized
    fun text(): String = rawLogText(items)

    @Synchronized
    fun size(): Int = items.size

    @Synchronized
    fun charCount(): Int = chars

    private fun appendLocked(entries: List<ComfyLogEntry>) {
        if (entries.isEmpty()) return
        for (e in entries) {
            items.add(e)
            chars += e.m.length
        }
        trimLocked()
    }

    private fun trimLocked() {
        while (items.isNotEmpty() && (items.size > maxEntries || chars > maxChars)) {
            val dropped = items.removeAt(0)
            chars -= dropped.m.length
            if (chars < 0) chars = 0
        }
        // 单条就超字符上限：截掉该条头部，仍保留尾部原文，避免一条超长输出撑爆。
        if (items.size == 1 && chars > maxChars) {
            val only = items[0]
            val keep = only.m.takeLast(maxChars)
            items[0] = only.copy(m = keep)
            chars = keep.length
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 2000
        const val DEFAULT_MAX_CHARS = 256_000
    }
}

/** 本机任务是否处于「生成出图」阶段：提交中 / 排队 / 运行中。下载已算出图结束。 */
fun ownJobGenerating(phases: Iterable<String>): Boolean =
    phases.any { it == "submitting" || it == "queued" || it == "running" }