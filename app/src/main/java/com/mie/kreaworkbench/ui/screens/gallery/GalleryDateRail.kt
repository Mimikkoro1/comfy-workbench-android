package com.mie.kreaworkbench.ui.screens.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mie.kreaworkbench.R
import com.mie.kreaworkbench.ui.components.ImmersiveGlassFallback
import com.mie.kreaworkbench.ui.components.ImmersiveInk
import com.mie.kreaworkbench.ui.components.ImmersiveInkMuted
import com.mie.kreaworkbench.ui.motion.buzz
import com.mie.kreaworkbench.ui.theme.LocalIsDark
import com.mie.kreaworkbench.ui.theme.isClassic
import com.mie.kreaworkbench.ui.theme.isPile
import com.mie.kreaworkbench.ui.theme.pileColors
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** 每组标题的 item 索引。第 0 组为 0，第 k 组 = 前 k 组的 `1 + ceil(size / columns)` 之和。 */
fun galleryGroupHeaderIndices(groupSizes: List<Int>, columns: Int = 3): List<Int> {
    if (groupSizes.isEmpty()) return emptyList()
    val cols = columns.coerceAtLeast(1)
    val out = ArrayList<Int>(groupSizes.size)
    var acc = 0
    for (size in groupSizes) {
        out.add(acc)
        val rows = if (size <= 0) 0 else (size + cols - 1) / cols
        acc += 1 + rows
    }
    return out
}

/** 由当前首个可见 item 索引反查所属组；小于 0 按 0，超过最后一组按最后一组。 */
fun galleryGroupOfItem(itemIndex: Int, headerIndices: List<Int>): Int {
    if (headerIndices.isEmpty()) return 0
    if (itemIndex <= 0) return 0
    var group = 0
    for (i in headerIndices.indices) {
        if (itemIndex >= headerIndices[i]) group = i else break
    }
    return group.coerceIn(0, headerIndices.lastIndex)
}

/** 纵向比例 → 组索引。fraction 先夹到 0..1。 */
fun galleryRailGroupAt(fraction: Float, groupCount: Int): Int {
    if (groupCount <= 0) return 0
    val f = fraction.coerceIn(0f, 1f)
    return (f * groupCount).toInt().coerceIn(0, groupCount - 1)
}

fun galleryRailDotCount(groupCount: Int, maxDots: Int = 18): Int {
    if (groupCount <= 0) return 0
    return groupCount.coerceAtMost(maxDots.coerceAtLeast(1))
}

/** 当前组按比例映射到哪个圆点；组数等于圆点数时就是组本身。 */
fun galleryRailDotForGroup(group: Int, groupCount: Int, dotCount: Int): Int {
    if (dotCount <= 0) return 0
    if (groupCount <= 1 || dotCount == 1) return 0
    val g = group.coerceIn(0, groupCount - 1)
    val mapped = (g.toLong() * (dotCount - 1) + (groupCount - 1) / 2) / (groupCount - 1)
    return mapped.toInt().coerceIn(0, dotCount - 1)
}

/** 悬浮卡片显示哪几组。靠近首尾时窗口贴边，不留空行。 */
fun galleryRailWindow(current: Int, groupCount: Int, maxRows: Int = 9): IntRange {
    if (groupCount <= 0) return IntRange.EMPTY
    val rows = maxRows.coerceAtLeast(1)
    if (groupCount <= rows) return 0 until groupCount
    val c = current.coerceIn(0, groupCount - 1)
    var start = c - rows / 2
    var end = start + rows - 1
    if (start < 0) {
        start = 0
        end = rows - 1
    }
    if (end > groupCount - 1) {
        end = groupCount - 1
        start = end - rows + 1
    }
    return start..end
}

private data class RailSkin(
    val dot: Color,
    val dotOn: Color,
    val cardBg: Color,
    val cardInk: Color,
    val cardOnBg: Color,
    val cardOnInk: Color,
)

@Composable
private fun railSkin(): RailSkin = when {
    isPile() -> {
        val p = pileColors()
        val dark = LocalIsDark.current
        RailSkin(
            dot = p.ink.copy(alpha = 0.35f),
            dotOn = if (dark) p.sky else p.skyDeep,
            cardBg = p.page,
            cardInk = p.ink,
            cardOnBg = p.sky.copy(alpha = 0.45f),
            cardOnInk = p.ink,
        )
    }
    isClassic() -> {
        val s = MaterialTheme.colorScheme
        RailSkin(
            dot = s.onSurfaceVariant.copy(alpha = 0.55f),
            dotOn = s.primary,
            cardBg = s.surfaceContainerHigh,
            cardInk = s.onSurface,
            cardOnBg = s.primary.copy(alpha = 0.16f),
            cardOnInk = s.primary,
        )
    }
    else -> RailSkin(
        dot = ImmersiveInkMuted,
        dotOn = ImmersiveInk,
        cardBg = ImmersiveGlassFallback,
        cardInk = ImmersiveInk,
        cardOnBg = ImmersiveInk.copy(alpha = 0.16f),
        cardOnInk = ImmersiveInk,
    )
}

