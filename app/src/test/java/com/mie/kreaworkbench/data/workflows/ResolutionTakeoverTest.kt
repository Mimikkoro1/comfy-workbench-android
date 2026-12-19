package com.mie.kreaworkbench.data.workflows

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r65：图片工作流自带接了线的 ResolutionSelector → 「尺寸与张数」内置选择器接管。
 * 显示接管只认接到 width/height 的选择器；视频、孤立节点不接管；「模型和采样」页只藏三个字段。
 */
class ResolutionTakeoverTest {

    private val mixed = JSONObject(
        """
        {
          "20": {"class_type":"ResolutionSelector","inputs":{"aspect_ratio":"9:16 (Portrait Widescreen)","megapixels":2.0,"multiple":32}},
          "3": {"class_type":"ResolutionSelector","inputs":{"aspect_ratio":"2:3 (Portrait Photo)","megapixels":1.5,"multiple":8}},
          "10": {"class_type":"ResolutionSelector","inputs":{"aspect_ratio":"4:3 (Standard)","megapixels":1.0,"multiple":8}},
          "40": {"class_type":"EmptyLatentImage","inputs":{"width":["20",0],"height":["20",1],"batch_size":1}},
          "41": {"class_type":"EmptyLatentImage","inputs":{"width":1024,"height":["3",1]}},
          "42": {"class_type":"KSampler","inputs":{"seed":["10",0],"sampler_name":"euler"}}
        }
        """.trimIndent(),
    )

    @Test
    fun wiredSelectorsAreSortedAndIsolatedOrOtherFieldLinksIgnored() {
        assertEquals(listOf("3", "20"), wiredResolutionSelectorNodes(mixed))
        assertEquals("节点号升序第一个作为读取来源", "3", resolutionTakeoverSelectorNode("image", mixed))
        assertTrue(workflowHasResolutionSelector(mixed))

        val isolated = JSONObject(
            """
            {"1":{"class_type":"ResolutionSelector","inputs":{}},
             "2":{"class_type":"EmptyLatentImage","inputs":{"width":512,"height":512}}}
            """.trimIndent(),
        )
        assertTrue(wiredResolutionSelectorNodes(isolated).isEmpty())
        assertNull(resolutionTakeoverSelectorNode("image", isolated))
        assertFalse(workflowHasResolutionSelector(isolated))

        // 只接到 seed 的 ResolutionSelector 不算接管
        val seedOnly = JSONObject(
            """
            {"1":{"class_type":"ResolutionSelector","inputs":{}},
             "2":{"class_type":"KSampler","inputs":{"seed":["1",0]}}}
            """.trimIndent(),
        )
        assertTrue(wiredResolutionSelectorNodes(seedOnly).isEmpty())
        assertNull(resolutionTakeoverSelectorNode("image", seedOnly))
    }

    @Test
    fun videoNeverTakesOver() {
        assertNull(resolutionTakeoverSelectorNode("video", mixed))
        assertTrue(resolutionTakeoverHiddenSpecKeys("video", mixed).isEmpty())
        // 视频：即便带了自己的选择器，也不启用内置选择器
        assertFalse(appResolutionSelectorApplies("video", false, null, true))
        // 图片 + 自带选择器：启用内置选择器（接管）
        assertTrue(appResolutionSelectorApplies("image", false, null, true))
    }

    @Test
    fun hiddenKeysCoverAllWiredSelectorsOnly() {
        val keys = resolutionTakeoverHiddenSpecKeys("image", mixed)
        assertEquals(
            setOf(
                "3|aspect_ratio", "3|megapixels", "3|multiple",
                "20|aspect_ratio", "20|megapixels", "20|multiple",
            ),
            keys,
        )
        assertFalse("孤立选择器的参数不藏", keys.any { it.startsWith("10|") })
        assertFalse("采样器等其它参数不藏", "42|sampler_name" in keys)
        assertTrue(resolutionTakeoverHiddenSpecKeys("image", null).isEmpty())
        assertTrue(resolutionTakeoverHiddenSpecKeys("image", JSONObject()).isEmpty())
    }

    @Test
    fun restoreReadsSelectorNodeInputsWhenNoStoredState() {
        val inputs = JSONObject(
            """{"aspect_ratio":"9:16 (Portrait Widescreen)","megapixels":2.0,"multiple":32}""",
        )
        val r = restoreTakeoverResolution(JSONObject(), emptyList(), "850", inputs)
        assertEquals(ResolutionState("9:16 (Portrait Widescreen)", 2.0, 32, custom = false), r.state)
        assertEquals("1088x1920", r.size)

        // 节点输入是字符串数字也照读
        val strInputs = JSONObject("""{"aspect_ratio":"2:3 (Portrait Photo)","megapixels":"1.5","multiple":"8"}""")
        val r2 = restoreTakeoverResolution(JSONObject(), emptyList(), "850", strInputs)
        assertEquals(ResolutionState("2:3 (Portrait Photo)", 1.5, 8, custom = false), r2.state)
        assertEquals("1024x1536", r2.size)
    }

