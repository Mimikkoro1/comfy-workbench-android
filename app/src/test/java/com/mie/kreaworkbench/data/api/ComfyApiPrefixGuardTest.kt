package com.mie.kreaworkbench.data.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r75 源码守卫：ComfyUI HTTP 调用点必须走 /api 前缀；/ws 与抽卡服务接口不许被误改。
 * 不跑 Android 运行时，直接读源码。
 */
class ComfyApiPrefixGuardTest {

    private fun source(relative: String): String {
        val candidates = listOf(File(relative), File("..", relative), File("../..", relative))
        val f = candidates.firstOrNull { it.isFile }
        assertTrue(
            "找不到源文件，试过：${candidates.joinToString { it.absolutePath }}",
            f != null,
        )
        return f!!.readText()
    }

    @Test
    fun comfyApiGetAndPostPrefixPathsAndQueueCompareUsesHelper() {
        val api = source("app/src/main/java/com/mie/kreaworkbench/data/comfy/ComfyApi.kt")
        assertTrue("get() 必须经 comfyApiPath 补 /api 前缀", api.contains("val apiPath = comfyApiPath(path)"))
        assertTrue("post() 必须经 comfyApiPath 补 /api 前缀", api.contains("Request.Builder().url(base + apiPath)"))
        assertTrue("队列触碰判断必须走 comfyTouchesQueue", api.contains("comfyTouchesQueue(path)"))
        assertFalse(
            "旧的裸路径比较会在前缀迁移后悄悄失效",
            api.contains("path == \"/prompt\"") || api.contains("path == \"/interrupt\"") || api.contains("path == \"/queue\""),
        )
        assertTrue("测试连接的 system_stats 必须走 /api 前缀", api.contains("comfyApiPath(\"/system_stats\")"))
        assertFalse("ComfyApi 不应再直拼无前缀 /system_stats", api.contains("b + \"/system_stats\""))
    }

    @Test
    fun transferUploadAndViewCarryApiPrefix() {
        val transfer = source("app/src/main/java/com/mie/kreaworkbench/data/api/Transfer.kt")
        assertTrue(transfer.contains("comfyApiPath(\"/upload/image\")"))
        assertFalse(transfer.contains("\"\$base/upload/image\""))
        assertTrue(transfer.contains("comfyApiPath(\"/view?"))
        assertTrue("相对下载路径也要补 /api，避免旧 /view 漏网", transfer.contains("base + comfyApiPath(urlPath)"))
    }

    @Test
    fun lanScannerProbesPrefixedSystemStats() {
        val scanner = source("app/src/main/java/com/mie/kreaworkbench/data/discovery/LanScanner.kt")
        assertTrue(scanner.contains("comfyApiPath(\"/system_stats\")"))
        assertFalse(
            "局域网扫描不应再直拼无前缀 /system_stats",
            scanner.contains("http://\$host:\$port/system_stats"),
        )
        assertTrue("抽卡扫描仍走自己的 /api/health", scanner.contains("/api/health"))
    }

    @Test
    fun websocketKeepsUnprefixedWs() {
        val progress = source("app/src/main/java/com/mie/kreaworkbench/data/comfy/ComfyProgress.kt")
        val api = source("app/src/main/java/com/mie/kreaworkbench/data/comfy/ComfyApi.kt")
        val helper = source("app/src/main/java/com/mie/kreaworkbench/data/api/ComfyHttp.kt")
        assertTrue(progress.contains("comfyWsPath("))
        assertTrue(api.contains("comfyWsPath("))
        assertTrue(helper.contains("\"/ws?clientId=\$clientId\""))
        assertFalse(helper.contains("/api/ws"))
        assertFalse(progress.contains("/api/ws"))
        assertFalse(api.contains("/api/ws"))
    }

    @Test
    fun gachaOwnApiRoutesAreUntouched() {
        val gacha = source("app/src/main/java/com/mie/kreaworkbench/data/gacha/AdvGacha.kt")
        assertTrue(gacha.contains("endpoint(base, \"/api/masters\")"))
        assertTrue(gacha.contains("endpoint(req.base, \"/api/draw\")"))
        assertFalse(gacha.contains("/api/api/masters"))
        assertFalse(gacha.contains("/api/api/draw"))
        assertFalse(gacha.contains("comfyApiPath"))
    }

    @Test
    fun internalLogRoutesSkipApiPrefix() {
        val api = source("app/src/main/java/com/mie/kreaworkbench/data/comfy/ComfyApi.kt")
        val helper = source("app/src/main/java/com/mie/kreaworkbench/data/api/ComfyHttp.kt")
        assertTrue(helper.contains("fun comfyInternalPath"))
        assertTrue(api.contains("comfyInternalPath(\"/internal/logs/raw\")"))
        assertTrue(api.contains("comfyInternalPath(\"/internal/logs/subscribe\")"))
        assertFalse(
            "内部日志路由不许走 comfyApiPath，否则会变成 /api/internal/...",
            api.contains("comfyApiPath(\"/internal"),
        )
        assertFalse(api.contains("/api/internal/logs"))
        assertTrue("普通 get() 仍必须补 /api 前缀", api.contains("val apiPath = comfyApiPath(path)"))
    }

    @Test
    fun websocketLogsHandlerDoesNotTouchApiPrefix() {
        val progress = source("app/src/main/java/com/mie/kreaworkbench/data/comfy/ComfyProgress.kt")
        assertTrue(progress.contains("\"logs\""))
        assertTrue(progress.contains("parseLogEntries"))
        assertFalse(progress.contains("/api/ws"))
        assertFalse(progress.contains("/api/internal"))
    }
}
