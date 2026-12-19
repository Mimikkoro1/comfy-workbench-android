package com.mie.kreaworkbench.data.workflows

import com.mie.kreaworkbench.data.BUILTIN_SIZES
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r63：ComfyUI 官方 ResolutionSelector 公式 / 反推 / 存档迁移（纯逻辑）。
 * 对照值来自 PLAN_r63 §1.4 与 §3.2（用 ComfyUI v0.47.1 nodes_resolution.py 实跑）。
 */
class ResolutionSelectorTest {

    private val square = "1:1 (Square)"
    private val r2x3 = "2:3 (Portrait Photo)"
    private val r3x2 = "3:2 (Photo)"
    private val r9x16 = "9:16 (Portrait Widescreen)"
    private val r16x9 = "16:9 (Widescreen)"
    private val r21x9 = "21:9 (Ultrawide)"

    @Test
    fun officialAspectTableMatchesComfyUiOrderAndLabels() {
        assertEquals(
            listOf(
                "1:1 (Square)" to (1 to 1),
                "2:3 (Portrait Photo)" to (2 to 3),
                "3:2 (Photo)" to (3 to 2),
                "3:4 (Portrait Standard)" to (3 to 4),
                "4:3 (Standard)" to (4 to 3),
                "9:16 (Portrait Widescreen)" to (9 to 16),
                "16:9 (Widescreen)" to (16 to 9),
                "21:9 (Ultrawide)" to (21 to 9),
            ),
            RESOLUTION_ASPECT_RATIOS.map { it.label to (it.widthRatio to it.heightRatio) },
        )
    }

    @Test
    fun officialFormulaMatchesReferenceTable() {
        assertEquals(1024 to 1024, officialResolutionSize(square, 1.0, 8))
        assertEquals(768 to 1368, officialResolutionSize(r9x16, 1.0, 8))
        assertEquals(1088 to 1920, officialResolutionSize(r9x16, 2.0, 32))
        assertEquals(2208 to 960, officialResolutionSize(r21x9, 2.0, 32))
        assertEquals(1024 to 1536, officialResolutionSize(r2x3, 1.5, 8))
        assertEquals(1536 to 864, officialResolutionSize(r16x9, 1.27, 8))
        assertEquals(280 to 376, officialResolutionSize("3:4 (Portrait Standard)", 0.1, 8))
        assertEquals(6272 to 2688, officialResolutionSize(r21x9, 16.0, 128))
        assertEquals(1812 to 1356, officialResolutionSize("4:3 (Standard)", 2.35, 12))
        // 768×1368 里 1368 不是 16 的倍数：官方结果只保证是 multiple 的倍数
        assertEquals(0, 1368 % 8)
        assertTrue(1368 % 16 != 0)
    }

    @Test
    fun officialFormulaRejectsInvalidInputs() {
        assertNull("未知比例", officialResolutionSize("5:4", 1.0, 8))
        assertNull("mp 非正", officialResolutionSize(square, 0.0, 8))
        assertNull("mp NaN", officialResolutionSize(square, Double.NaN, 8))
        assertNull("multiple 非正", officialResolutionSize(square, 1.0, 0))
    }

    @Test
    fun clampHelpers() {
        assertEquals(0.1, clampResolutionMegapixels(0.0), 1e-9)
        assertEquals(16.0, clampResolutionMegapixels(99.0), 1e-9)
        assertEquals(1.27, clampResolutionMegapixels(1.266), 1e-9)
        assertEquals(1.0, clampResolutionMegapixels(Double.NaN), 1e-9)
        assertEquals(1.0, clampResolutionMegapixels(Double.POSITIVE_INFINITY), 1e-9)
        assertEquals(8, clampResolutionMultiple(8))
        assertEquals(8, clampResolutionMultiple(-5))
        assertEquals(8, clampResolutionMultiple(9))
        assertEquals(12, clampResolutionMultiple(10))
        assertEquals(12, clampResolutionMultiple(12))
        assertEquals(16, clampResolutionMultiple(14))
        assertEquals(128, clampResolutionMultiple(200))
    }

