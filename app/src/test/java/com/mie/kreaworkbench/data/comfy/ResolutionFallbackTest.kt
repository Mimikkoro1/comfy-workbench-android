package com.mie.kreaworkbench.data.comfy

import com.mie.kreaworkbench.data.workflows.FixtureLoader
import com.mie.kreaworkbench.data.workflows.fallbackSizeTarget
import com.mie.kreaworkbench.data.workflows.workflowHasResolutionSelector
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r62：分辨率——工作流带接线的 ResolutionSelector 就用它；否则没有 image_sizes 定义时
 * 用内置尺寸兜底顶上（选落点节点 + body 顶层 kwb_fallback_size 解析 + 提交写宽高）。
 */
class ResolutionFallbackTest {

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

    @Test
    fun builtinTemplatesResolutionDecision() {
        // 普通 latent 字面量宽高 → 没有选择器，兜底落点是第一个尺寸节点
        val krea = builtin("Krea2_T2I.json")
        assertFalse(workflowHasResolutionSelector(krea))
        assertEquals("9", fallbackSizeTarget(krea))
        assertEquals("9", fallbackSizeTargetOf(JSONArray(), krea))
        assertEquals("6", fallbackSizeTarget(builtin("Moss_T2I.json")))
        assertEquals("13", fallbackSizeTarget(builtin("Zimage_T2I.json")))
        assertEquals("6", fallbackSizeTarget(builtin("Qwen21_T2I.json")))
        // Qwen21_Edit 带 ResolutionSelector（13 → 479 的 width/height）→ 不兜底、不藏内置尺寸
        val qwenEdit = builtin("Qwen21_Edit.json")
        assertTrue(workflowHasResolutionSelector(qwenEdit))
        assertNull(fallbackSizeTarget(qwenEdit))
        assertNull(fallbackSizeTargetOf(JSONArray(), qwenEdit))
    }

    @Test
    fun definitionWithImageSizesIgnoresFallback() {
        val krea = builtin("Krea2_T2I.json")
        val defSpecs = JSONArray().put(
            JSONObject().put("type", "image_sizes").put("node_id", "9").put("field", "sizes"),
        )
        assertNull(fallbackSizeTargetOf(defSpecs, krea))
    }

    @Test
    fun selectorOnlyCountsWhenWiredToWidthOrHeight() {
        val isolated = JSONObject(
            """
            {"1":{"class_type":"ResolutionSelector","inputs":{"aspect_ratio":"1:1 (Square)"}},
             "2":{"class_type":"EmptyLatentImage","inputs":{"width":1024,"height":1024}}}
            """.trimIndent(),
        )
        assertFalse("孤立选择器不算", workflowHasResolutionSelector(isolated))
        assertEquals("2", fallbackSizeTarget(isolated))

        val seedOnly = JSONObject(
            """
            {"1":{"class_type":"ResolutionSelector","inputs":{}},
             "2":{"class_type":"KSampler","inputs":{"seed":["1",0]}}}
            """.trimIndent(),
        )
        assertFalse("没接到 width/height 不算", workflowHasResolutionSelector(seedOnly))

        val heightOnly = JSONObject(
            """
            {"1":{"class_type":"ResolutionSelector","inputs":{}},
             "2":{"class_type":"SomeNode","inputs":{"height":["1",1]}}}
            """.trimIndent(),
        )
        assertTrue("接到 height 也算（任意输出序号）", workflowHasResolutionSelector(heightOnly))

        val fixture = FixtureLoader.loadWf("resolution_selector.workflow.json")
        assertTrue(workflowHasResolutionSelector(fixture))
        assertNull("宽高是连线 → 无兜底落点", fallbackSizeTarget(fixture))
    }

    @Test
    fun fallbackTargetRules() {
        // ImageResizeKJv2 字面量宽高也是落点
        val resize = JSONObject("""{"5":{"class_type":"ImageResizeKJv2","inputs":{"width":1024,"height":768}}}""")
        assertEquals("5", fallbackSizeTarget(resize))
        // 多个时取节点顺序第一个（数字升序）
        val multiple = JSONObject(
            """
            {"9":{"class_type":"EmptyLatentImage","inputs":{"width":512,"height":512}},
             "3":{"class_type":"EmptySD3LatentImage","inputs":{"width":1024,"height":1024}}}
            """.trimIndent(),
        )
        assertEquals("3", fallbackSizeTarget(multiple))
        // width 字面量、height 是连线 → 不是落点
        val halfLink = JSONObject(
            """{"1":{"class_type":"EmptyLatentImage","inputs":{"width":512,"height":["7",0]}}}""",
        )
        assertNull(fallbackSizeTarget(halfLink))
        // 非尺寸类节点不认
        val other = JSONObject("""{"1":{"class_type":"SomeOtherNode","inputs":{"width":64,"height":64}}}""")
        assertNull(fallbackSizeTarget(other))
        // 没有 width/height 的图生图 → null
        val i2i = FixtureLoader.loadWf("kr2turbo_i2i.workflow.json")
        assertNull(fallbackSizeTarget(i2i))
    }

    @Test
    fun fallbackSizeOfParsesLikeParseSizes() {
        assertEquals(992 to 1488, fallbackSizeOf(JSONObject().put("kwb_fallback_size", "1000x1500")))
        assertEquals(64 to 64, fallbackSizeOf(JSONObject().put("kwb_fallback_size", "50x50")))
        assertNull("没有私有键", fallbackSizeOf(JSONObject()))
        assertNull("非法值", fallbackSizeOf(JSONObject().put("kwb_fallback_size", "abc")))
    }

    @Test
    fun applyFallbackSizeWritesWidthHeightAndBatchSize() {
        val wf = JSONObject(
            """
            {"9":{"class_type":"EmptyLatentImage","inputs":{"width":1024,"height":1024,"batch_size":4,"seed":7}}}
            """.trimIndent(),
        )
        applyFallbackSize(wf, "9", 1088 to 1920)
        val inputs = wf.getJSONObject("9").getJSONObject("inputs")
        assertEquals(1088, inputs.getInt("width"))
        assertEquals(1920, inputs.getInt("height"))
        assertEquals("与 image_sizes 分支一致：有 batch_size 就置 1", 1, inputs.getInt("batch_size"))
        assertEquals("其它字段不动", 7, inputs.getInt("seed"))
    }
}
