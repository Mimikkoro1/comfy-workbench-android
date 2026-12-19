package com.mie.kreaworkbench.data.comfy

import com.mie.kreaworkbench.data.workflows.RESOLUTION_TAKEOVER_KEY
import com.mie.kreaworkbench.data.workflows.ResolutionState
import com.mie.kreaworkbench.data.workflows.officialResolutionSize
import com.mie.kreaworkbench.data.workflows.resolutionStateToJson
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r65：自带接了线的 ResolutionSelector 工作流提交（纯函数）。
 *  - 非自定义：接管状态写进每个接线选择器的三个输入，宽高连线仍在；输入本身是连线的不覆盖。
 *  - 自定义：只改本次提交副本——把接到选择器的 width/height 连线换成数字；不改原工作流对象 / 选择器参数。
 *  - 旧参数页的值不能盖掉接管值；旧任务体（无 kwb_resolution_takeover）仍不写尺寸。
 */
class ResolutionTakeoverSubmitTest {

    private fun builtin(name: String): JSONObject {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(5) {
            val a = File(dir, "src/main/assets/builtin_templates/$name")
            if (a.isFile) return JSONObject(a.readText())
            val b = File(dir, "app/src/main/assets/builtin_templates/$name")
            if (b.isFile) return JSONObject(b.readText())
            dir = dir.parentFile ?: return@repeat
        }
        error("builtin template not found: $name")
    }

    private fun takeoverBody(state: ResolutionState, size: String? = null): JSONObject {
        val takeover = resolutionStateToJson(state)
        if (size != null) takeover.put("size", size)
        return JSONObject().put(RESOLUTION_TAKEOVER_KEY, takeover)
    }

    private val multiSelectorWf = JSONObject(
        """
        {
          "13": {"class_type":"ResolutionSelector","inputs":{"aspect_ratio":"9:16 (Portrait Widescreen)","megapixels":2.0,"multiple":32}},
          "900": {"class_type":"ResolutionSelector","inputs":{"aspect_ratio":"1:1 (Square)","megapixels":1.0,"multiple":8}},
          "479": {"class_type":"EmptyLatentImage","inputs":{"width":["13",0],"height":["13",1],"batch_size":4}},
          "901": {"class_type":"SomeConsumer","inputs":{"width":["900",0],"height":["900",1]}},
          "902": {"class_type":"Other","inputs":{"width":640,"height":["99",1]}},
          "903": {"class_type":"Other","inputs":{"width":["13",0],"height":["99",1]}}
        }
        """.trimIndent(),
    )

    @Test
    fun nonCustomWritesThreeInputsToEveryWiredSelectorAndKeepsLinks() {
        val state = ResolutionState("2:3 (Portrait Photo)", 1.9, 8, custom = false)
        val plan = planCustomSizes(JSONArray(), multiSelectorWf, takeoverBody(state))
        assertEquals("不写 image_sizes / 落点宽高", listOf(-1 to -1), plan.sizes)
        assertNull(plan.fallbackTarget)
        assertNull(plan.fallbackSize)
        val takeover = plan.takeover!!
        assertEquals(listOf("13", "900"), takeover.selectors)
        val expectedSize = officialResolutionSize(state.aspect, state.megapixels, state.multiple)!!
        assertEquals(expectedSize, takeover.resultSize)
        assertNull(takeover.customSize)

        val copy = JSONObject(multiSelectorWf.toString())
        applyResolutionTakeover(copy, takeover)
        for (sid in listOf("13", "900")) {
            val inputs = copy.getJSONObject(sid).getJSONObject("inputs")
            assertEquals("2:3 (Portrait Photo)", inputs.getString("aspect_ratio"))
            assertEquals(1.9, inputs.getDouble("megapixels"), 1e-9)
            assertEquals(8, inputs.getInt("multiple"))
        }
        // 接到选择器的宽高连线仍在，batch_size 也不动
        val c479 = copy.getJSONObject("479").getJSONObject("inputs")
        assertEquals(JSONArray().put("13").put(0).toString(), c479.getJSONArray("width").toString())
        assertEquals(JSONArray().put("13").put(1).toString(), c479.getJSONArray("height").toString())
        assertEquals(4, c479.getInt("batch_size"))
        // 第二个选择器的消费者连线也没变
        val c901 = copy.getJSONObject("901").getJSONObject("inputs")
        assertTrue(c901.get("width") is JSONArray)
        assertTrue(c901.get("height") is JSONArray)
        // 原本就是数字的宽高不动
        val c902 = copy.getJSONObject("902").getJSONObject("inputs")
        assertEquals(640, c902.getInt("width"))
        assertTrue(c902.get("height") is JSONArray)
    }

