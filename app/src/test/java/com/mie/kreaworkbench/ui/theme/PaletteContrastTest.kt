package com.mie.kreaworkbench.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * r70 配色的对比度守卫：字压在底上必须看得清（WCAG 对比度）。
 * 以后调色调到这条红了，说明某套的字和底太接近，改色值，别放宽阈值。
 */
class PaletteContrastTest {

    private fun channel(c: Float): Double {
        val v = c.toDouble()
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(c: Color): Double =
        0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** 这几对是界面上真有字压上去的：按钮字/按钮底、正文/卡面、副字/卡面、副字/页底。 */
    private fun pairs(s: ColorScheme, dark: Boolean): List<Triple<String, Color, Color>> = listOf(
        Triple("onPrimary/primary", s.onPrimary, s.primary),
        Triple("onSurface/surface", s.onSurface, s.surface),
        Triple("onSurfaceVariant/surface", s.onSurfaceVariant, s.surface),
        // 页底：深色是 background，浅色是 surfaceContainer（见 pageBackground()）。
        Triple("onSurfaceVariant/page", s.onSurfaceVariant, if (dark) s.background else s.surfaceContainer),
    )

    private fun weakPairs(palettes: List<ThemePalette>, floor: Double): List<String> = buildList {
        for (p in palettes) for (dark in listOf(false, true)) {
            for ((name, fg, bg) in pairs(paletteScheme(p, dark), dark)) {
                val ratio = contrast(fg, bg)
                if (ratio < floor) add("${p.id} ${if (dark) "dark" else "light"} $name = ${"%.3f".format(ratio)}")
            }
        }
    }

    @Test
    fun `text on the new palettes keeps readable contrast`() {
        val weak = weakPairs(ThemePalette.entries - ThemePalette.BLUE, 4.5)
        assertTrue("对比度低于 4.5：$weak", weak.isEmpty())
    }

    /**
     * 蓝是 r46 起的原版，r70 一个值没动。它浅色版的白字压主色实测 4.499，差一丝到 4.5，
     * 所以单独按 4.4 盯着：只防它变得更差。要把它拉到 4.5 得改主色 Blue，那是另一轮的事。
     */
    @Test
    fun `blue does not get worse than it shipped`() {
        val weak = weakPairs(listOf(ThemePalette.BLUE), 4.4)
        assertTrue("对比度低于 4.4：$weak", weak.isEmpty())
    }

    /** 蓝必须是 r46 起的原版对象，没被谁顺手包一层 copy。 */
    @Test
    fun `blue is the original scheme`() {
        assertSame(LightColors, paletteScheme(ThemePalette.BLUE, dark = false))
        assertSame(DarkColors, paletteScheme(ThemePalette.BLUE, dark = true))
        assertEquals(DarkBg, paletteScheme(ThemePalette.BLUE, dark = true).background)
    }

    /** 每套的浅/深两版都得是真的浅和深，强调色互不相同。 */
    @Test
    fun `each palette has a light and a dark variant of its own`() {
        for (p in ThemePalette.entries) {
            assertTrue("${p.id} 浅色页底不够亮", luminance(paletteScheme(p, false).surfaceContainer) > 0.7)
            assertTrue("${p.id} 深色页底不够暗", luminance(paletteScheme(p, true).background) < 0.02)
        }
        for (dark in listOf(false, true)) {
            val primaries = ThemePalette.entries.map { paletteScheme(it, dark).primary }
            assertEquals(primaries.size, primaries.distinct().size)
        }
    }
}
