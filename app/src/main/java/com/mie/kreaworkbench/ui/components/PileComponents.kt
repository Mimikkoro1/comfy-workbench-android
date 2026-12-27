package com.mie.kreaworkbench.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.composables.icons.lucide.Cpu
import com.composables.icons.lucide.FolderOpen
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Sparkles
import com.mie.kreaworkbench.ui.theme.pileColors

val LocalPileSheet = staticCompositionLocalOf { Color.Unspecified }
val LocalPileSheetDeep = staticCompositionLocalOf { Color.Unspecified }

/** 叠页互相压住的高度，对齐预览 `.sh { margin-top: -22px }`。 */
val PileOverlap = 22.dp

/** 坞站压住末页的高度，对齐预览 `.dk { margin-top: -24px }`。 */
val PileDockOverlap = 24.dp

/** 生成页把生成键状态交给外壳坞站；离开生成页时清空。 */
class PileGenBridge {
    var generate by mutableStateOf<PileGenerateUi?>(null)
    var onGear by mutableStateOf<(() -> Unit)?>(null)
}

val LocalPileGenBridge = staticCompositionLocalOf { PileGenBridge() }

data class PileGenerateUi(
    val generating: Boolean,
    val label: String,
    val status: String,
    val fraction: Float,
    val enabled: Boolean,
    val dimmed: Boolean,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)?,
)

@Composable
fun PileHeader(
    title: String,
    badge: String? = null,
    actions: @Composable () -> Unit = {},
) {
    val ink = pileColors().ink
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 24.dp, end = 12.dp, top = 4.dp)
            .height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = ink,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        if (!badge.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text(
                    badge,
                    color = pileColors().page,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(ink)
                        .padding(horizontal = 12.dp, vertical = 3.dp),
                )
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        actions()
    }
}

/**
 * 叠页列：后一张卡片本体向上压住前一张 [overlap]，标签浮在上一张底部留白上。
 * [lastFill] 时末页撑满剩余高度，避免底部露出页底色。
 */
@Composable
fun PileDeck(
    modifier: Modifier = Modifier,
    firstTop: Dp = 38.dp,
    lastFill: Boolean = true,
    overlap: Dp = PileOverlap,
    scroll: Boolean = true,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(if (scroll) modifier.fillMaxSize() else modifier.fillMaxWidth()) {
        val viewport = maxHeight
        val deck: @Composable () -> Unit = {
            PileDeckLayout(
                firstTop = firstTop,
                overlap = overlap,
                minHeight = if (lastFill && scroll) viewport else 0.dp,
                lastFill = lastFill && scroll,
                content = content,
            )
        }
        if (scroll) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                deck()
            }
        } else {
            deck()
        }
    }
}

@Composable
private fun PileDeckLayout(
    firstTop: Dp,
    overlap: Dp,
    minHeight: Dp,
    lastFill: Boolean,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { clip = false },
    ) { measurables, constraints ->
        val overlapPx = overlap.roundToPx()
        val topPx = firstTop.roundToPx()
        val minH = minHeight.roundToPx()
        if (measurables.isEmpty()) {
            val h = if (lastFill) minH.coerceAtLeast(constraints.minHeight) else 0
            return@Layout layout(constraints.maxWidth, h) {}
        }
        val childConstraints = constraints.copy(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth, minHeight = 0)
        val measured = ArrayList<androidx.compose.ui.layout.Placeable>(measurables.size)
        var cursorY = topPx
        for (i in 0 until measurables.lastIndex) {
            if (i > 0) cursorY -= overlapPx
            val p = measurables[i].measure(childConstraints)
            measured.add(p)
            cursorY += p.height
        }
        val lastStartY = if (measurables.lastIndex > 0) cursorY - overlapPx else cursorY
        val remaining = if (lastFill) (minH - lastStartY).coerceAtLeast(0).coerceAtMost(childConstraints.maxHeight) else 0
        val lastPlaceable = measurables.last().measure(childConstraints.copy(minHeight = remaining))
        measured.add(lastPlaceable)
        val contentH = lastStartY + lastPlaceable.height
        val width = constraints.maxWidth
        val height = contentH.coerceAtLeast(if (lastFill) minH else 0)
        layout(width, height) {
            var y = topPx
            measured.forEachIndexed { i, placeable ->
                if (i > 0) y -= overlapPx
                placeable.place(0, y)
                y += placeable.height
            }
        }
    }
}

