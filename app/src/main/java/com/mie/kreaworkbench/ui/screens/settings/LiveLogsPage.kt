package com.mie.kreaworkbench.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mie.kreaworkbench.KreaApp
import com.mie.kreaworkbench.R
import com.mie.kreaworkbench.data.comfy.FormattedLogLine
import com.mie.kreaworkbench.data.comfy.LogLineKind
import com.mie.kreaworkbench.data.comfy.formatLogsForMobile
import com.mie.kreaworkbench.data.settings.UserSettings
import com.mie.kreaworkbench.ui.components.CardGroup
import com.mie.kreaworkbench.ui.components.GroupedItem
import com.mie.kreaworkbench.ui.components.ImmersiveInkMuted
import com.mie.kreaworkbench.ui.components.LocalToaster
import com.mie.kreaworkbench.ui.components.glassSwitchColors
import com.mie.kreaworkbench.ui.components.notify
import com.mie.kreaworkbench.ui.components.rememberLocalNetworkGuard
import com.mie.kreaworkbench.ui.theme.cardBorder
import com.mie.kreaworkbench.ui.theme.solidSkin
import kotlinx.coroutines.flow.distinctUntilChanged

private data class LogTerminalPalette(
    val bg: Color,
    val headerBg: Color,
    val border: Color,
    val divider: Color,
    val chipBg: Color,
    val chipBorder: Color,
    val normal: Color,
    val muted: Color,
    val progress: Color,
    val progressBg: Color,
    val success: Color,
    val warn: Color,
    val error: Color,
)

@Composable
private fun rememberLogPalette(): LogTerminalPalette {
    if (!solidSkin()) {
        return LogTerminalPalette(
            bg = Color(0xD60B0E14),
            headerBg = Color(0xE6131822),
            border = Color(0x28FFFFFF),
            divider = Color(0x16FFFFFF),
            chipBg = Color(0x1FFFFFFF),
            chipBorder = Color(0x33FFFFFF),
            normal = Color(0xFFE5E7EB),
            muted = Color(0xFF94A3B8),
            progress = Color(0xFF38BDF8),
            progressBg = Color(0x1E38BDF8),
            success = Color(0xFF4ADE80),
            warn = Color(0xFFFBBF24),
            error = Color(0xFFF87171),
        )
    }
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    return if (isDark) {
        LogTerminalPalette(
            bg = scheme.surfaceContainerLow,
            headerBg = scheme.surfaceContainer,
            border = cardBorder(),
            divider = scheme.outlineVariant.copy(alpha = 0.30f),
            chipBg = scheme.surfaceContainerHigh,
            chipBorder = scheme.outlineVariant.copy(alpha = 0.55f),
            normal = scheme.onSurface,
            muted = scheme.onSurfaceVariant,
            progress = Color(0xFF38BDF8),
            progressBg = Color(0x1E38BDF8),
            success = Color(0xFF4ADE80),
            warn = Color(0xFFFBBF24),
            error = Color(0xFFF87171),
        )
    } else {
        LogTerminalPalette(
            bg = scheme.surfaceContainerLowest,
            headerBg = scheme.surfaceContainerLow,
            border = cardBorder(),
            divider = scheme.outlineVariant.copy(alpha = 0.35f),
            chipBg = scheme.surfaceContainer,
            chipBorder = scheme.outlineVariant.copy(alpha = 0.60f),
            normal = scheme.onSurface,
            muted = scheme.onSurfaceVariant,
            progress = Color(0xFF0284C7),
            progressBg = Color(0x160284C7),
            success = Color(0xFF15803D),
            warn = Color(0xFFB45309),
            error = Color(0xFFDC2626),
        )
    }
}

/**
 * r76：设置页「实时日志」。
 * 手机竖屏下做深黑微透终端底色、去 ANSI 色码、tqdm 进度行原地刷新与语义配色。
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
    val formattedLines = remember(ui.text) { formatLogsForMobile(ui.text) }
    val isLive = ui.switchOn

    LaunchedEffect(scroll) {
        snapshotFlow { Triple(scroll.isScrollInProgress, scroll.value, scroll.maxValue) }
            .distinctUntilChanged()
            .collect { (inProgress, value, max) ->
                if (inProgress) stickToBottom = max <= 0 || value >= max - 24
            }
    }
    LaunchedEffect(formattedLines, stickToBottom) {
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
            Spacer(Modifier.height(10.dp))

            val palette = rememberLogPalette()
            val containerShape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(containerShape)
                    .background(palette.bg)
                    .border(1.dp, palette.border, containerShape),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.headerBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isLive) palette.success else palette.muted),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (formattedLines.isEmpty()) "ComfyUI" else "ComfyUI · ${formattedLines.size} 行",
                            color = palette.muted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TerminalActionChip(
                            label = stringResource(R.string.action_clear),
                            palette = palette,
                            onClick = { logs.clearLogs() },
                        )
                        TerminalActionChip(
                            label = stringResource(R.string.action_copy),
                            palette = palette,
                            onClick = {
                                val cleanText = formattedLines.joinToString("\n") { it.text }
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("comfy-logs", cleanText))
                                notify(toaster, context, copied)
                            },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (formattedLines.isEmpty()) {
                        Text(
                            text = stringResource(R.string.live_logs_empty),
                            color = palette.muted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scroll),
                        ) {
                            formattedLines.forEachIndexed { idx, line ->
                                if (idx > 0) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(0.5.dp)
                                            .background(palette.divider),
                                    )
                                }
                                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    FormattedLogRow(line, palette)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    guard.Dialogs()
}

@Composable
private fun TerminalActionChip(label: String, palette: LogTerminalPalette, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(palette.chipBg)
            .border(0.8.dp, palette.chipBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = palette.normal,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun FormattedLogRow(line: FormattedLogLine, palette: LogTerminalPalette) {
    when (line.kind) {
        LogLineKind.PROGRESS -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.progressBg)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Text(
                    text = line.text,
                    color = palette.progress,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 14.sp,
                )
            }
        }
        LogLineKind.SUCCESS -> {
            Text(
                text = line.text,
                color = palette.success,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 14.sp,
            )
        }
        LogLineKind.ERROR -> {
            Text(
                text = line.text,
                color = palette.error,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 14.sp,
            )
        }
        LogLineKind.WARN -> {
            Text(
                text = line.text,
                color = palette.warn,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 14.sp,
            )
        }
        LogLineKind.INFO, LogLineKind.NORMAL -> {
            Text(
                text = line.text,
                color = palette.normal,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 14.sp,
            )
        }
    }
}