    @Test
    fun nonCustomDoesNotOverwriteSelectorInputsThatAreLinks() {
        val wf = JSONObject(
            """
            {"13":{"class_type":"ResolutionSelector","inputs":{"aspect_ratio":["50",0],"megapixels":2.0,"multiple":["51",1]}},
             "479":{"class_type":"EmptyLatentImage","inputs":{"width":["13",0],"height":["13",1]}}}
            """.trimIndent(),
        )
        val plan = planResolutionTakeover(
            wf,
            takeoverBody(ResolutionState("2:3 (Portrait Photo)", 1.9, 8, custom = false)),
        )!!
        val copy = JSONObject(wf.toString())
        applyResolutionTakeover(copy, plan)
        val inputs = copy.getJSONObject("13").getJSONObject("inputs")
        assertTrue("aspect_ratio 本身是连线 → 保持原连线", inputs.get("aspect_ratio") is JSONArray)
        assertEquals("50", inputs.getJSONArray("aspect_ratio").getString(0))
        assertTrue("multiple 本身是连线 → 保持原连线", inputs.get("multiple") is JSONArray)
        assertEquals(1.9, inputs.getDouble("megapixels"), 1e-9)
        assertTrue(copy.getJSONObject("479").getJSONObject("inputs").get("width") is JSONArray)
    }

    @Test
    fun customReplacesOnlyWidthHeightLinksToSelectorsInSubmissionCopy() {
        val state = ResolutionState("2:3 (Portrait Photo)", 2.0, 8, custom = true)
        val plan = planCustomSizes(JSONArray(), multiSelectorWf, takeoverBody(state, size = "1000x1500"))
        assertEquals("不写 image_sizes / 落点宽高", listOf(-1 to -1), plan.sizes)
        val takeover = plan.takeover!!
        assertNotNull(takeover.customSize)
        assertNull("自定义不写选择器三个输入", takeover.state)
        assertEquals("沿用现有自定义规则 parseSizes → align16", 992 to 1488, takeover.customSize)
        assertEquals(992 to 1488, takeover.resultSize)

        val copy = JSONObject(multiSelectorWf.toString())
        applyResolutionTakeover(copy, takeover)
        // 接到选择器的 width / height 都换成数字；其它字段不动
        val c479 = copy.getJSONObject("479").getJSONObject("inputs")
        assertEquals(992, c479.getInt("width"))
        assertEquals(1488, c479.getInt("height"))
        assertEquals(4, c479.getInt("batch_size"))
        val c901 = copy.getJSONObject("901").getJSONObject("inputs")
        assertEquals(992, c901.getInt("width"))
        assertEquals(1488, c901.getInt("height"))
        // 只接到选择器的 width 换；height 接着别的节点不动
        val c903 = copy.getJSONObject("903").getJSONObject("inputs")
        assertEquals(992, c903.getInt("width"))
        assertTrue(c903.get("height") is JSONArray)
        assertEquals("99", c903.getJSONArray("height").getString(0))
        // 数字宽高 / 接非选择器的连线都不动
        val c902 = copy.getJSONObject("902").getJSONObject("inputs")
        assertEquals(640, c902.getInt("width"))
        assertEquals("99", c902.getJSONArray("height").getString(0))
        // 自定义不改选择器节点三个参数（允许）
        val sel13 = copy.getJSONObject("13").getJSONObject("inputs")
        assertEquals("9:16 (Portrait Widescreen)", sel13.getString("aspect_ratio"))
        assertEquals(2.0, sel13.getDouble("megapixels"), 1e-9)
        assertEquals(32, sel13.getInt("multiple"))
        // 原工作流对象 / 存盘工作流不变
        assertTrue(multiSelectorWf.getJSONObject("479").getJSONObject("inputs").get("width") is JSONArray)
        assertTrue(multiSelectorWf.getJSONObject("901").getJSONObject("inputs").get("height") is JSONArray)
        assertEquals(
            "9:16 (Portrait Widescreen)",
            multiSelectorWf.getJSONObject("13").getJSONObject("inputs").getString("aspect_ratio"),
        )
    }

