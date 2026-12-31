package com.mie.kreaworkbench.data.api

/**
 * ComfyUI HTTP 路由前缀（r75）。
 *
 * v0.50.0 起，无 `/api` 前缀的 HTTP API 会打弃用警告；`/api/...` 自 2024 年中起已双注册。
 * `/ws` 是官方永久例外，不要走这里。抽卡服务自己的 `/api/masters`、`/api/draw` 也与此无关。
 */

/** 给 ComfyUI HTTP 路径补上 `/api` 前缀；已带前缀的不重复拼接。查询串原样保留。 */
fun comfyApiPath(path: String): String {
    val raw = path.trim()
    if (raw.isEmpty()) return "/api"
    val withSlash = if (raw.startsWith("/")) raw else "/$raw"
    val pathOnly = withSlash.substringBefore('?')
    if (pathOnly == "/api" || pathOnly.startsWith("/api/")) return withSlash
    return "/api$withSlash"
}

/**
 * 去掉 `/api` 前缀和查询串，得到 `/prompt`、`/queue` 这类裸路径。
 * 带或不带 `/api` 的入参都能比。
 */
fun comfyBareHttpPath(path: String): String {
    val pathOnly = comfyApiPath(path).substringBefore('?')
    return when {
        pathOnly == "/api" -> "/"
        pathOnly.startsWith("/api/") -> pathOnly.removePrefix("/api")
        else -> pathOnly
    }
}

/**
 * POST 这些路径会改队列，需要作废 `/queue` 短缓存。
 * 兼容调用方传入 `/prompt` 或已经带上 `/api/prompt`。
 */
fun comfyTouchesQueue(path: String): Boolean {
    val bare = comfyBareHttpPath(path)
    return bare == "/prompt" || bare == "/interrupt" || bare == "/queue"
}

/** ComfyUI WebSocket 路径。官方永久例外，保持 `/ws`，不加 `/api`。 */
fun comfyWsPath(clientId: String): String = "/ws?clientId=$clientId"

/**
 * ComfyUI 前端内部路由（`/internal/...`）。
 * 这些路径是官方例外：必须打根路径，不能走 r75 的 `/api` 前缀。
 * 若调用方误传了 `/api/internal/...`，剥掉 `/api` 再返回。
 */
fun comfyInternalPath(path: String): String {
    val raw = path.trim()
    if (raw.isEmpty()) return "/internal"
    val withSlash = if (raw.startsWith("/")) raw else "/$raw"
    val pathOnly = withSlash.substringBefore('?')
    val query = withSlash.substringAfter('?', missingDelimiterValue = "")
    val bare = when {
        pathOnly == "/api/internal" || pathOnly.startsWith("/api/internal/") ->
            pathOnly.removePrefix("/api")
        else -> pathOnly
    }
    val rooted = if (bare == "/internal" || bare.startsWith("/internal/")) bare else {
        if (bare.startsWith("/")) "/internal$bare" else "/internal/$bare"
    }
    return if (query.isEmpty() && !withSlash.contains('?')) rooted else "$rooted?$query"
}
