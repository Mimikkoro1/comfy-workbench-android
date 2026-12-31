package com.mie.kreaworkbench.data.comfy

/** 实时日志监听的界面状态。 */
enum class LogListenKind {
    /** 未监听。 */
    IDLE,
    /** 本机任务自动监听中。 */
    AUTO,
    /** 用户手动打开开关。 */
    MANUAL,
    /** 本轮已结束，日志保留。 */
    ROUND_DONE,
    /** 服务端没有 `/internal/logs`。 */
    UNSUPPORTED,
}

data class LogListenSnapshot(
    val kind: LogListenKind = LogListenKind.IDLE,
    val switchOn: Boolean = false,
    val ownGenerating: Boolean = false,
    /** 本机任务进行中被用户关掉后，本轮不再自动重开。 */
    val userMutedAuto: Boolean = false,
    /** 手动监听期间是否已经看到过队列 > 0。 */
    val seenBusy: Boolean = false,
    val lastQueue: Int? = null,
    val unsupported: Boolean = false,
)

enum class LogListenCmd { NONE, START, STOP }

data class LogListenStep(val next: LogListenSnapshot, val cmd: LogListenCmd)

sealed interface LogListenEvent {
    data class OwnGenerating(val active: Boolean) : LogListenEvent
    data object UserOn : LogListenEvent
    data object UserOff : LogListenEvent
    data class Queue(val remaining: Int) : LogListenEvent
    data object MarkUnsupported : LogListenEvent
}

/**
 * 自动监听 / 手动开关状态机。纯函数，方便单测覆盖：
 * 自己跑图自动启停、他人跑图追完一轮自动停、点开时队列为空不秒关、手动关闭立即退订。
 */
fun reduceLogListen(cur: LogListenSnapshot, event: LogListenEvent): LogListenStep {
    if (event is LogListenEvent.MarkUnsupported) {
        val next = cur.copy(
            kind = LogListenKind.UNSUPPORTED,
            switchOn = false,
            unsupported = true,
            seenBusy = false,
            userMutedAuto = false,
        )
        val cmd = if (cur.switchOn) LogListenCmd.STOP else LogListenCmd.NONE
        return LogListenStep(next, cmd)
    }
    if (cur.unsupported && event !is LogListenEvent.OwnGenerating) {
        return LogListenStep(cur.copy(kind = LogListenKind.UNSUPPORTED, switchOn = false), LogListenCmd.NONE)
    }

    return when (event) {
        is LogListenEvent.OwnGenerating -> onOwnGenerating(cur, event.active)
        LogListenEvent.UserOn -> onUserOn(cur)
        LogListenEvent.UserOff -> onUserOff(cur)
        is LogListenEvent.Queue -> onQueue(cur, event.remaining)
        LogListenEvent.MarkUnsupported -> LogListenStep(cur, LogListenCmd.NONE)
    }
}

private fun onOwnGenerating(cur: LogListenSnapshot, active: Boolean): LogListenStep {
    if (cur.unsupported) {
        return LogListenStep(cur.copy(ownGenerating = active, kind = LogListenKind.UNSUPPORTED), LogListenCmd.NONE)
    }
    if (active) {
        if (cur.userMutedAuto) {
            return LogListenStep(cur.copy(ownGenerating = true), LogListenCmd.NONE)
        }
        val already = cur.switchOn && cur.kind == LogListenKind.AUTO
        val next = cur.copy(
            kind = LogListenKind.AUTO,
            switchOn = true,
            ownGenerating = true,
            seenBusy = false,
        )
        return LogListenStep(next, if (already) LogListenCmd.NONE else LogListenCmd.START)
    }
    // 本机任务结束：自动监听退订；手动监听继续等队列信号。
    val cleared = cur.copy(ownGenerating = false, userMutedAuto = false)
    if (cleared.kind == LogListenKind.AUTO && cleared.switchOn) {
        return LogListenStep(
            cleared.copy(kind = LogListenKind.ROUND_DONE, switchOn = false, seenBusy = false),
            LogListenCmd.STOP,
        )
    }
    return LogListenStep(cleared, LogListenCmd.NONE)
}

private fun onUserOn(cur: LogListenSnapshot): LogListenStep {
    if (cur.unsupported) {
        return LogListenStep(cur.copy(kind = LogListenKind.UNSUPPORTED, switchOn = false), LogListenCmd.NONE)
    }
    if (cur.ownGenerating && !cur.userMutedAuto) {
        val already = cur.switchOn && cur.kind == LogListenKind.AUTO
        val next = cur.copy(kind = LogListenKind.AUTO, switchOn = true, userMutedAuto = false)
        return LogListenStep(next, if (already) LogListenCmd.NONE else LogListenCmd.START)
    }
    val busyNow = (cur.lastQueue ?: 0) > 0
    val already = cur.switchOn && cur.kind == LogListenKind.MANUAL
    val next = cur.copy(
        kind = LogListenKind.MANUAL,
        switchOn = true,
        userMutedAuto = false,
        seenBusy = busyNow,
    )
    return LogListenStep(next, if (already) LogListenCmd.NONE else LogListenCmd.START)
}

private fun onUserOff(cur: LogListenSnapshot): LogListenStep {
    val muted = cur.ownGenerating
    val nextKind = when {
        cur.unsupported -> LogListenKind.UNSUPPORTED
        cur.kind == LogListenKind.ROUND_DONE -> LogListenKind.ROUND_DONE
        cur.switchOn -> LogListenKind.IDLE
        else -> cur.kind
    }
    val next = cur.copy(
        kind = nextKind,
        switchOn = false,
        userMutedAuto = muted,
        seenBusy = false,
    )
    val cmd = if (cur.switchOn) LogListenCmd.STOP else LogListenCmd.NONE
    return LogListenStep(next, cmd)
}

private fun onQueue(cur: LogListenSnapshot, remaining: Int): LogListenStep {
    val recorded = cur.copy(lastQueue = remaining)
    if (recorded.kind != LogListenKind.MANUAL || !recorded.switchOn) {
        return LogListenStep(recorded, LogListenCmd.NONE)
    }
    if (remaining > 0) {
        return LogListenStep(recorded.copy(seenBusy = true), LogListenCmd.NONE)
    }
    // remaining == 0：只有已经看到过忙碌，才算「这一轮跑完」。
    if (recorded.seenBusy) {
        return LogListenStep(
            recorded.copy(kind = LogListenKind.ROUND_DONE, switchOn = false, seenBusy = false),
            LogListenCmd.STOP,
        )
    }
    return LogListenStep(recorded, LogListenCmd.NONE)
}