    @Test
    fun reverseMappingMatchesLegacyBuiltinTable() {
        data class Row(val w: Int, val h: Int, val selector: Boolean, val aspect: String, val mp: Double, val multiple: Int)
        val rows = listOf(
            Row(1152, 1728, true, r2x3, 1.90, 8),
            Row(1024, 1536, true, r2x3, 1.50, 8),
            Row(1216, 1728, false, r2x3, 2.00, 8),
            // PLAN 表写的是 2.00 MP / 32；按 §3.2 规则（mp 保留两位小数 = 1.99，multiple 从 8 起扫）
            // 先命中 16，公式结果仍是 1088×1920。
            Row(1088, 1920, true, r9x16, 1.99, 16),
            Row(1440, 2560, true, r9x16, 3.52, 8),
            Row(1152, 2560, false, r9x16, 2.81, 8),
            Row(1536, 1536, true, square, 2.25, 8),
            Row(1536, 1024, true, r3x2, 1.50, 8),
            Row(1728, 1216, false, r3x2, 2.00, 8),
            Row(1536, 864, true, r16x9, 1.27, 8),
            // 纯反推函数按 §3.2 扫 8..128 步进 4：multiple=12 时公式正好得到 1728×972。
            // 注意：旧存档迁移走 restoreResolution，会用 r62 实际提交的生效宽高（见下一个测试）。
            Row(1728, 972, true, r16x9, 1.60, 12),
        )
        for (row in rows) {
            val st = deriveResolutionState(row.w, row.h)
            assertEquals("aspect ${row.w}x${row.h}", row.aspect, st.aspect)
            assertEquals("mp ${row.w}x${row.h}", row.mp, st.megapixels, 1e-9)
            assertEquals("multiple ${row.w}x${row.h}", row.multiple, st.multiple)
            assertEquals("custom ${row.w}x${row.h}", !row.selector, st.custom)
            if (!st.custom) {
                assertEquals("公式回算 ${row.w}x${row.h}", row.w to row.h, officialResolutionSize(st.aspect, st.megapixels, st.multiple))
            }
        }
        // 自定义的三项只是按旧宽高反推的展示值
        val custom = deriveResolutionState(1216, 1728)
        assertTrue(custom.custom)
        assertEquals(r2x3, custom.aspect)
        // 非法尺寸不崩
        assertEquals(ResolutionState(), deriveResolutionState(0, 0))
    }

    @Test
    fun legacyMigrationDerivesFromEffectiveAlignedSizeSoOutputIsPreserved() {
        // 旧提交端 parseSizes 先把宽高 align16（向下取 16 的倍数、下限 64）。
        // 11 个旧 BUILTIN_SIZES 升级后必须仍提交与 r62 完全相同的宽高。
        for (p in BUILTIN_SIZES) {
            val raw = "${p.width}x${p.height}"
            val oldSubmitted = (p.width / 16 * 16).coerceAtLeast(64) to (p.height / 16 * 16).coerceAtLeast(64)
            val r = restoreResolution(JSONObject(), listOf(raw), null, null)
            assertEquals("旧预设 $raw 迁移后尺寸不变", "${oldSubmitted.first}x${oldSubmitted.second}", r.size)
            if (!r.state.custom) {
                assertEquals(
                    "选择器状态公式回算 $raw",
                    oldSubmitted,
                    officialResolutionSize(r.state.aspect, r.state.megapixels, r.state.multiple),
                )
            }
        }
        // 具体项：10 项与原始宽高一致；1728×972 旧提交实际是 1728×960 →
        // 16:9 / 1.58 MP / multiple 24 正好算出 1728×960（输出不变，不出现 1728×972 的新尺寸）
        val t1 = restoreResolution(JSONObject(), listOf("1152x1728"), null, null)
        assertEquals(ResolutionState(r2x3, 1.90, 8, false), t1.state)
        assertEquals("1152x1728", t1.size)
        val t1088 = restoreResolution(JSONObject(), listOf("1088x1920"), null, null)
        assertEquals(ResolutionState(r9x16, 1.99, 16, false), t1088.state)
        assertEquals("1088x1920", t1088.size)
        val t972 = restoreResolution(JSONObject(), listOf("1728x972"), null, null)
        assertEquals(ResolutionState(r16x9, 1.58, 24, false), t972.state)
        assertEquals("1728x960", t972.size)
        val c1 = restoreResolution(JSONObject(), listOf("1216x1728"), null, null)
        assertTrue(c1.state.custom)
        assertEquals("1216x1728", c1.size)
        val c2 = restoreResolution(JSONObject(), listOf("1152x2560"), null, null)
        assertTrue(c2.state.custom)
        assertEquals("1152x2560", c2.size)
        val c3 = restoreResolution(JSONObject(), listOf("1728x1216"), null, null)
        assertTrue(c3.state.custom)
        assertEquals("1728x1216", c3.size)
        // 从未保存过的工作流：节点字面量宽高不是 16 的倍数时，按 r62 生效值反推（不改变旧输出 768×1360）。
        // 768×1360 正好是 9:16 / 1.0 MP / multiple 16 的官方结果 → 选择器状态，公式回算仍是 768×1360。
        val node = restoreResolution(JSONObject(), emptyList(), 768, 1368)
        assertEquals(ResolutionState(r9x16, 1.0, 16, false), node.state)
        assertEquals("768x1360", node.size)
        assertEquals(768 to 1360, officialResolutionSize(node.state.aspect, node.state.megapixels, node.state.multiple))
    }