@Composable
fun PileSheet(
    tab: String,
    color: Color,
    tabOffset: Dp,
    modifier: Modifier = Modifier,
    deep: Color = color,
    fill: Boolean = false,
    bottomPad: Dp = 58.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ink = pileColors().ink
    CompositionLocalProvider(
        LocalPileSheet provides color,
        LocalPileSheetDeep provides deep,
        LocalOverPhoto provides false,
    ) {
        BoxWithConstraints(
            modifier
                .fillMaxWidth()
                .then(if (fill) Modifier.fillMaxHeight() else Modifier)
                .graphicsLayer { clip = false }
                .zIndex(1f),
        ) {
            val tabW = 132.dp
            val safe = 16.dp
            val maxX = (maxWidth - tabW - safe).coerceAtLeast(safe)
            val x = tabOffset.coerceIn(safe, maxX)
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (fill) Modifier.heightIn(min = minHeight) else Modifier)
                    .pileUpShadow(0.11f)
                    .shadow(10.dp, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), ambientColor = Color.Black.copy(alpha = 0.11f), spotColor = Color.Black.copy(alpha = 0.11f))
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(color)
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = bottomPad),
                content = content,
            )
            Box(
                Modifier
                    .offset(x = x, y = (-31).dp)
                    .width(tabW)
                    .height(32.dp),
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val path = Path().apply {
                        moveTo(0f, h)
                        cubicTo(14f / 132f * w, h, 12f / 132f * w, 0f, 28f / 132f * w, 0f)
                        lineTo(104f / 132f * w, 0f)
                        cubicTo(120f / 132f * w, 0f, 118f / 132f * w, h, w, h)
                        close()
                    }
                    drawPath(path, color)
                }
                Text(
                    tab,
                    color = ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp, start = 10.dp, end = 10.dp),
                )
            }
        }
    }
}

@Composable
fun PileFatSlider(
    title: String,
    value: Float,
    valueText: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    stacked: Boolean = false,
    onTitleClick: (() -> Unit)? = null,
) {
    val colors = pileColors()
    val fill = LocalPileSheetDeep.current.takeIf { it != Color.Unspecified } ?: colors.yellowDeep
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it != 0f } ?: 1f
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val shape = RoundedCornerShape(17.dp)
    fun emit(x: Float, width: Float) {
        if (!enabled || width <= 0f) return
        val p = (x / width).coerceIn(0f, 1f)
        onValueChange(valueRange.start + p * span)
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(if (stacked) 84.dp else 52.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .background(colors.glaze)
            .pointerInput(enabled, valueRange) {
                detectTapGestures { offset -> emit(offset.x, size.width.toFloat()) }
            }
            .pointerInput(enabled, valueRange) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    emit(change.position.x, size.width.toFloat())
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(fill),
        )
        if (stacked) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    valueText,
                    color = colors.ink,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 44.sp,
                )
            }
        } else {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                        .then(if (onTitleClick != null) Modifier.clickable(onClick = onTitleClick) else Modifier),
                )
                Text(
                    valueText,
                    color = colors.ink,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = (-0.4).sp,
                )
            }
        }
    }
}

@Composable
fun PileSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    val colors = pileColors()
    val sheet = LocalPileSheet.current.takeIf { it != Color.Unspecified } ?: colors.page
    val track = if (checked) colors.ink else Color.Transparent
    val thumb = if (checked) sheet else colors.ink
    Box(
        modifier
            .size(58.dp, 34.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .clip(RoundedCornerShape(17.dp))
            .background(track)
            .border(3.dp, colors.ink, RoundedCornerShape(17.dp))
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .semantics {
                role = Role.Switch
                if (contentDescription != null) this.contentDescription = contentDescription
            },
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 4.dp)
                .offset(x = if (checked) 24.dp else 0.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(thumb),
        )
    }
}

