package com.mie.kreaworkbench.data.comfy

import com.mie.kreaworkbench.data.BUILTIN_SIZES
import com.mie.kreaworkbench.data.workflows.ResolutionState
import com.mie.kreaworkbench.data.workflows.Specs
import com.mie.kreaworkbench.data.workflows.appResolutionSelectorApplies
import com.mie.kreaworkbench.data.workflows.buildDefinition
import com.mie.kreaworkbench.data.workflows.inferOutputKind
import com.mie.kreaworkbench.data.workflows.inferSpecs
import com.mie.kreaworkbench.data.workflows.pickOutputNode
import com.mie.kreaworkbench.data.workflows.restoreResolution
import com.mie.kreaworkbench.data.workflows.resolutionExactFlag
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
 * r63：提交端尺寸计划（纯函数，JVM 可测）。
 *  - 选择器状态（kwb_resolution_exact=true）：官方公式结果原样写，不再 align16（768×1368 不是 1360）。
 *  - 自定义状态 / 老 body：照旧 parseSizes → align16。
 *  - r62 兜底工作流：kwb_fallback_size 同样受 exact 控制；落点 batch_size 置 1。
 *  - 自带 ResolutionSelector 的工作流：不写任何尺寸，连线保持原样。
 *  - 视频：不启用 App 选择器、不写 exact 键，行为不变。
 */
class ResolutionSubmitTest {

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

    private fun imageSizesSpecs(nodeId: String = "9"): JSONArray = JSONArray().put(
        JSONObject().put("type", "image_sizes").put("node_id", nodeId).put("field", "sizes"),
    )

    private fun bodyWithSize(size: String, exact: Boolean): JSONObject {
        val b = JSONObject().put("values", JSONObject().put("9|sizes", JSONArray().put(size)))
        if (exact) b.put("kwb_resolution_exact", true)
        return b
    }

    @Test
    fun selectorResultIsWrittenExactlyWithoutAlign16() {
        val krea = builtin("Krea2_T2I.json")
        val specs = imageSizesSpecs("9")
        // 9:16 / 1 MP / multiple 8 → 768×1368；1368 不是 16 的倍数
        val plan = planCustomSizes(specs, krea, bodyWithSize("768x1368", exact = true))
        assertEquals(listOf(768 to 1368), plan.sizes)
        assertEquals("不是 align16 后的 768×1360", 1368, plan.sizes.single().second)
        assertNull(plan.fallbackTarget)
        assertNull(plan.fallbackSize)

        // 与 buildCustomWorkflows 的 image_sizes 分支同款写法：写进该 spec 的 node_id 节点，batch_size 置 1
        val wf = JSONObject(krea.toString())
        val inputs = wf.getJSONObject("9").getJSONObject("inputs")
        inputs.put("width", plan.sizes.single().first)
        inputs.put("height", plan.sizes.single().second)
        if (inputs.has("batch_size")) inputs.put("batch_size", 1)
        assertEquals(768, inputs.getInt("width"))
        assertEquals(1368, inputs.getInt("height"))
        assertEquals(1, inputs.getInt("batch_size"))
        assertEquals("EmptyLatentImage", wf.getJSONObject("9").getString("class_type"))
    }

    @Test
    fun customAndLegacyBodyStillGoThroughAlign16() {
        val krea = builtin("Krea2_T2I.json")
        val specs = imageSizesSpecs("9")
        // 没有 exact 键（自定义状态 / 老任务 body）→ 老行为 align16 向下取 16 的倍数
        assertEquals(listOf(768 to 1360), planCustomSizes(specs, krea, bodyWithSize("768x1368", exact = false)).sizes)
        assertEquals(listOf(992 to 1488), planCustomSizes(specs, krea, bodyWithSize("1000x1500", exact = false)).sizes)
        // 自定义宽高本身是 16 的倍数（UI clamp16 保证）→ 原样
        assertEquals(listOf(1216 to 1728), planCustomSizes(specs, krea, bodyWithSize("1216x1728", exact = false)).sizes)
        // 没选尺寸（values 空）→ 退回工作流节点当前值：老行为 align16，exact 原样
        val empty = JSONObject().put("values", JSONObject())
        assertEquals(listOf(1152 to 1728), planCustomSizes(specs, krea, empty).sizes)
        // 2:3 / 1.5 MP / 8 → 1024×1536，exact 下原样
        assertEquals(listOf(1024 to 1536), planCustomSizes(specs, krea, bodyWithSize("1024x1536", exact = true)).sizes)
    }

    @Test
    fun fallbackWorkflowWritesExactSizeAndBatchSize() {
        val krea = builtin("Krea2_T2I.json")
        // r62 兜底：定义里没有 image_sizes、工作流没有 ResolutionSelector → 落点节点 9
        val exactBody = JSONObject().put("kwb_fallback_size", "768x1368").put("kwb_resolution_exact", true)
        val plan = planCustomSizes(JSONArray(), krea, exactBody)
        assertEquals("9", plan.fallbackTarget)
        assertEquals(768 to 1368, plan.fallbackSize)
        assertEquals("没有 image_sizes spec → 占位不写", listOf(-1 to -1), plan.sizes)

        val wf = JSONObject(krea.toString())
        applyFallbackSize(wf, plan.fallbackTarget!!, plan.fallbackSize!!)
        val inputs = wf.getJSONObject("9").getJSONObject("inputs")
        assertEquals(768, inputs.getInt("width"))
        assertEquals(1368, inputs.getInt("height"))
        assertEquals(1, inputs.getInt("batch_size"))

        // 老 body（没有 exact 键）→ 照旧 parseSizes → align16
        assertEquals(768 to 1360, fallbackSizeOf(JSONObject().put("kwb_fallback_size", "768x1368")))
        assertEquals(768 to 1368, fallbackSizeOf(exactBody))
        val legacyPlan = planCustomSizes(JSONArray(), krea, JSONObject().put("kwb_fallback_size", "1000x1500"))
        assertEquals(992 to 1488, legacyPlan.fallbackSize)
        // 非法值不崩
        assertNull(fallbackSizeOf(JSONObject().put("kwb_fallback_size", "abc").put("kwb_resolution_exact", true)))
    }