    @Test
    fun savedParamValuesOverrideNodeInputs() {
        val saved = JSONObject().put(
            "values",
            JSONObject()
                .put("850|aspect_ratio", "16:9 (Widescreen)")
                .put("850|megapixels", 1.27)
                .put("850|multiple", 8),
        )
        val inputs = JSONObject(
            """{"aspect_ratio":"9:16 (Portrait Widescreen)","megapixels":2.0,"multiple":32}""",
        )
        val r = restoreTakeoverResolution(saved, emptyList(), "850", inputs)
        assertEquals(ResolutionState("16:9 (Widescreen)", 1.27, 8, custom = false), r.state)
        assertEquals("1536x864", r.size)

        // 只改过其中一项：其余两项仍从节点读
        val partial = JSONObject().put("values", JSONObject().put("850|megapixels", 1.0))
        val r2 = restoreTakeoverResolution(partial, emptyList(), "850", inputs)
        assertEquals(ResolutionState("9:16 (Portrait Widescreen)", 1.0, 32, custom = false), r2.state)
        assertEquals("768x1376", r2.size)

        // 别的节点的 saved values 不串过来
        val other = JSONObject().put("values", JSONObject().put("3|aspect_ratio", "16:9 (Widescreen)"))
        val r3 = restoreTakeoverResolution(other, emptyList(), "850", inputs)
        assertEquals("9:16 (Portrait Widescreen)", r3.state.aspect)
    }

    @Test
    fun invalidOrMissingInputsFallBackToOfficialDefaults() {
        val dflt = restoreTakeoverResolution(JSONObject(), emptyList(), "850", null)
        assertEquals(ResolutionState(), dflt.state)
        assertEquals("1024x1024", dflt.size)

        // 比例必须是官方 8 项之一
        val badAspect = JSONObject("""{"aspect_ratio":"5:4","megapixels":1.0,"multiple":8}""")
        assertEquals("1:1 (Square)", restoreTakeoverResolution(JSONObject(), emptyList(), "850", badAspect).state.aspect)

        // mp / multiple 按现有夹紧规则
        val clamped = JSONObject("""{"aspect_ratio":"9:16 (Portrait Widescreen)","megapixels":99,"multiple":7}""")
        val rc = restoreTakeoverResolution(JSONObject(), emptyList(), "850", clamped)
        assertEquals(16.0, rc.state.megapixels, 1e-9)
        assertEquals(8, rc.state.multiple)
        assertEquals(3072 to 5464, officialResolutionSize(rc.state.aspect, rc.state.megapixels, rc.state.multiple))
        assertEquals("3072x5464", rc.size)

        // 三个输入本身是连线（数组）→ 读不到 → 默认
        val linked = JSONObject("""{"aspect_ratio":["1",0],"megapixels":["1",1],"multiple":["1",2]}""")
        val rl = restoreTakeoverResolution(JSONObject(), emptyList(), "850", linked)
        assertEquals(ResolutionState(), rl.state)
        assertEquals("1024x1024", rl.size)
    }

    @Test
    fun storedKwbResolutionWinsOverNodeInputs() {
        val inputs = JSONObject(
            """{"aspect_ratio":"9:16 (Portrait Widescreen)","megapixels":2.0,"multiple":32}""",
        )
        val saved = JSONObject().put(
            RESOLUTION_JSON_KEY,
            JSONObject().put("aspect", "3:2 (Photo)").put("mp", 1.5).put("multiple", 8).put("custom", false),
        )
        val r = restoreTakeoverResolution(saved, listOf("1152x1728"), "850", inputs)
        assertEquals(ResolutionState("3:2 (Photo)", 1.5, 8, custom = false), r.state)
        assertEquals("1536x1024", r.size)

        // 存档自定义：保留存档 sizes 的生效宽高
        val customSaved = JSONObject().put(
            RESOLUTION_JSON_KEY,
            JSONObject().put("aspect", "9:16 (Portrait Widescreen)").put("mp", 1.0).put("multiple", 8).put("custom", true),
        )
        val rc = restoreTakeoverResolution(customSaved, listOf("1216x1728"), "850", inputs)
        assertTrue(rc.state.custom)
        assertEquals("1216x1728", rc.size)

        // 自定义但没有任何可用 sizes：仍是存档状态，尺寸回默认，不崩
        val none = restoreTakeoverResolution(customSaved, emptyList(), "850", inputs)
        assertTrue(none.state.custom)
        assertEquals("1024x1024", none.size)
    }

    @Test
    fun firstWiredSelectorByNodeNumberIsTheSourceForRestore() {
        val sourceId = resolutionTakeoverSelectorNode("image", mixed)!!
        assertEquals("3", sourceId)
        val inputs = mixed.getJSONObject(sourceId).getJSONObject("inputs")
        val r = restoreTakeoverResolution(JSONObject(), emptyList(), sourceId, inputs)
        assertEquals(ResolutionState("2:3 (Portrait Photo)", 1.5, 8, custom = false), r.state)
        assertEquals("1024x1536", r.size)
    }
}
