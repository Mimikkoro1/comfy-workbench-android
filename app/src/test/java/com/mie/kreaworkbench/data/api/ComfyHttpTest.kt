package com.mie.kreaworkbench.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r75：ComfyUI HTTP 路由统一走 /api 前缀；/ws 保持例外。 */
class ComfyHttpTest {

    @Test
    fun regularRoutesGetApiPrefix() {
        val routes = listOf(
            "/prompt",
            "/queue",
            "/interrupt",
            "/history/abc",
            "/history?max_items=64",
            "/object_info/KSampler",
            "/system_stats",
            "/upload/image",
            "/view?filename=a.png&subfolder=&type=output",
        )
        for (route in routes) {
            val prefixed = comfyApiPath(route)
            assertTrue("$route -> $prefixed 应带 /api/ 前缀", prefixed.startsWith("/api/"))
            assertFalse("$route 不应出现 /api/api/", prefixed.contains("/api/api/"))
        }
        assertEquals("/api/prompt", comfyApiPath("/prompt"))
        assertEquals("/api/queue", comfyApiPath("/queue"))
        assertEquals("/api/interrupt", comfyApiPath("/interrupt"))
        assertEquals("/api/history?max_items=64", comfyApiPath("/history?max_items=64"))
        assertEquals("/api/history/pid-1", comfyApiPath("/history/pid-1"))
        assertEquals("/api/object_info/KSampler", comfyApiPath("/object_info/KSampler"))
    }

    @Test
    fun alreadyPrefixedRoutesAreNotDoubled() {
        assertEquals("/api/prompt", comfyApiPath("/api/prompt"))
        assertEquals("/api/queue", comfyApiPath("/api/queue"))
        assertEquals("/api/system_stats", comfyApiPath("/api/system_stats"))
        assertEquals("/api/upload/image", comfyApiPath("/api/upload/image"))
        assertEquals("/api/view?filename=a.png", comfyApiPath("/api/view?filename=a.png"))
        assertEquals("/api", comfyApiPath("/api"))
        assertFalse(comfyApiPath("/api/prompt").contains("/api/api/"))
    }

    @Test
    fun queueTouchComparisonAcceptsBareAndPrefixedPaths() {
        assertTrue(comfyTouchesQueue("/prompt"))
        assertTrue(comfyTouchesQueue("/interrupt"))
        assertTrue(comfyTouchesQueue("/queue"))
        assertTrue(comfyTouchesQueue("/api/prompt"))
        assertTrue(comfyTouchesQueue("/api/interrupt"))
        assertTrue(comfyTouchesQueue("/api/queue"))
        assertFalse(comfyTouchesQueue("/history"))
        assertFalse(comfyTouchesQueue("/api/history"))
        assertFalse(comfyTouchesQueue("/object_info/KSampler"))
        assertEquals("/prompt", comfyBareHttpPath("/api/prompt"))
        assertEquals("/queue", comfyBareHttpPath("/queue"))
        assertEquals("/interrupt", comfyBareHttpPath("/api/interrupt"))
    }

    @Test
    fun directUrlRoutesCarryApiPrefix() {
        assertEquals("/api/system_stats", comfyApiPath("/system_stats"))
        assertEquals("/api/upload/image", comfyApiPath("/upload/image"))
        val view = imageUrl("out.png", "kwb", "output")
        assertTrue(view.startsWith("/api/view?"))
        assertFalse(view.contains("/api/api/"))
        assertTrue(view.contains("filename="))
    }

    @Test
    fun websocketPathStaysWithoutApiPrefix() {
        val ws = comfyWsPath("client-1")
        assertEquals("/ws?clientId=client-1", ws)
        assertFalse(ws.startsWith("/api"))
        assertFalse(ws.contains("/api/ws"))
    }

    @Test
    fun internalLogRoutesStayWithoutApiPrefix() {
        assertEquals("/internal/logs/raw", comfyInternalPath("/internal/logs/raw"))
        assertEquals("/internal/logs/subscribe", comfyInternalPath("/internal/logs/subscribe"))
        assertEquals("/internal/logs/raw", comfyInternalPath("internal/logs/raw"))
        assertEquals("/internal/logs/raw", comfyInternalPath("/api/internal/logs/raw"))
        assertFalse(comfyInternalPath("/internal/logs/raw").startsWith("/api"))
        assertFalse(comfyInternalPath("/internal/logs/subscribe").contains("/api/internal"))
        // 普通 HTTP 仍走 /api；内部日志路径绝不能被 comfyApiPath 误用后还当正确结果。
        assertEquals("/api/internal/logs/raw", comfyApiPath("/internal/logs/raw"))
    }
}
