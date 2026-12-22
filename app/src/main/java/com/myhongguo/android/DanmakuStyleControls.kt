package com.myhongguo.android

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myhongguo.android.danmaku.DanmakuPrefs
import kotlin.math.roundToInt

@Composable
internal fun DanmakuCoveragePicker(
    selected: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val labels = DanmakuPrefs.COVERAGE_LABELS
    val safeSelected = selected.coerceIn(0, labels.lastIndex)
    val valueText = if (labels[safeSelected] == "全屏") "全屏" else "${labels[safeSelected]} 屏"
    val accent = Orange

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "屏幕占比",
                color = Color.White.copy(alpha = .78f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = valueText,
                color = if (enabled) DanmakuAccentGlow else Color.White.copy(alpha = .45f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            labels.forEachIndexed { index, text ->
                val active = index == safeSelected
                val fillFraction = CoverageVisualFractions.getOrElse(index) { 0.34f }
                val cardBg = if (active) accent.copy(alpha = .16f) else Color.White.copy(alpha = .06f)
                val cardBorder = if (active) accent.copy(alpha = .85f) else Color.White.copy(alpha = .09f)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cardBg)
                        .border(if (active) 1.2.dp else 1.dp, cardBorder, RoundedCornerShape(10.dp))
                        .selectable(selected = active, enabled = enabled, role = Role.RadioButton) { onSelect(index) }
                        .testTag("player_danmaku_choice_屏幕占比_$index")
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // 16:9 迷你屏幕示意图
                    Canvas(modifier = Modifier.size(width = 28.dp, height = 17.dp)) {
                        val r = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        drawRoundRect(
                            color = Color.White.copy(alpha = if (active) .10f else .06f),
                            cornerRadius = r,
                        )
                        val bandHeight = (size.height * fillFraction).coerceAtLeast(3.5.dp.toPx())
                        drawRoundRect(
                            brush = if (active) {
                                Brush.horizontalGradient(listOf(accent, DanmakuAccentGlow))
                            } else {
                                SolidColor(Color.White.copy(alpha = .28f))
                            },
                            size = Size(size.width, bandHeight),
                            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                        )
                        // 迷你弹幕线条点缀
                        val lineColor = Color.White.copy(alpha = if (active) .85f else .42f)
                        val stroke = 1.2.dp.toPx()
                        val y1 = (bandHeight * 0.45f).coerceAtLeast(2.dp.toPx())
                        drawLine(lineColor, Offset(3.dp.toPx(), y1), Offset(size.width * .56f, y1), stroke)
                        if (fillFraction >= 0.42f) {
                            val y2 = bandHeight * 0.78f
                            drawLine(lineColor, Offset(size.width * .32f, y2), Offset(size.width - 3.dp.toPx(), y2), stroke)
                        }
                        drawRoundRect(
                            color = if (active) accent.copy(alpha = .65f) else Color.White.copy(alpha = .22f),
                            cornerRadius = r,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.8.dp.toPx()),
                        )
                    }
                    Text(
                        text = text,
                        color = if (active) Color.White else Color.White.copy(alpha = .68f),
                        fontSize = 10.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** 方案 1 风格的紧凑步进滑块：支持手指平滑拖动、点按直达档位，并保留每个档位的测试标签。 */
@Composable
internal fun DanmakuSliderRow(
    label: String, labels: List<String>, selected: Int, enabled: Boolean, onSelect: (Int) -> Unit,
) {
    val count = labels.size.coerceAtLeast(2)
    val safeSelected = selected.coerceIn(0, count - 1)
    val lastIndex = count - 1
    var dragging by remember(label) { mutableStateOf(false) }
    var dragFraction by remember(label) { mutableFloatStateOf(safeSelected.toFloat() / lastIndex) }
    var lastEmitted by remember(label) { mutableIntStateOf(safeSelected) }
    val latestOnSelect by rememberUpdatedState(onSelect)
    val accent = Orange

    val targetFraction = if (dragging) dragFraction else safeSelected.toFloat() / lastIndex
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (dragging) tween(0) else spring(dampingRatio = .82f, stiffness = Spring.StiffnessMediumLow),
        label = "danmaku_slider_$label",
    )

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = Color.White.copy(alpha = .86f),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            Text(
                text = labels[safeSelected],
                color = if (enabled) DanmakuAccentGlow else Color.White.copy(alpha = .45f),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
            contentAlignment = Alignment.Center,
        ) {
            val density = LocalDensity.current
            val thumbInsetPx = with(density) { 8.dp.toPx() }
            val totalWidthPx = with(density) { maxWidth.toPx() }
            val trackWidthPx = (totalWidthPx - thumbInsetPx * 2f).coerceAtLeast(1f)

            val dragModifier = if (enabled) {
                Modifier.pointerInput(count, trackWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            val f = ((offset.x - thumbInsetPx) / trackWidthPx).coerceIn(0f, 1f)
                            dragFraction = f
                            val idx = (f * lastIndex).roundToInt().coerceIn(0, lastIndex)
                            lastEmitted = idx
                            latestOnSelect(idx)
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val f = ((change.position.x - thumbInsetPx) / trackWidthPx).coerceIn(0f, 1f)
                            dragFraction = f
                            val idx = (f * lastIndex).roundToInt().coerceIn(0, lastIndex)
                            if (idx != lastEmitted) {
                                lastEmitted = idx
                                latestOnSelect(idx)
                            }
                        },
                    )
                }
            } else {
                Modifier
            }

            Box(Modifier.fillMaxSize().then(dragModifier), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    drawDanmakuSliderTrack(thumbInsetPx, animatedFraction, count, lastIndex, dragging, accent)
                }

                // 等宽档位点按区（保证单点直达与自动化测试标签兼容）
                Row(Modifier.fillMaxSize().selectableGroup()) {
                    labels.forEachIndexed { index, optionText ->
                        val isSelected = index == safeSelected
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("player_danmaku_choice_${label}_$index")
                                .selectable(
                                    selected = isSelected,
                                    enabled = enabled,
                                    role = Role.RadioButton,
                                ) {
                                    lastEmitted = index
                                    onSelect(index)
                                }
                                .semantics { contentDescription = "$label $optionText" },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DanmakuInlineSegment(
    label: String,
    labels: List<String>,
    selected: Int,
    enabled: Boolean,
    previewEffect: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val safeSelected = selected.coerceIn(0, labels.lastIndex)
    val indicator = rememberTabIndicator()

    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = label,
            color = Color.White.copy(alpha = .72f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = .065f))
                .border(1.dp, Color.White.copy(alpha = .09f), RoundedCornerShape(10.dp))
                .padding(3.dp)
                .slidingPill(indicator, safeSelected, Orange.copy(alpha = .90f), 7.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            labels.forEachIndexed { index, text ->
                val active = index == safeSelected
                val textColor by animatedTabColor(
                    selected = active,
                    on = Color.White,
                    off = Color.White.copy(alpha = .70f),
                )
                val effectShadow = when {
                    !previewEffect -> null
                    index == DanmakuPrefs.EFFECT_STROKE -> Shadow(
                        color = Color.Black.copy(alpha = .95f),
                        offset = Offset(0f, 0f),
                        blurRadius = 3f,
                    )
                    index == DanmakuPrefs.EFFECT_SHADOW -> Shadow(
                        color = Color.Black.copy(alpha = .85f),
                        offset = Offset(1.5f, 2f),
                        blurRadius = 5f,
                    )
                    else -> null
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .tabAnchor(indicator, index)
                        .clip(RoundedCornerShape(7.dp))
                        .testTag("player_danmaku_choice_${label}_$index")
                        .selectable(selected = active, enabled = enabled, role = Role.RadioButton) { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = text,
                        style = TextStyle(
                            color = textColor,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            shadow = effectShadow,
                        ),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * 弹幕滑杆轨道绘制：背景槽、橙色进度、离散档位点与拇指光晕。
 * 独立成 DrawScope 扩展，避免 DanmakuSliderRow 过长并便于单点调整视觉。
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDanmakuSliderTrack(
    thumbInsetPx: Float,
    progress: Float,
    count: Int,
    lastIndex: Int,
    dragging: Boolean,
    accent: androidx.compose.ui.graphics.Color,
) {
                val cy = size.height / 2f
                val startX = thumbInsetPx
                val endX = (size.width - thumbInsetPx).coerceAtLeast(startX + 1f)
                val span = endX - startX
                val trackH = 4.dp.toPx()
                val trackRadius = CornerRadius(trackH / 2f, trackH / 2f)

                // 背景槽
                drawRoundRect(
                    color = Color.White.copy(alpha = .14f),
                    topLeft = Offset(startX, cy - trackH / 2f),
                    size = Size(span, trackH),
                    cornerRadius = trackRadius,
                )

                // 橙色高亮进度条
                val activeX = startX + span * progress.coerceIn(0f, 1f)
                val activeW = (activeX - startX).coerceAtLeast(0f)
                if (activeW > 0.5f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(accent, DanmakuAccentGlow),
                            startX = startX,
                            endX = endX,
                        ),
                        topLeft = Offset(startX, cy - trackH / 2f),
                        size = Size(activeW, trackH),
                        cornerRadius = trackRadius,
                    )
                }

                // 离散档位刻度点
                val tickRadius = 1.6.dp.toPx()
                for (i in 0 until count) {
                    val tx = startX + span * (i.toFloat() / lastIndex)
                    val passed = tx <= activeX + 0.5f
                    drawCircle(
                        color = if (passed) Color.White.copy(alpha = .55f) else Color.White.copy(alpha = .24f),
                        radius = tickRadius,
                        center = Offset(tx, cy),
                    )
                }

                // 柔和光晕 + 白色圆润拇指
                drawCircle(
                    color = accent.copy(alpha = if (dragging) .34f else .22f),
                    radius = (if (dragging) 12.5.dp else 11.dp).toPx(),
                    center = Offset(activeX, cy),
                )
                drawCircle(
                    color = Color.White,
                    radius = (if (dragging) 7.5.dp else 6.8.dp).toPx(),
                    center = Offset(activeX, cy),
                )
                drawCircle(
                    color = accent.copy(alpha = .92f),
                    radius = 2.2.dp.toPx(),
                    center = Offset(activeX, cy),
                )
}
