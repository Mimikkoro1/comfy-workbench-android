package com.mie.kreaworkbench.service

/** 冷启动 / 服务重启对账时要不要把这行任务拉起来：离线时 paused 不拉（拉了也只会空转到 deadline）。 */
internal fun shouldKickOnReconcile(state: String, online: Boolean): Boolean = online || state != "paused"

/**
 * r62：任务一旦被取消就不可回到进行中。迟到的下载进度 / 失败回写等非 cancelled 的 live 写入，
 * 在「已取消（内存标记或 live 已是 cancelled）」或「停止标记仍在」时一律丢弃；failed 不在拦截范围。
 */
internal fun dropLiveWriteAfterCancel(phase: String, cancelled: Boolean, stopped: Boolean): Boolean =
    phase != "cancelled" && (cancelled || stopped)