    @Test
    fun sanitizeAndJsonRoundTrip() {
        val bad = parseResolutionJson(JSONObject().put("aspect", "nope").put("mp", "abc").put("multiple", "xyz"))
        assertNotNull(bad)
        assertEquals(RESOLUTION_DEFAULT_ASPECT, bad!!.aspect)
        assertEquals(1.0, bad.megapixels, 1e-9)
        assertEquals(8, bad.multiple)
        assertFalse(bad.custom)

        val partial = parseResolutionJson(JSONObject().put("mp", 2.5))!!
        assertEquals(RESOLUTION_DEFAULT_ASPECT, partial.aspect)
        assertEquals(2.5, partial.megapixels, 1e-9)
        assertEquals(8, partial.multiple)

        val clamped = parseResolutionJson(JSONObject().put("mp", 99).put("multiple", 1000).put("custom", true))!!
        assertEquals(16.0, clamped.megapixels, 1e-9)
        assertEquals(128, clamped.multiple)
        assertTrue(clamped.custom)

        assertNull(parseResolutionJson(null))

        val state = ResolutionState(r21x9, 2.35, 12, custom = false)
        val json = resolutionStateToJson(state)
        assertEquals(r21x9, json.getString("aspect"))
        assertEquals(2.35, json.getDouble("mp"), 1e-9)
        assertEquals(12, json.getInt("multiple"))
        assertFalse(json.getBoolean("custom"))
        assertEquals(state, parseResolutionJson(json))
    }

    @Test
    fun restoreUsesStoredStateDirectly() {
        val saved = JSONObject().put(
            RESOLUTION_JSON_KEY,
            JSONObject().put("aspect", r9x16).put("mp", 1.0).put("multiple", 8).put("custom", false),
        )
        val r = restoreResolution(saved, listOf("1152x1728"), 1152, 1728)
        assertFalse(r.state.custom)
        assertEquals(ResolutionState(r9x16, 1.0, 8), r.state)
        assertEquals("768x1368", r.size)

        // 自定义状态保留存档里的精确宽高
        val savedCustom = JSONObject().put(
            RESOLUTION_JSON_KEY,
            JSONObject().put("aspect", r9x16).put("mp", 2.81).put("multiple", 8).put("custom", true),
        )
        val rc = restoreResolution(savedCustom, listOf("1152x2560"), 1152, 2560)
        assertTrue(rc.state.custom)
        assertEquals("1152x2560", rc.size)
    }

    @Test
    fun restoreMigratesOldSavesAndMissingOrCorruptFields() {
        // 旧存档：只有 sizes，没有 kwb_resolution
        val ok = restoreResolution(JSONObject().put("sizes", listOf("1440x2560")), listOf("1440x2560"), 1152, 1728)
        assertEquals(ResolutionState(r9x16, 3.52, 8, false), ok.state)
        assertEquals("1440x2560", ok.size)

        val custom = restoreResolution(JSONObject(), listOf("1216x1728"), 1024, 1024)
        assertTrue(custom.state.custom)
        assertEquals("1216x1728", custom.size)

        // 旧存档 1728×972：r62 实际提交 1728×960，迁移后仍是 1728×960
        val legacy972 = restoreResolution(JSONObject().put("sizes", listOf("1728x972")), listOf("1728x972"), 1152, 1728)
        assertEquals(ResolutionState(r16x9, 1.58, 24, false), legacy972.state)
        assertEquals("1728x960", legacy972.size)

        // 什么都没存过 → 用节点当前宽高反推
        val fromNode = restoreResolution(JSONObject(), emptyList(), 1536, 1024)
        assertEquals(ResolutionState(r3x2, 1.50, 8, false), fromNode.state)
        assertEquals("1536x1024", fromNode.size)

        // 旧存档值非法 / 空 → 节点；节点也没有 → 官方默认 1024×1024
        val fromNodeAfterJunk = restoreResolution(JSONObject(), listOf("abc", "source"), 1024, 1024)
        assertEquals("1024x1024", fromNodeAfterJunk.size)
        val dflt = restoreResolution(JSONObject(), listOf("abc"), null, null)
        assertEquals(ResolutionState(square, 1.0, 8, false), dflt.state)
        assertEquals("1024x1024", dflt.size)
        assertEquals("1024x1024", restoreResolution(null, emptyList(), 0, -1).size)

        // kwb_resolution 损坏（不是对象 / 字段非法）不崩，按无私有键处理
        val corrupt = restoreResolution(JSONObject().put(RESOLUTION_JSON_KEY, "broken"), listOf("1024x1536"), null, null)
        assertEquals(ResolutionState(r2x3, 1.50, 8, false), corrupt.state)
        val badFields = restoreResolution(
            JSONObject().put(RESOLUTION_JSON_KEY, JSONObject().put("aspect", 123).put("mp", -5).put("multiple", 7)),
            emptyList(), null, null,
        )
        assertEquals(RESOLUTION_DEFAULT_ASPECT, badFields.state.aspect)
        assertEquals("非正 mp 视为非法 → 默认 1.0", 1.0, badFields.state.megapixels, 1e-9)
        assertEquals(8, badFields.state.multiple)
        assertEquals("1024x1024", badFields.size)

        // 自定义但没有任何可用宽高 → 退回默认，不崩
        val customNoSize = restoreResolution(
            JSONObject().put(RESOLUTION_JSON_KEY, JSONObject().put("aspect", r9x16).put("mp", 1.0).put("multiple", 8).put("custom", true)),
            emptyList(), null, null,
        )
        assertEquals(ResolutionState(), customNoSize.state)
        assertEquals("1024x1024", customNoSize.size)
    }
}