    @Test
    fun oldParamPageValuesCannotOverrideTakeoverValues() {
        val copy = JSONObject(multiSelectorWf.toString())
        // 模拟普通 spec 循环先把参数页的旧值写进选择器节点
        val inputs = copy.getJSONObject("13").getJSONObject("inputs")
        inputs.put("aspect_ratio", "16:9 (Widescreen)")
        inputs.put("megapixels", 0.5)
        inputs.put("multiple", 64)
        // 接管写入在普通参数写入之后（buildCustomWorkflows 的调用顺序）→ 旧值不能盖掉接管值
        val state = ResolutionState("2:3 (Portrait Photo)", 1.9, 8, custom = false)
        val plan = planResolutionTakeover(copy, takeoverBody(state))!!
        applyResolutionTakeover(copy, plan)
        assertEquals("2:3 (Portrait Photo)", inputs.getString("aspect_ratio"))
        assertEquals(1.9, inputs.getDouble("megapixels"), 1e-9)
        assertEquals(8, inputs.getInt("multiple"))
    }

    @Test
    fun oldBodyWithoutTakeoverKeyStillWritesNoSize() {
        val qwenEdit = builtin("Qwen21_Edit.json")
        val legacy = JSONObject()
            .put("kwb_fallback_size", "768x1368")
            .put("kwb_resolution_exact", true)
            .put("values", JSONObject().put("479|sizes", JSONArray().put("768x1368")))
        val specs = JSONArray().put(JSONObject().put("type", "image_sizes").put("node_id", "479").put("field", "sizes"))
        val plan = planCustomSizes(specs, qwenEdit, legacy)
        assertNull(plan.takeover)
        assertNull("不认兜底", plan.fallbackTarget)
        assertNull("不写兜底", plan.fallbackSize)
        assertEquals("不写 image_sizes", listOf(-1 to -1), plan.sizes)
        assertNull(planResolutionTakeover(qwenEdit, legacy))
    }

    @Test
    fun customSizeMissingFallsBackToSelectorState() {
        val state = ResolutionState("9:16 (Portrait Widescreen)", 2.0, 32, custom = true)
        val plan = planResolutionTakeover(multiSelectorWf, takeoverBody(state))!!
        assertNull("自定义 size 缺失 → 不走连线替换", plan.customSize)
        val st = plan.state!!
        assertFalse(st.custom)
        assertEquals("9:16 (Portrait Widescreen)", st.aspect)
        assertEquals(2.0, st.megapixels, 1e-9)
        assertEquals(32, st.multiple)
        assertEquals(1088 to 1920, plan.resultSize)
    }

    @Test
    fun workflowWithoutSelectorIgnoresTakeoverKey() {
        val krea = builtin("Krea2_T2I.json")
        val body = takeoverBody(
            ResolutionState("9:16 (Portrait Widescreen)", 1.0, 8, custom = true),
            size = "1216x1728",
        )
        val plan = planCustomSizes(JSONArray(), krea, body)
        assertNull("没有自带选择器的工作流不接管", plan.takeover)
        assertNull(planResolutionTakeover(krea, body))
        assertEquals("仍按 r62 兜底规则：没有 kwb_fallback_size 不写尺寸", listOf(-1 to -1), plan.sizes)
    }

    @Test
    fun qwenEditFixtureNonCustomUpdatesSelectorOnly() {
        val qwenEdit = builtin("Qwen21_Edit.json")
        val state = ResolutionState("16:9 (Widescreen)", 1.27, 8, custom = false)
        val plan = planCustomSizes(JSONArray(), qwenEdit, takeoverBody(state))
        val takeover = plan.takeover!!
        assertEquals(1536 to 864, takeover.resultSize)
        val copy = JSONObject(qwenEdit.toString())
        applyResolutionTakeover(copy, takeover)
        val sel = copy.getJSONObject("13").getJSONObject("inputs")
        assertEquals("16:9 (Widescreen)", sel.getString("aspect_ratio"))
        assertEquals(1.27, sel.getDouble("megapixels"), 1e-9)
        assertEquals(8, sel.getInt("multiple"))
        val inputs479 = copy.getJSONObject("479").getJSONObject("inputs")
        assertEquals("13", inputs479.getJSONArray("width").getString(0))
        assertEquals(0, inputs479.getJSONArray("width").getInt(1))
        assertEquals("13", inputs479.getJSONArray("height").getString(0))
        assertEquals(1, inputs479.getJSONArray("height").getInt(1))
        // 原 fixture 对象没被改
        val origSel = qwenEdit.getJSONObject("13").getJSONObject("inputs")
        assertEquals("9:16 (Portrait Widescreen)", origSel.getString("aspect_ratio"))
    }
}
