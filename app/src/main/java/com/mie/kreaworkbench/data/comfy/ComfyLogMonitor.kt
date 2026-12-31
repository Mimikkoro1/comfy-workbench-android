package com.mie.kreaworkbench.data.comfy

import com.mie.kreaworkbench.data.api.ApiException
import com.mie.kreaworkbench.data.settings.SettingsStore
import com.mie.kreaworkbench.service.GenerationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LogUiState(
    val text: String = "",
    val kind: LogListenKind = LogListenKind.IDLE,
    val switchOn: Boolean = false,
    val unsupported: Boolean = false,
)

/**
 * 实时日志监听：自己出图自动启停，空闲时仅手动开关追一轮。
 * 失败只改界面状态，绝不抛回出图路径。
 */
class ComfyLogMonitor(
    private val api: ComfyApi,
    private val settings: SettingsStore,
    private val engine: GenerationEngine,
) {
    private val progress = api.progressHub()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val buffer = ComfyLogBuffer()
    private var snap = LogListenSnapshot()
    private var queuePoll: Job? = null
    private var started = false

    private val _ui = MutableStateFlow(LogUiState())
    val ui: StateFlow<LogUiState> = _ui

    fun start() {
        if (started) return
        started = true
        progress.logSink = { entries ->
            buffer.append(entries)
            publishText()
        }
        progress.queueSink = { n ->
            scope.launch { apply(LogListenEvent.Queue(n)) }
        }
        progress.socketOpenSink = {
            scope.launch { resubscribeIfNeeded() }
        }
        scope.launch {
            engine.snapshot.collect { jobs ->
                val active = ownJobGenerating(jobs.map { it.phase })
                apply(LogListenEvent.OwnGenerating(active))
            }
        }
    }

    fun setManual(on: Boolean) {
        scope.launch {
            apply(if (on) LogListenEvent.UserOn else LogListenEvent.UserOff)
        }
    }

    fun clearLogs() {
        buffer.clear()
        publishText()
    }

    fun currentText(): String = buffer.text()

    private suspend fun apply(event: LogListenEvent) {
        mutex.withLock {
            val step = reduceLogListen(snap, event)
            snap = step.next
            publishStatus()
            when (step.cmd) {
                LogListenCmd.START -> startListenLocked()
                LogListenCmd.STOP -> stopListenLocked()
                LogListenCmd.NONE -> Unit
            }
        }
    }

    private suspend fun startListenLocked() {
        progress.holdForLogs(true)
        try {
            val opened = progress.awaitOpen(WS_WAIT_MS)
            if (!opened) {
                // WS 没连上仍尝试拉历史；订阅等重连后再补。
            }
            val raw = api.fetchRawLogs()
            buffer.replace(parseRawLogs(raw))
            publishText()
            subscribe(true)
            refreshQueueLocked()
            startQueuePollLocked()
        } catch (e: ApiException) {
            if (isUnsupported(e)) {
                markUnsupportedLocked()
            }
            // 网络失败：保持开关状态，界面仍显示当前监听文案；出图不受影响。
        } catch (_: Exception) {
        }
    }

    private suspend fun stopListenLocked() {
        queuePoll?.cancel()
        queuePoll = null
        try {
            subscribe(false)
        } catch (_: Exception) {
        }
        progress.holdForLogs(false)
    }

    private suspend fun resubscribeIfNeeded() {
        mutex.withLock {
            if (!snap.switchOn || snap.unsupported) return
            try {
                subscribe(true)
            } catch (e: ApiException) {
                if (isUnsupported(e)) markUnsupportedLocked()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun subscribe(enabled: Boolean) {
        val clientId = settings.comfyClientId()
        if (clientId.isBlank()) return
        api.subscribeLogs(clientId, enabled)
    }

    private suspend fun refreshQueueLocked() {
        val n = api.queueRemaining() ?: return
        val step = reduceLogListen(snap, LogListenEvent.Queue(n))
        snap = step.next
        publishStatus()
        if (step.cmd == LogListenCmd.STOP) stopListenLocked()
    }

    private fun startQueuePollLocked() {
        queuePoll?.cancel()
        queuePoll = scope.launch {
            while (true) {
                delay(QUEUE_POLL_MS)
                mutex.withLock {
                    if (!snap.switchOn) return@launch
                    refreshQueueLocked()
                }
            }
        }
    }

    private suspend fun markUnsupportedLocked() {
        val step = reduceLogListen(snap, LogListenEvent.MarkUnsupported)
        snap = step.next
        publishStatus()
        if (step.cmd == LogListenCmd.STOP || snap.switchOn.not()) {
            queuePoll?.cancel()
            queuePoll = null
            progress.holdForLogs(false)
            try {
                subscribe(false)
            } catch (_: Exception) {
            }
        }
    }

    private fun isUnsupported(e: ApiException): Boolean =
        e.code == 404 || e.code == 405 || e.code == 501

    private fun publishText() {
        val text = buffer.text()
        _ui.update { it.copy(text = text) }
    }

    private fun publishStatus() {
        _ui.update {
            it.copy(
                kind = snap.kind,
                switchOn = snap.switchOn,
                unsupported = snap.unsupported,
            )
        }
    }

    private companion object {
        const val WS_WAIT_MS = 6_000L
        const val QUEUE_POLL_MS = 1_500L
    }
}