@Composable
fun PileChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pileColors()
    val sheet = LocalPileSheet.current.takeIf { it != Color.Unspecified } ?: colors.page
    Box(
        modifier
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(if (selected) colors.ink else colors.glaze)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) sheet else colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
fun PileSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(42.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = pileColors().ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        PileSwitch(checked, onCheckedChange)
    }
}

@Composable
fun PileOutlineButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pileColors()
    Box(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(3.dp, colors.ink, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = colors.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

/** 叠页小号粗描边胶囊，对齐预览 `.mini`：高 34、描边 2.5、字 14 加粗、透明底。 */
@Composable
fun PileMiniButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = pileColors()
    val shape = RoundedCornerShape(17.dp)
    Box(
        modifier
            .height(34.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .border(2.5.dp, colors.ink, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun PileBottomDock(
    tab: AppTab,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
    generate: PileGenerateUi? = null,
    onGear: (() -> Unit)? = null,
) {
    val colors = pileColors()
    val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    Column(
        modifier
            .fillMaxWidth()
            .pileUpShadow(0.18f)
            .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.18f))
            .clip(shape)
            .background(colors.dock)
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
    ) {
        if (generate != null) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PileGenerateButton(generate, Modifier.weight(1f))
                Box(
                    Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(Color(0x24FFFFFF))
                        .clickable(enabled = onGear != null, onClick = { onGear?.invoke() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Lucide.Settings,
                        contentDescription = androidx.compose.ui.res.stringResource(com.mie.kreaworkbench.R.string.more_settings),
                        tint = colors.dockFg,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            AppTab.entries.forEach { item ->
                val selected = tab == item
                val label = androidx.compose.ui.res.stringResource(item.labelRes)
                val press = remember { MutableInteractionSource() }
                Row(
                    Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (selected) colors.dockFg else Color.Transparent)
                        .clickable(interactionSource = press, indication = null) { onSelect(item) }
                        .padding(horizontal = 16.dp)
                        .semantics { contentDescription = label },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        pileTabIcon(item),
                        contentDescription = null,
                        tint = if (selected) colors.dock else colors.dockFg,
                        modifier = Modifier.size(22.dp),
                    )
                    if (selected) {
                        Spacer(Modifier.width(8.dp))
                        Text(label, color = colors.dock, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PileGenerateButton(ui: PileGenerateUi, modifier: Modifier = Modifier) {
    val colors = pileColors()
    val shape = RoundedCornerShape(31.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(62.dp)
            .alpha(if (ui.dimmed) 0.45f else 1f)
            .clip(shape)
            .background(colors.generate)
            .combinedClickable(
                enabled = ui.enabled,
                onClick = ui.onClick,
                onLongClick = ui.onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (ui.generating && ui.fraction > 0f) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .fillMaxWidth(ui.fraction.coerceIn(0f, 1f))
                    .background(colors.generateDeep),
            )
        }
        Text(
            if (ui.generating && ui.status.isNotBlank()) ui.status else ui.label,
            color = colors.generateFg,
            fontSize = if (ui.generating) 19.sp else 23.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun PublishPileGenerate(ui: PileGenerateUi?, onGear: (() -> Unit)? = null) {
    val bridge = LocalPileGenBridge.current
    SideEffect {
        bridge.generate = ui
        bridge.onGear = if (ui != null) onGear else null
    }
}

private fun pileTabIcon(tab: AppTab): ImageVector = when (tab) {
    AppTab.T2I -> Lucide.Sparkles
    AppTab.WORKFLOWS -> Lucide.FolderOpen
    AppTab.MODELS -> Lucide.Cpu
    AppTab.SETTINGS -> Lucide.Settings
}

/** 纸片顶沿向上的柔和投影，对齐预览 `drop-shadow(0 -5px 9px)`。 */
private fun Modifier.pileUpShadow(alpha: Float): Modifier = drawBehind {
    val shadowH = 10.dp.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = alpha)),
            startY = -shadowH,
            endY = 0f,
        ),
        topLeft = Offset(0f, -shadowH),
        size = Size(size.width, shadowH),
    )
}
