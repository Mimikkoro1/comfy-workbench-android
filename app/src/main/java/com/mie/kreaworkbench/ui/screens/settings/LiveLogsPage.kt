package com.mie.kreaworkbench.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mie.kreaworkbench.KreaApp
import com.mie.kreaworkbench.R
import com.mie.kreaworkbench.ui.components.CardGroup
import com.mie.kreaworkbench.ui.components.GlassCard
import com.mie.kreaworkbench.ui.components.GroupedItem
import com.mie.kreaworkbench.ui.components.ImmersiveInk
import com.mie.kreaworkbench.ui.components.ImmersiveInkMuted
import com.mie.kreaworkbench.data.settings.UserSettings
import com.mie.kreaworkbench.ui.components.LocalToaster
import com.mie.kreaworkbench.ui.components.glassSwitchColors
import com.mie.kreaworkbench.ui.components.notify
import com.mie.kreaworkbench.ui.components.rememberLocalNetworkGuard
import com.mie.kreaworkbench.ui.theme.solidSkin
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * r76：设置页「实时日志」。原文展示 ComfyUI 终端输出，不做进度条过滤。
 * 打开本页本身不拉日志；开关与自动监听由 [com.mie.kreaworkbench.data.comfy.ComfyLogMonitor] 管。
 */
@Composable
fun LiveLogsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as KreaApp
    val logs = app.container.logs
    val ui by logs.ui.collectAsState()
    val settings by app.container.settings.flow.collectAsState(initial = UserSettings())
    val toaster = LocalToaster.current
    val guard = rememberLocalNetworkGuard()
    val scroll = rememberScrollState()
    var stickToBottom by remember { mutableStateOf(true) }
    val copied = stringResource(R.string.copied)
    val status = liveLogsStatusLabel(ui.kind)

    LaunchedEffect(scroll) {
        snapshotFlow { Triple(scroll.isScrollInProgress, scroll.value, scroll.maxValue) }
            .distinctUntilChanged()
            .collect { (inProgress, value, max) ->
                // 只在用户拖动时改粘底；日志变长导致 max 变大时不要误判成「用户上滑」。
                if (inProgress) stickToBottom = max <= 0 || value >= max - 24
            }
    }
    LaunchedEffect(ui.text, stickToBottom) {
        if (stickToBottom) scroll.scrollTo(scroll.maxValue)
    }

    SettingsPageScaffold(title = stringResource(R.string.settings_live_logs), onBack = onBack) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp),
        ) {
            CardGroup {
                GroupedItem(
                    index = 0,
                    count = 1,
                    onClick = {
                        val next = !ui.switchOn
                        if (next) {
                            guard.ensure(settings.serverUrl, runEvenIfDenied = true) {
                                logs.setManual(true)
                            }
                        } else {
                            logs.setManual(false)
                        }
                    },
                    headline = { Text(stringResource(R.string.live_logs_listen)) },
                    supporting = { Text(status, color = ImmersiveInkMuted) },
                    trailing = {
                        Switch(
                            checked = ui.switchOn,
                            onCheckedChange = { on ->
                                if (on) {
                                    guard.ensure(settings.serverUrl, runEvenIfDenied = true) {
                                        logs.setManual(true)
                                    }
                                } else {
                                    logs.setManual(false)
                                }
                            },
                            enabled = !ui.unsupported,
                            colors = glassSwitchColors(),
                        )
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { logs.clearLogs() }) {
                    Text(stringResource(R.string.action_clear))
                }
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("comfy-logs", ui.text))
                        notify(toaster, context, copied)
                    },
                ) {
                    Text(stringResource(R.string.action_copy))
                }
            }
            GlassCard(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
                padding = 12.dp,
            ) {
                val ink = if (solidSkin()) MaterialTheme.colorScheme.onSurface else ImmersiveInk
                val muted = if (solidSkin()) MaterialTheme.colorScheme.onSurfaceVariant else ImmersiveInkMuted
                Text(
                    text = ui.text.ifBlank { stringResource(R.string.live_logs_empty) },
                    color = if (ui.text.isBlank()) muted else ink,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(scroll),
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    guard.Dialogs()
}