    @Test
    fun workflowWithOwnResolutionSelectorWritesNoSize() {
        val qwenEdit = builtin("Qwen21_Edit.json")
        assertTrue(workflowHasResolutionSelector(qwenEdit))
        // 用与内置播种同一条链生成 definition：4 个默认勾选的参数里没有 image_sizes
        val checked = inferSpecs(qwenEdit).filter { it.spec.optBoolean("enabled") }.map { it.spec }
        val def = buildDefinition(
            "Qwen 2.1 图片编辑", "Qwen21_Edit.json", pickOutputNode(qwenEdit), checked, inferOutputKind(qwenEdit),
        )
        val defSpecs = def.getJSONArray("user_facing_inputs")
        val types = (0 until defSpecs.length()).map { defSpecs.optJSONObject(it)?.let { s -> Specs.type(s) }.orEmpty() }
        assertFalse("自带选择器的工作流没有 image_sizes", "image_sizes" in types)
        val body = JSONObject()
            .put("kwb_fallback_size", "768x1368")
            .put("kwb_resolution_exact", true)
            .put("values", JSONObject().put("479|sizes", JSONArray().put("768x1368")))
        // 即使硬塞一个 image_sizes spec，自带选择器的工作流也一律不写尺寸
        for (specs in listOf(defSpecs, imageSizesSpecs("479"))) {
            val plan = planCustomSizes(specs, qwenEdit, body)
            assertNull("不认兜底", plan.fallbackTarget)
            assertNull("不写兜底", plan.fallbackSize)
            assertEquals("不写 image_sizes", listOf(-1 to -1), plan.sizes)
        }
        // 连线保持原样：479 的 width/height 仍指向 13 号 ResolutionSelector 的输出
        val inputs479 = qwenEdit.getJSONObject("479").getJSONObject("inputs")
        val w = inputs479.get("width") as JSONArray
        val h = inputs479.get("height") as JSONArray
        assertEquals("13", w.getString(0))
        assertEquals(0, w.getInt(1))
        assertEquals("13", h.getString(0))
        assertEquals(1, h.getInt(1))
        // 选择器自身的三个参数不被 App 改写
        val sel = qwenEdit.getJSONObject("13").getJSONObject("inputs")
        assertEquals("9:16 (Portrait Widescreen)", sel.getString("aspect_ratio"))
        assertEquals(2.0, sel.getDouble("megapixels"), 1e-9)
        assertEquals(32, sel.getInt("multiple"))
    }

    @Test
    fun videoIsUnaffected() {
        // 视频永不启用 App 的官方样式选择器（继续走 VideoSizeRow）
        assertFalse(appResolutionSelectorApplies("video", true, "9", false))
        assertFalse(appResolutionSelectorApplies("video", false, null, false))
        // 图片：普通 image_sizes / r62 兜底都启用；r65 起自带选择器也启用（内置选择器接管）
        assertTrue(appResolutionSelectorApplies("image", true, null, false))
        assertTrue(appResolutionSelectorApplies("image", false, "9", false))
        assertFalse(appResolutionSelectorApplies("image", false, null, false))
        assertTrue(appResolutionSelectorApplies("image", false, null, true))
        assertTrue(appResolutionSelectorApplies("image", true, "9", true))
        // 视频即使有自带选择器也不接管
        assertFalse(appResolutionSelectorApplies("video", false, null, true))
        // exact 键只在选择器状态（非自定义）写；自定义 / 视频（null）不写
        assertTrue(resolutionExactFlag(ResolutionState("9:16 (Portrait Widescreen)", 1.0, 8, custom = false)))
        assertFalse(resolutionExactFlag(ResolutionState("9:16 (Portrait Widescreen)", 1.0, 8, custom = true)))
        assertFalse(resolutionExactFlag(null))
        // 视频尺寸串（1280x720 / source）解析与老行为一致
        assertEquals(listOf(1280 to 720), parseSizes(JSONArray().put("1280x720")))
        assertEquals(listOf(1280 to 720), parseSizes(JSONArray().put("1280X720"), exact = true))
        assertTrue(parseSizes(JSONArray().put("source")).isNullOrEmpty())
    }

    @Test
    fun legacyPresetMigrationKeepsActualSubmittedOutputSize() {
        val krea = builtin("Krea2_T2I.json")
        val specs = imageSizesSpecs("9")
        for (p in BUILTIN_SIZES) {
            val raw = "${p.width}x${p.height}"
            // r62 实际提交：parseSizes 无 exact → align16
            val oldSubmitted = parseSizes(JSONArray().put(raw))!!.single()
            // r63 迁移 + 提交（选择器状态带 exact；自定义状态照旧 align16）
            val restored = restoreResolution(JSONObject(), listOf(raw), null, null)
            val body = bodyWithSize(restored.size, exact = resolutionExactFlag(restored.state))
            val newSubmitted = planCustomSizes(specs, krea, body).sizes.single()
            assertEquals("旧预设 $raw 出图尺寸不变", oldSubmitted, newSubmitted)
        }
    }
}
