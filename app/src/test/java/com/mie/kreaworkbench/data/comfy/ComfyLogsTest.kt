package com.mie.kreaworkbench.data.comfy

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r76：/internal/logs/raw 与 /ws logs 解析、缓冲裁剪及竖屏格式化。 */
class ComfyLogsTest {

    @Test
    fun parseRawLogsKeepsTimestampAndRawMessage() {
        val json = JSONObject(
            """
            {"entries":[
              {"t":"2026-01-01T00:00:00","m":"got prompt\n"},
              {"t":"2026-01-01T00:00:01","m":"\r 50%|████      | 10/20"},
              {"t":"2026-01-01T00:00:02","m":"Prompt executed in 1.2s\n"}
            ],"size":{"cols":80,"rows":24}}
            """.trimIndent(),
        )
        val entries = parseRawLogs(json)
        assertEquals(3, entries.size)
        assertEquals("got prompt\n", entries[0].m)
        assertEquals("\r 50%|████      | 10/20", entries[1].m)
        assertEquals(
            "got prompt\n\r 50%|████      | 10/20Prompt executed in 1.2s\n",
            rawLogText(entries),
        )
    }

    @Test
    fun parseWsLogsMessageReadsDataEntries() {
        val text =
            """{"type":"logs","data":{"entries":[{"t":"t1","m":"hello\n"},{"t":"t2","m":"world"}],"size":null}}"""
        val entries = parseWsLogsMessage(text)!!
        assertEquals(2, entries.size)
        assertEquals("hello\nworld", rawLogText(entries))
    }

    @Test
    fun parseWsLogsIgnoresOtherTypesAndBadJson() {
        assertNull(parseWsLogsMessage("""{"type":"status","data":{}}"""))
        assertNull(parseWsLogsMessage("not-json"))
        assertNull(parseWsLogsMessage("""{"type":"progress","data":{"value":1}}"""))
    }

    @Test
    fun parseWsQueueRemainingFromStatus() {
        val text =
            """{"type":"status","data":{"status":{"exec_info":{"queue_remaining":2}}}}"""
        assertEquals(2, parseWsQueueRemaining(text))
        assertEquals(0, parseWsQueueRemaining("""{"type":"status","data":{"status":{"exec_info":{"queue_remaining":0}}}}"""))
        assertNull(parseWsQueueRemaining("""{"type":"logs","data":{"entries":[]}}"""))
    }

    @Test
    fun queueRemainingFromQueueJsonCountsRunningAndPending() {
        val q = JSONObject()
            .put("queue_running", JSONArray().put(JSONArray().put(1)))
            .put("queue_pending", JSONArray().put(JSONArray().put(2)).put(JSONArray().put(3)))
        assertEquals(3, queueRemainingFromQueueJson(q))
        assertEquals(0, queueRemainingFromQueueJson(JSONObject()))
    }

    @Test
    fun bufferDropsOldestWhenOverEntryCap() {
        val buf = ComfyLogBuffer(maxEntries = 3, maxChars = 10_000)
        buf.append(listOf(ComfyLogEntry("1", "a"), ComfyLogEntry("2", "b")))
        buf.append(listOf(ComfyLogEntry("3", "c"), ComfyLogEntry("4", "d")))
        assertEquals(3, buf.size())
        assertEquals("bcd", buf.text())
    }

    @Test
    fun bufferDropsOldestWhenOverCharCap() {
        val buf = ComfyLogBuffer(maxEntries = 100, maxChars = 5)
        buf.append(listOf(ComfyLogEntry("1", "abc"), ComfyLogEntry("2", "def")))
        assertTrue(buf.charCount() <= 5)
        assertEquals("def", buf.text())
    }

    @Test
    fun bufferReplaceAndClear() {
        val buf = ComfyLogBuffer()
        buf.append(listOf(ComfyLogEntry("1", "old")))
        buf.replace(listOf(ComfyLogEntry("2", "new")))
        assertEquals("new", buf.text())
        buf.clear()
        assertEquals("", buf.text())
        assertEquals(0, buf.size())
    }

    @Test
    fun ownJobGeneratingPhases() {
        assertTrue(ownJobGenerating(listOf("queued")))
        assertTrue(ownJobGenerating(listOf("running", "success")))
        assertTrue(ownJobGenerating(listOf("submitting")))
        assertFalse(ownJobGenerating(listOf("downloading", "success", "failed")))
        assertFalse(ownJobGenerating(emptyList()))
    }

    @Test
    fun formatLogsForMobileStripsAnsiAndCollapsesProgressBars() {
        val raw = buildString {
            append("Model Initializing ... ] 0%|   | 0/8 [00:06<?, ?it/s] ")
            append("25%|███   | 2/8 [00:05<00:16, 2.68s/it] ")
            append("100%|██████████| 8/8 [00:18<00:00, 2.30s/it]\n")
            append("\u001B[32m[INFO]\u001B[0m Requested to load WanVAE\n")
            append("[32m[INFO][0m [32mPrompt executed in 27.02 seconds[0m\n")
        }
        val lines = formatLogsForMobile(raw)
        assertEquals(3, lines.size)
        assertEquals(FormattedLogLine("100%  8/8  [00:18<00:00, 2.30s/it]", LogLineKind.PROGRESS), lines[0])
        assertEquals(FormattedLogLine("Requested to load WanVAE", LogLineKind.INFO), lines[1])
        assertEquals(FormattedLogLine("Prompt executed in 27.02 seconds", LogLineKind.SUCCESS), lines[2])
    }

    @Test
    fun formatLogsForMobileSimulatesCarriageReturnAndConsecutiveProgress() {
        val raw = "\r 12%|██  | 1/8 [00:06<00:42, 6.07s/it]\n\r 50%|████| 4/8 [00:09<00:08, 2.16s/it]\nRuntimeError: CUDA out of memory\n"
        val lines = formatLogsForMobile(raw)
        assertEquals(2, lines.size)
        assertEquals(FormattedLogLine("50%  4/8  [00:09<00:08, 2.16s/it]", LogLineKind.PROGRESS), lines[0])
        assertEquals(FormattedLogLine("RuntimeError: CUDA out of memory", LogLineKind.ERROR), lines[1])
    }
}