@Composable
fun GalleryDateRail(
    labels: List<String>,
    counts: List<Int>,
    listState: LazyListState,
    headerIndices: List<Int>,
    modifier: Modifier = Modifier,
) {
    val groupCount = labels.size
    if (groupCount <= 1) return

    val skin = railSkin()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val railLabel = stringResource(R.string.gallery_date_rail)
    val headersNow = rememberUpdatedState(headerIndices)
    val countNow = rememberUpdatedState(groupCount)

    var expanded by remember { mutableStateOf(false) }
    var hitGroup by remember { mutableIntStateOf(0) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    var railHeightPx by remember { mutableIntStateOf(0) }

    val visibleGroup = galleryGroupOfItem(listState.firstVisibleItemIndex, headerIndices)
    val activeGroup = if (expanded) hitGroup.coerceIn(0, groupCount - 1) else visibleGroup.coerceIn(0, groupCount - 1)
    val dotCount = galleryRailDotCount(groupCount)
    val activeDot = galleryRailDotForGroup(activeGroup, groupCount, dotCount)
    val window = galleryRailWindow(activeGroup, groupCount)

    fun jumpTo(group: Int) {
        val idx = headersNow.value.getOrNull(group) ?: return
        scope.launch { listState.scrollToItem(idx) }
    }

    LaunchedEffect(groupCount) {
        if (hitGroup > groupCount - 1) hitGroup = (groupCount - 1).coerceAtLeast(0)
        if (groupCount <= 1) expanded = false
    }

    Box(modifier.fillMaxSize()) {
        if (expanded) {
            val rowH = 32.dp
            val cardH = rowH * window.count().coerceAtLeast(1)
            val cardHPx = with(density) { cardH.toPx() }
            val maxTop = (railHeightPx - cardHPx).coerceAtLeast(0f)
            val topPx = (fingerY - cardHPx / 2f).coerceIn(0f, maxTop)
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 44.dp)
                    .offset { IntOffset(0, topPx.roundToInt()) }
                    .widthIn(min = 132.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(skin.cardBg)
                    .padding(vertical = 4.dp, horizontal = 4.dp),
            ) {
                for (i in window) {
                    val on = i == activeGroup
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(rowH)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (on) skin.cardOnBg else Color.Transparent)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            labels.getOrElse(i) { "" },
                            color = if (on) skin.cardOnInk else skin.cardInk,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 13.sp,
                            maxLines = 1,
                        )
                        Text(
                            stringResource(R.string.gallery_date_count, counts.getOrElse(i) { 0 }),
                            color = if (on) skin.cardOnInk else skin.cardInk.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        }

        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp, top = 10.dp, bottom = 10.dp)
                .width(32.dp)
                .fillMaxHeight()
                .onSizeChanged { railHeightPx = it.height }
                .semantics { contentDescription = railLabel }
                .pointerInput(groupCount) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val height = size.height.toFloat().coerceAtLeast(1f)
                        fun groupAt(y: Float) = galleryRailGroupAt(y / height, countNow.value)

                        var current = groupAt(down.position.y)
                        expanded = true
                        hitGroup = current
                        fingerY = down.position.y
                        jumpTo(current)
                        var lastBuzz = current
                        haptic.buzz(HapticFeedbackType.SegmentTick)

                        var dragging = false
                        var giveToBack = false
                        val origin = down.position
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break
                                if (change.changedToUp() || !change.pressed) {
                                    if (!giveToBack) change.consume()
                                    break
                                }
                                val dx = change.position.x - origin.x
                                val dy = change.position.y - origin.y
                                if (!dragging && !giveToBack) {
                                    if (abs(dx) > slop && abs(dx) >= abs(dy)) {
                                        giveToBack = true
                                        expanded = false
                                        continue
                                    }
                                    if (abs(dy) > slop) dragging = true
                                }
                                if (giveToBack) continue
                                fingerY = change.position.y
                                if (dragging) change.consume()
                                val next = groupAt(change.position.y)
                                if (next != current) {
                                    current = next
                                    hitGroup = next
                                    jumpTo(next)
                                    if (next != lastBuzz) {
                                        haptic.buzz(HapticFeedbackType.SegmentTick)
                                        lastBuzz = next
                                    }
                                }
                            }
                        } finally {
                            expanded = false
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.fillMaxHeight().width(32.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                repeat(dotCount) { i ->
                    val on = i == activeDot
                    Box(
                        Modifier
                            .size(if (on) 7.dp else 4.dp)
                            .clip(CircleShape)
                            .background(if (on) skin.dotOn else skin.dot),
                    )
                }
            }
        }
    }
}
