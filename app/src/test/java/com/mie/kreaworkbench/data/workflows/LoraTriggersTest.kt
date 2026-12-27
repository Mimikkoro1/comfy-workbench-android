package com.mie.kreaworkbench.data.workflows

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoraTriggersTest {

    @Test
    fun `trigger key normalizes slashes case and whitespace`() {
        val a = loraTriggerKey("  Character\\Moss 绮真.safetensors  ")
        val b = loraTriggerKey("character/moss 绮真.safetensors")
        assertEquals(a, b)
        assertEquals("character/moss 绮真.safetensors", a)
    }

    @Test
    fun `trigger key keeps directory path distinct for same file name`() {
        val a = loraTriggerKey("a/x.safetensors")
        val b = loraTriggerKey("b/x.safetensors")
        assertNotEquals(a, b)
    }

    @Test
    fun `usable lora file rejects blank and none`() {
        assertFalse(isUsableLoraFile(""))
        assertFalse(isUsableLoraFile("   "))
        assertFalse(isUsableLoraFile("None"))
        assertFalse(isUsableLoraFile(" none "))
        assertTrue(isUsableLoraFile("style/film.safetensors"))
    }

    @Test
    fun `bindings json roundtrip and empty deletion`() {
        var map = emptyMap<String, String>()
        map = updateLoraTriggerBinding(map, "Character\\A.safetensors", "ohwx, blue hair")
        map = updateLoraTriggerBinding(map, "b.safetensors", "  cine_style\nwarm light  ")
        map = updateLoraTriggerBinding(map, "None", "should ignore")
        map = updateLoraTriggerBinding(map, "", "should ignore")

        val json = encodeLoraTriggersJson(map)
        val parsed = parseLoraTriggersJson(json)
        assertEquals(
            mapOf(
                "character/a.safetensors" to "ohwx, blue hair",
                "b.safetensors" to "cine_style warm light",
            ),
            parsed,
        )

        val removed = updateLoraTriggerBinding(parsed, "character/A.safetensors", "   ")
        assertFalse(removed.containsKey("character/a.safetensors"))
        assertTrue(removed.containsKey("b.safetensors"))
        assertEquals(
            mapOf("b.safetensors" to "cine_style warm light"),
            parseLoraTriggersJson(encodeLoraTriggersJson(removed)),
        )
    }

    @Test
    fun `invalid json parses as empty map`() {
        assertEquals(emptyMap<String, String>(), parseLoraTriggersJson(""))
        assertEquals(emptyMap<String, String>(), parseLoraTriggersJson("not json"))
        assertEquals(emptyMap<String, String>(), parseLoraTriggersJson("[1,2,3]"))
        assertEquals(emptyMap<String, String>(), parseLoraTriggersJson("""{"version":1}"""))
        assertEquals(
            mapOf("a.safetensors" to "ohwx"),
            parseLoraTriggersJson("""{"version":1,"bindings":{"A.safetensors":" ohwx ","bad":123,"empty":"  "}}"""),
        )
    }

    @Test
    fun `sanitize replaces newlines and caps at 500 chars`() {
        assertEquals("a, b c", sanitizeLoraTriggerInput("a,\r\nb\nc"))
        assertEquals(LORA_TRIGGER_MAX_CHARS, sanitizeLoraTriggerInput("x".repeat(600)).length)
    }

    // ---- r69: prependLoraTriggers ----

    @Test
    fun `prepend covers all plan examples`() {
        assertEquals("ohwx, 1girl", prependLoraTriggers(listOf("ohwx"), "1girl"))
        assertEquals("ohwx, 1girl", prependLoraTriggers(listOf("ohwx,"), "1girl"))
        assertEquals("ohwx, blue hair, 1girl", prependLoraTriggers(listOf("ohwx", "blue hair"), "1girl"))
        assertEquals("ohwx girl", prependLoraTriggers(listOf("ohwx"), "ohwx girl"))
        assertEquals("ohwx, a cat", prependLoraTriggers(listOf("ohwx"), "a cat"))
    }

    @Test
    fun `prepend handles punctuation separators and empty base`() {
        assertEquals("ohwx， 1girl", prependLoraTriggers(listOf("ohwx，"), "1girl"))
        assertEquals("ohwx; 1girl", prependLoraTriggers(listOf("ohwx;"), "1girl"))
        assertEquals("ohwx； 1girl", prependLoraTriggers(listOf("ohwx；"), "1girl"))
        assertEquals("ohwx", prependLoraTriggers(listOf("ohwx"), ""))
        assertEquals("ohwx, blue hair", prependLoraTriggers(listOf("ohwx", "blue hair"), ""))
        assertEquals("ohwx,", prependLoraTriggers(listOf("ohwx,"), ""))
    }

    @Test
    fun `prepend is case sensitive and skips duplicates`() {
        assertEquals("ohwx, OHWX girl", prependLoraTriggers(listOf("ohwx"), "OHWX girl"))
        assertEquals("ohwx girl, 1girl", prependLoraTriggers(listOf("ohwx girl", "ohwx"), "1girl"))
    }

    @Test
    fun `prepend returns base verbatim when no trigger applies`() {
        val raw = "  1girl, keep exact  "
        assertEquals(raw, prependLoraTriggers(emptyList(), raw))
        assertEquals(raw, prependLoraTriggers(listOf("   "), raw))
        assertEquals(raw, prependLoraTriggers(listOf("1girl"), raw))
    }

    @Test
    fun `prepend truncates from end at maxChars keeping triggers at front`() {
        val longBase = "a".repeat(LORA_PROMPT_CAP)
        val result = prependLoraTriggers(listOf("ohwx"), longBase)
        assertEquals(LORA_PROMPT_CAP, result.length)
        assertTrue(result.startsWith("ohwx, "))
    }

    // ---- r69: activeLoraTriggers ----

    private fun entry(
        key: String,
        nodeId: String,
        slot: String? = null,
        fileName: String = "",
        defaultOn: Boolean = true,
    ) = LoraEntry(
        key = key,
        nodeId = nodeId,
        slot = slot,
        classType = if (slot != null) "Power Lora Loader (rgthree)" else "LoraLoader",
        nodeTitle = "LoRA",
        fileField = if (slot != null) null else "lora_name",
        fileName = fileName,
        strengthFields = listOf("strength"),
        strengthDefaults = mapOf("strength" to 1.0),
        defaultOn = defaultOn,
    )

    private fun workflowWithNodes(vararg ids: String, inactiveIds: Set<String> = emptySet()): JSONObject {
        val wf = JSONObject()
        wf.put("1", JSONObject().put("class_type", "CheckpointLoaderSimple").put("inputs", JSONObject()))
        for (id in ids) {
            val inputs = JSONObject()
            if (id !in inactiveIds) {
                inputs.put("model", org.json.JSONArray().put("1").put(0))
            }
            wf.put(id, JSONObject().put("class_type", "LoraLoader").put("inputs", inputs))
        }
        return wf
    }

    @Test
    fun `applyLoraTriggers prepends before default prompt when box is empty`() {
        assertEquals(
            "ohwx, a cat",
            applyLoraTriggers(listOf("ohwx"), shownPrompt = "   ", defaultPrompt = "a cat", isOverride = false),
        )
        assertEquals(
            null,
            applyLoraTriggers(listOf("a cat"), shownPrompt = "", defaultPrompt = "a cat", isOverride = false),
        )
        assertEquals(
            null,
            applyLoraTriggers(emptyList(), shownPrompt = "1girl", defaultPrompt = "a cat", isOverride = false),
        )
        assertEquals(
            "ohwx, override text",
            applyLoraTriggers(listOf("ohwx"), shownPrompt = "override text", defaultPrompt = "a cat", isOverride = true),
        )
    }

    @Test
    fun `activeLoraTriggers follows page order skips off empty unbound inactive and dedupes`() {
        val wf = workflowWithNodes("2", "10", "50", inactiveIds = setOf("50"))
        // 再放一个指向不存在节点的无效加载器，确认也跳过
        wf.put(
            "60",
            JSONObject()
                .put("class_type", "LoraLoader")
                .put("inputs", JSONObject().put("model", org.json.JSONArray().put("999").put(0))),
        )
        val entries = listOf(
            entry("10:lora_10", "10", slot = "lora_10"),
            entry("10:lora_2", "10", slot = "lora_2"),
            entry("50", "50", fileName = "inactive.safetensors"),
            entry("60", "60", fileName = "dangling.safetensors"),
            entry("2", "2", fileName = "first.safetensors"),
            entry("10:lora_3", "10", slot = "lora_3"), // added slot, off
            entry("10:lora_4", "10", slot = "lora_4"), // empty file
            entry("10:lora_5", "10", slot = "lora_5"), // duplicate of first.safetensors
            entry("10:lora_6", "10", slot = "lora_6"), // unbound file
            entry("10:lora_7", "10", slot = "lora_7"), // None
        )
        val files = mapOf(
            "2" to "First.safetensors",
            "10:lora_2" to "second.safetensors",
            "10:lora_3" to "off.safetensors",
            "10:lora_4" to "",
            "10:lora_5" to "first.safetensors",
            "10:lora_6" to "unbound.safetensors",
            "10:lora_7" to "None",
            "10:lora_10" to "tenth.safetensors",
            "50" to "inactive.safetensors",
            "60" to "dangling.safetensors",
        )
        val on = mapOf("10:lora_3" to false)
        val bindings = mapOf(
            "first.safetensors" to "t_first",
            "second.safetensors" to "t_second",
            "tenth.safetensors" to "t_tenth",
            "off.safetensors" to "t_off",
            "inactive.safetensors" to "t_inactive",
            "dangling.safetensors" to "t_dangling",
        )
        val got = activeLoraTriggers(wf, entries, on, bindings) { files[it.key].orEmpty() }
        assertEquals(listOf("t_first", "t_second", "t_tenth"), got)
    }
}
