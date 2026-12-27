package com.mie.kreaworkbench.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeStyleTest {

    @Test
    fun `classic recognized only case-sensitively`() {
        assertEquals(ThemeKind.CLASSIC, resolveThemeKind("classic"))
        assertEquals(ThemeKind.PILE, resolveThemeKind("pile"))
        assertEquals(ThemeKind.GLASS, resolveThemeKind("glass"))
        assertEquals(ThemeKind.GLASS, resolveThemeKind(null))
        assertEquals(ThemeKind.GLASS, resolveThemeKind(""))
        assertEquals(ThemeKind.GLASS, resolveThemeKind("Classic"))
        assertEquals(ThemeKind.GLASS, resolveThemeKind("Pile"))
        assertEquals(ThemeKind.GLASS, resolveThemeKind("modern"))
    }

    @Test
    fun `glass rows on any api`() {
        assertEquals(
            listOf(AppearanceRow.STYLE, AppearanceRow.LANGUAGE, AppearanceRow.BLUR),
            appearanceRows(ThemeKind.GLASS, 34),
        )
        assertEquals(
            listOf(AppearanceRow.STYLE, AppearanceRow.LANGUAGE, AppearanceRow.BLUR),
            appearanceRows(ThemeKind.GLASS, 28),
        )
    }

    @Test
    fun `classic rows with dynamic color on api 31 plus`() {
        assertEquals(
            listOf(
                AppearanceRow.STYLE,
                AppearanceRow.THEME,
                AppearanceRow.PALETTE,
                AppearanceRow.LANGUAGE,
                AppearanceRow.DYNAMIC,
                AppearanceRow.AMOLED,
            ),
            appearanceRows(ThemeKind.CLASSIC, 34),
        )
        assertEquals(
            listOf(
                AppearanceRow.STYLE,
                AppearanceRow.THEME,
                AppearanceRow.PALETTE,
                AppearanceRow.LANGUAGE,
                AppearanceRow.AMOLED,
            ),
            appearanceRows(ThemeKind.CLASSIC, 30),
        )
        assert(appearanceRows(ThemeKind.CLASSIC, 31).contains(AppearanceRow.DYNAMIC))
    }

    /** r51：即时预览开关挪到生成页「更多设置」抽屉，外观页枚举只剩主题相关行。 */
    @Test
    fun `appearance rows trimmed to theme-related only`() {
        assertEquals(
            listOf(
                AppearanceRow.STYLE,
                AppearanceRow.THEME,
                AppearanceRow.PALETTE,
                AppearanceRow.LANGUAGE,
                AppearanceRow.DYNAMIC,
                AppearanceRow.AMOLED,
                AppearanceRow.BLUR,
            ),
            AppearanceRow.entries.toList(),
        )
    }

    @Test
    fun `stored ids stay stable`() {
        assertEquals(listOf("glass", "classic", "pile"), ThemeKind.entries.map { it.id })
    }

    /** r70：配色 id 落盘，改名等于把用户的选择丢回蓝。 */
    @Test
    fun `palette ids stay stable`() {
        assertEquals(
            listOf("blue", "darkroom", "sakura", "lilac"),
            ThemePalette.entries.map { it.id },
        )
    }

    @Test
    fun `unknown palette falls back to blue`() {
        assertEquals(ThemePalette.DARKROOM, resolvePalette("darkroom"))
        assertEquals(ThemePalette.SAKURA, resolvePalette("sakura"))
        assertEquals(ThemePalette.LILAC, resolvePalette("lilac"))
        assertEquals(ThemePalette.BLUE, resolvePalette("blue"))
        assertEquals(ThemePalette.BLUE, resolvePalette(null))
        assertEquals(ThemePalette.BLUE, resolvePalette(""))
        assertEquals(ThemePalette.BLUE, resolvePalette("Darkroom"))
        assertEquals(ThemePalette.BLUE, resolvePalette("mint"))
    }

    /** 动态取色生效时颜色由壁纸决定，配色行收起；API 31 以下动态取色不生效，配色行照常显示。 */
    @Test
    fun `palette row hidden while dynamic color is in effect`() {
        assertEquals(
            listOf(
                AppearanceRow.STYLE,
                AppearanceRow.THEME,
                AppearanceRow.LANGUAGE,
                AppearanceRow.DYNAMIC,
                AppearanceRow.AMOLED,
            ),
            appearanceRows(ThemeKind.CLASSIC, 34, dynamicOn = true),
        )
        assertTrue(appearanceRows(ThemeKind.CLASSIC, 30, dynamicOn = true).contains(AppearanceRow.PALETTE))
        assertTrue(appearanceRows(ThemeKind.CLASSIC, 34, dynamicOn = false).contains(AppearanceRow.PALETTE))
    }

    @Test
    fun `glass never shows palette row`() {
        assertFalse(appearanceRows(ThemeKind.GLASS, 34, dynamicOn = false).contains(AppearanceRow.PALETTE))
        assertFalse(appearanceRows(ThemeKind.GLASS, 34, dynamicOn = true).contains(AppearanceRow.PALETTE))
        assertFalse(appearanceRows(ThemeKind.GLASS, 28, dynamicOn = true).contains(AppearanceRow.PALETTE))
    }

    @Test
    fun `pile rows hide palette dynamic and blur`() {
        assertEquals(
            listOf(
                AppearanceRow.STYLE,
                AppearanceRow.THEME,
                AppearanceRow.LANGUAGE,
                AppearanceRow.AMOLED,
            ),
            appearanceRows(ThemeKind.PILE, 34),
        )
        assertEquals(
            appearanceRows(ThemeKind.PILE, 34),
            appearanceRows(ThemeKind.PILE, 28, dynamicOn = true),
        )
        assertFalse(appearanceRows(ThemeKind.PILE, 34).contains(AppearanceRow.PALETTE))
        assertFalse(appearanceRows(ThemeKind.PILE, 34).contains(AppearanceRow.DYNAMIC))
        assertFalse(appearanceRows(ThemeKind.PILE, 34).contains(AppearanceRow.BLUR))
    }
}
