package com.mie.kreaworkbench.ui.screens.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryDateRailTest {
    @Test
    fun `header indices follow one header plus ceil rows`() {
        assertEquals(listOf(0, 2, 4, 7), galleryGroupHeaderIndices(listOf(1, 3, 4, 7)))
    }

    @Test
    fun `empty group sizes yield empty headers`() {
        assertEquals(emptyList<Int>(), galleryGroupHeaderIndices(emptyList()))
    }

    @Test
    fun `group of item covers header row and trailing spacer`() {
        val headers = galleryGroupHeaderIndices(listOf(1, 3, 4, 7))
        assertEquals(0, galleryGroupOfItem(0, headers))
        assertEquals(0, galleryGroupOfItem(1, headers))
        assertEquals(1, galleryGroupOfItem(2, headers))
        assertEquals(2, galleryGroupOfItem(4, headers))
        assertEquals(2, galleryGroupOfItem(6, headers))
        assertEquals(3, galleryGroupOfItem(7, headers))
        // 末尾 Spacer：最后一组 7 张 → 标题 7 + 3 行 = 下一项 11
        assertEquals(3, galleryGroupOfItem(11, headers))
        assertEquals(0, galleryGroupOfItem(-3, headers))
        assertEquals(3, galleryGroupOfItem(99, headers))
    }

    @Test
    fun `rail group at clamps fraction and maps ends`() {
        assertEquals(0, galleryRailGroupAt(0f, 5))
        assertEquals(4, galleryRailGroupAt(1f, 5))
        assertEquals(2, galleryRailGroupAt(0.5f, 5))
        assertEquals(0, galleryRailGroupAt(-1f, 5))
        assertEquals(4, galleryRailGroupAt(2f, 5))
    }

    @Test
    fun `dot sampling caps at 18 and highlight stays monotonic`() {
        assertEquals(5, galleryRailDotCount(5))
        assertEquals(18, galleryRailDotCount(18))
        assertEquals(18, galleryRailDotCount(40))
        val groups = 40
        val dots = galleryRailDotCount(groups)
        var prev = -1
        for (g in 0 until groups) {
            val d = galleryRailDotForGroup(g, groups, dots)
            assertTrue("dot $d out of range", d in 0 until dots)
            assertTrue("dot mapping not monotonic at $g", d >= prev)
            prev = d
        }
        assertEquals(0, galleryRailDotForGroup(0, groups, dots))
        assertEquals(dots - 1, galleryRailDotForGroup(groups - 1, groups, dots))
        assertEquals(7, galleryRailDotForGroup(7, 12, 12))
    }

    @Test
    fun `card window covers all short lists and sticks to edges`() {
        assertEquals(0 until 5, galleryRailWindow(2, 5))
        assertEquals(0..8, galleryRailWindow(0, 20))
        assertEquals(6..14, galleryRailWindow(10, 20))
        assertEquals(11..19, galleryRailWindow(19, 20))
        val mid = galleryRailWindow(10, 20)
        assertEquals(9, mid.count())
        assertTrue(mid.first >= 0 && mid.last < 20)
    }
}
