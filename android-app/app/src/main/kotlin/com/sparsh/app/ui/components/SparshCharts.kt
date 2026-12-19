package com.sparsh.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.rememberReducedMotion
import com.sparsh.app.ui.common.tactilePressScale
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.RombergResult
import com.sparsh.dsp.model.TrendPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class DialOrbitNode(
    val id: String,
    val label: String,
    val valueText: String,
    val icon: ImageVector,
    val tint: Color,
    val angleDeg: Float,
    val selected: Boolean = false,
    val onClick: () -> Unit = {}
)

/**
 * Showstopper circular precision dial gauge inspired by the signature blue hero dial
 * in our reference suite: concentric translucent tracks, 60 radial calibration ticks,
 * glowing smooth arc sweep, centered hero readout, and orbiting circular action nodes.
 */
@Composable
fun ClinicalRadialDialGauge(
    heroValue: String,
    heroUnit: String,
    heroLabel: String,
    progress: Float,
    nodes: List<DialOrbitNode>,
    accentColor: Color = Color(0xFF7CE8FF),
    dialSize: Dp = 228.dp,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val animProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(
            durationMillis = if (reducedMotion) 1 else 720,
            easing = MotionTokens.EaseOut
        ),
        label = "radial_dial_sweep"
    )

    val density = LocalDensity.current

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(dialSize + 36.dp)
    ) {
        Canvas(modifier = Modifier.size(dialSize)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val outerR = w * 0.48f
            val arcR = w * 0.415f
            val innerR = w * 0.33f

            // Subtle translucent atmospheric glow ring
            drawCircle(
                color = Color(0x14FFFFFF),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawCircle(
                color = Color(0x1FFFFFFF),
                radius = arcR,
                center = Offset(cx, cy),
                style = Stroke(width = 14.dp.toPx())
            )
            drawCircle(
                color = Color(0x14FFFFFF),
                radius = innerR,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color(0x28FFFFFF),
                radius = innerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )

            // 60 radial precision calibration ticks
            val tickOuter = w * 0.37f
            val tickMinor = w * 0.352f
            val tickMajor = w * 0.34f
            for (i in 0 until 60) {
                val rad = (i * 6.0 - 90.0) * PI / 180.0
                val isMajor = i % 5 == 0
                val rIn = if (isMajor) tickMajor else tickMinor
                val active = (i / 60f) <= animProgress
                drawLine(
                    color = if (active) Color(0xDDFFFFFF) else Color(0x38FFFFFF),
                    start = Offset(cx + (rIn * cos(rad)).toFloat(), cy + (rIn * sin(rad)).toFloat()),
                    end = Offset(cx + (tickOuter * cos(rad)).toFloat(), cy + (tickOuter * sin(rad)).toFloat()),
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Sweeping active precision arc
            if (animProgress > 0.005f) {
                val arcTopLeft = Offset(cx - arcR, cy - arcR)
                val arcSz = Size(arcR * 2f, arcR * 2f)
                drawArc(
                    brush = Brush.sweepGradient(
                        0f to Color(0xFF93C5FD),
                        0.45f to accentColor,
                        1f to Color.White
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * animProgress,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSz,
                    style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                )

                // Crisp white terminal indicator knob at arc head
                val endRad = (-90.0 + 360.0 * animProgress) * PI / 180.0
                val head = Offset(cx + (arcR * cos(endRad)).toFloat(), cy + (arcR * sin(endRad)).toFloat())
                drawCircle(color = accentColor.copy(alpha = 0.45f), radius = 10.dp.toPx(), center = head)
                drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = head)
            }
        }

        // Centered hero readout
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = heroLabel.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.0.sp
                ),
                color = Color(0xCCFFFFFF)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = heroValue,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 36.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.0).sp
                ),
                color = Color.White
            )
            Text(
                text = heroUnit,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = Color(0xFFD9E8FF),
                textAlign = TextAlign.Center
            )
        }

        // Orbiting interactive nodes positioned cleanly around the perimeter
        val orbitRadiusPx = with(density) { (dialSize * 0.47f).toPx() }
        nodes.forEach { node ->
            val rad = (node.angleDeg - 90f) * PI / 180.0
            val dx = (orbitRadiusPx * cos(rad)).roundToInt()
            val dy = (orbitRadiusPx * sin(rad)).roundToInt()
            val src = remember(node.id) { MutableInteractionSource() }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .offset { IntOffset(dx, dy) }
                    .tactilePressScale(src)
                    .clickable(interactionSource = src, indication = null, onClick = node.onClick)
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (node.selected) node.tint else Color.White,
                    shadowElevation = 5.dp,
                    border = BorderStroke(
                        width = if (node.selected) 2.5.dp else 2.dp,
                        color = if (node.selected) Color.White else Color(0xFFEAF2FF)
                    ),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = node.icon,
                            contentDescription = node.label,
                            tint = if (node.selected) Color.White else node.tint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Surface(
                    color = Color(0xD90E3A85),
                    shape = RoundedCornerShape(99.dp)
                ) {
                    Text(
                        text = node.valueText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

/**
 * Signature cobalt scatter/whisker 95% credible-interval chart (inspired by the bottom-left
 * screen of our reference suite). Supports tap-to-inspect individual visits.
 */
@Composable
fun WhiskerConfidenceChart(
    points: List<TrendPoint>,
    darkRoyalBackground: Boolean = true,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    var selectedIdx by remember(points.size) { mutableIntStateOf((points.size - 1).coerceAtLeast(0)) }
    val dateFmt = remember { SimpleDateFormat("dd MMM", Locale.US) }

    val containerBg = if (darkRoyalBackground) {
        Brush.verticalGradient(listOf(c.heroStart, c.heroMid, c.heroEnd))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFF6F9FF), Color(0xFFFFFFFF)))
    }
    val labelColor = if (darkRoyalBackground) Color(0xFFD9E8FF) else c.textSecondary
    val primaryLine = if (darkRoyalBackground) Color(0x99FFFFFF) else c.accent
    val gridColor = if (darkRoyalBackground) Color(0x28FFFFFF) else c.border
    val warnLine = if (darkRoyalBackground) Color(0xFFFCD34D) else c.amber
    val critLine = if (darkRoyalBackground) Color(0xFFFDA4AF) else c.coral

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(containerBg)
            .border(
                1.dp,
                if (darkRoyalBackground) Color(0x30FFFFFF) else c.border,
                RoundedCornerShape(20.dp)
            )
            .padding(14.dp)
    ) {
        val activePt = points.getOrNull(selectedIdx)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "95% CI THRESHOLD TREND",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.7.sp
                    ),
                    color = labelColor
                )
                Text(
                    text = activePt?.let {
                        String.format(
                            Locale.US,
                            "%.1f V-eqv*  [%.1f – %.1f]",
                            it.provisionalVeqv,
                            it.ci95LowVeqv,
                            it.ci95HighVeqv
                        )
                    } ?: "No visits recorded",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (darkRoyalBackground) Color.White else c.textPrimary
                )
            }
            activePt?.let {
                Surface(
                    color = if (darkRoyalBackground) Color(0x2BFFFFFF) else c.accentSoft,
                    shape = RoundedCornerShape(99.dp)
                ) {
                    Text(
                        text = dateFmt.format(Date(it.timestampMs)),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (darkRoyalBackground) Color.White else c.accent,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (points.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(136.dp)
            ) {
                Text(
                    text = "Complete a screening to plot longitudinal 95% CI whiskers.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = labelColor,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
            ) {
                val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                if (points.size == 1) {
                                    selectedIdx = 0
                                    return@detectTapGestures
                                }
                                val padX = 24.dp.toPx()
                                val usableW = (widthPx - 2 * padX).coerceAtLeast(1f)
                                val frac = ((offset.x - padX) / usableW).coerceIn(0f, 1f)
                                selectedIdx = (frac * (points.size - 1)).roundToInt()
                                    .coerceIn(0, points.lastIndex)
                            }
                        }
                ) {
                    val padX = 24.dp.toPx()
                    val padTop = 10.dp.toPx()
                    val padBot = 16.dp.toPx()
                    val plotW = (size.width - padX * 2f).coerceAtLeast(1f)
                    val plotH = (size.height - padTop - padBot).coerceAtLeast(1f)
                    val maxV = maxOf(36f, points.maxOf { it.ci95HighVeqv } + 4f)
                    fun xFor(idx: Int): Float =
                        if (points.size <= 1) size.width / 2f else padX + plotW * (idx.toFloat() / (points.size - 1))
                    fun yFor(v: Float): Float = padTop + plotH * (1f - (v / maxV).coerceIn(0f, 1f))

                    // Subtle vertical guide columns behind each visit
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    for (i in points.indices) {
                        val x = xFor(i)
                        drawLine(gridColor, Offset(x, padTop), Offset(x, size.height - padBot), strokeWidth = 1f)
                    }

                    // Clinical thresholds: 15 V-eqv* & 25 V-eqv*
                    drawLine(warnLine.copy(alpha = 0.65f), Offset(0f, yFor(15f)), Offset(size.width, yFor(15f)), strokeWidth = 1.4.dp.toPx(), pathEffect = dash)
                    drawLine(critLine.copy(alpha = 0.65f), Offset(0f, yFor(25f)), Offset(size.width, yFor(25f)), strokeWidth = 1.4.dp.toPx(), pathEffect = dash)

                    // Connecting baseline path
                    if (points.size > 1) {
                        val p = Path()
                        points.forEachIndexed { idx, pt ->
                            val x = xFor(idx)
                            val y = yFor(pt.provisionalVeqv)
                            if (idx == 0) p.moveTo(x, y) else p.lineTo(x, y)
                        }
                        drawPath(p, color = primaryLine, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                    }

                    // 95% CI whisker bars + glowing markers
                    points.forEachIndexed { idx, pt ->
                        val x = xFor(idx)
                        val yMean = yFor(pt.provisionalVeqv)
                        val yLo = yFor(pt.ci95LowVeqv)
                        val yHi = yFor(pt.ci95HighVeqv)
                        val isSel = idx == selectedIdx
                        val dotCol = when {
                            pt.provisionalVeqv >= 25f -> if (darkRoyalBackground) Color(0xFFFF8BA7) else c.coral
                            pt.provisionalVeqv >= 15f -> if (darkRoyalBackground) Color(0xFFFDE68A) else c.amber
                            else -> if (darkRoyalBackground) Color(0xFF6EE7B7) else c.emerald
                        }

                        drawLine(
                            color = if (isSel) Color.White else primaryLine.copy(alpha = 0.7f),
                            start = Offset(x, yHi),
                            end = Offset(x, yLo),
                            strokeWidth = if (isSel) 3.dp.toPx() else 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = if (isSel) Color.White else primaryLine.copy(alpha = 0.7f),
                            start = Offset(x - 4.dp.toPx(), yHi),
                            end = Offset(x + 4.dp.toPx(), yHi),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = if (isSel) Color.White else primaryLine.copy(alpha = 0.7f),
                            start = Offset(x - 4.dp.toPx(), yLo),
                            end = Offset(x + 4.dp.toPx(), yLo),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round
                        )

                        if (isSel) {
                            drawCircle(dotCol.copy(alpha = 0.35f), radius = 12.dp.toPx(), center = Offset(x, yMean))
                        }
                        drawCircle(Color.White, radius = (if (isSel) 7.5 else 5.5).dp.toPx(), center = Offset(x, yMean))
                        drawCircle(dotCol, radius = (if (isSel) 4.8 else 3.5).dp.toPx(), center = Offset(x, yMean))
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("15V* borderline", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = warnLine)
                Text("Tap a point to inspect CI", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = labelColor)
                Text("25V* elevated", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = critLine)
            }
        }
    }
}

data class VitalSparklineItem(
    val title: String,
    val subtitle: String,
    val valueText: String,
    val icon: ImageVector,
    val tint: Color,
    val softBg: Color,
    val series: List<Float>,
    val onClick: (() -> Unit)? = null
)

/**
 * Multi-metric vitals list with circular colored icon badges + crisp cubic Bezier sparklines
 * (inspired by the top-middle vitals summary screen in our reference suite).
 */
@Composable
fun VitalsSparklineCard(
    items: List<VitalSparklineItem>,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
        shadowElevation = 2.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            items.forEachIndexed { idx, item ->
                val src = remember(item.title) { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .let { m ->
                            if (item.onClick != null) {
                                m.tactilePressScale(src)
                                    .clickable(interactionSource = src, indication = null, onClick = item.onClick)
                            } else {
                                m
                            }
                        }
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(item.softBg)
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.title,
                            tint = item.tint,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                            color = c.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = item.valueText,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = item.tint
                        )
                        MiniBezierSparkline(
                            series = item.series,
                            strokeColor = item.tint,
                            modifier = Modifier
                                .width(64.dp)
                                .height(22.dp)
                        )
                    }
                }
                if (idx < items.lastIndex) {
                    HorizontalDivider(color = c.border.copy(alpha = 0.7f))
                }
            }
        }
    }
}

@Composable
private fun MiniBezierSparkline(
    series: List<Float>,
    strokeColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (series.size < 2) {
            drawLine(
                color = strokeColor.copy(alpha = 0.4f),
                start = Offset(0f, size.height * 0.5f),
                end = Offset(size.width, size.height * 0.5f),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
            return@Canvas
        }
        val minV = series.minOrNull() ?: 0f
        val maxV = series.maxOrNull() ?: 1f
        val span = (maxV - minV).coerceAtLeast(0.01f)
        fun pt(i: Int): Offset {
            val x = size.width * (i.toFloat() / (series.size - 1))
            val norm = ((series[i] - minV) / span).coerceIn(0f, 1f)
            val y = size.height * (0.85f - norm * 0.70f)
            return Offset(x, y)
        }
        val line = Path()
        val p0 = pt(0)
        line.moveTo(p0.x, p0.y)
        for (i in 1 until series.size) {
            val prev = pt(i - 1)
            val cur = pt(i)
            val midX = (prev.x + cur.x) / 2f
            line.cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
        }
        drawPath(
            line,
            color = strokeColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
        val end = pt(series.lastIndex)
        drawCircle(strokeColor, radius = 2.6.dp.toPx(), center = end)
    }
}

/**
 * Interactive schematic anatomical illustration showing where the phone corner rests
 * lightly on the big toe (hallux) vs. fingertip demo posture, with live pulsing wave rings.
 */
@Composable
fun InteractivePostureDiagram(
    site: ExamSite,
    posture: ExamPosture,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val reducedMotion = rememberReducedMotion()
    val pulse = if (!reducedMotion) {
        val inf = rememberInfiniteTransition(label = "posture_wave")
        val v by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "posture_ripple"
        )
        v
    } else {
        0.35f
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = c.surfaceAlt,
        border = BorderStroke(1.dp, c.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .size(width = 96.dp, height = 84.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .border(1.dp, c.border, RoundedCornerShape(12.dp))
            ) {
                val w = size.width
                val h = size.height
                val isLeft = site == ExamSite.HALLUX_LEFT
                val footX = if (isLeft) w * 0.44f else w * 0.36f
                val toeX = if (isLeft) w * 0.35f else w * 0.44f
                val toeY = h * 0.32f

                if (posture == ExamPosture.CORNER_TOUCH_DEMO) {
                    // Stylised fingertip arc
                    drawRoundRect(
                        color = Color(0xFFDCE7FA),
                        topLeft = Offset(w * 0.14f, h * 0.34f),
                        size = Size(w * 0.34f, h * 0.50f),
                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                    )
                    drawCircle(
                        color = Color(0xFF93B8F5),
                        radius = w * 0.08f,
                        center = Offset(w * 0.31f, h * 0.46f)
                    )
                } else {
                    // Stylized foot silhouette + 5 toes
                    val footPath = Path().apply {
                        moveTo(footX - w * 0.14f, h * 0.86f)
                        cubicTo(
                            footX - w * 0.17f, h * 0.62f,
                            footX - w * 0.13f, h * 0.44f,
                            footX, h * 0.42f
                        )
                        cubicTo(
                            footX + w * 0.16f, h * 0.42f,
                            footX + w * 0.19f, h * 0.65f,
                            footX + w * 0.12f, h * 0.86f
                        )
                        close()
                    }
                    drawPath(footPath, color = Color(0xFFDCE7FA))
                    // Big toe (Hallux) target
                    drawCircle(color = Color(0xFFBFD4FA), radius = 9.5.dp.toPx(), center = Offset(toeX, toeY))
                    // Other toes
                    val dir = if (isLeft) 1f else -1f
                    for (t in 1..4) {
                        val tx = toeX + dir * (t * 8.dp.toPx() * 0.82f)
                        val ty = toeY + t * 3.dp.toPx()
                        drawCircle(color = Color(0xFFDCE7FA), radius = (6.2f - t * 0.8f).dp.toPx(), center = Offset(tx, ty))
                    }
                }

                val target = if (posture == ExamPosture.CORNER_TOUCH_DEMO) {
                    Offset(w * 0.44f, h * 0.41f)
                } else {
                    Offset(toeX + (if (isLeft) -4.dp.toPx() else 4.dp.toPx()), toeY)
                }

                // Animated sensory ripple rings
                val r1 = (4f + pulse * 14f).dp.toPx()
                drawCircle(
                    color = c.accent.copy(alpha = (1f - pulse) * 0.6f),
                    radius = r1,
                    center = target,
                    style = Stroke(width = 1.6.dp.toPx())
                )
                drawCircle(color = c.emerald, radius = 3.5.dp.toPx(), center = target)

                // Stylized angled smartphone corner resting lightly on target
                val phonePath = Path().apply {
                    moveTo(target.x, target.y)
                    lineTo(target.x + 26.dp.toPx(), target.y - 18.dp.toPx())
                    lineTo(target.x + 38.dp.toPx(), target.y - 2.dp.toPx())
                    lineTo(target.x + 12.dp.toPx(), target.y + 16.dp.toPx())
                    close()
                }
                drawPath(phonePath, color = c.heroMid)
                drawPath(phonePath, color = Color.White, style = Stroke(width = 1.2.dp.toPx()))
                drawLine(
                    color = Color(0xFF93C5FD),
                    start = Offset(target.x + 10.dp.toPx(), target.y + 2.dp.toPx()),
                    end = Offset(target.x + 24.dp.toPx(), target.y - 8.dp.toPx()),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = when {
                        posture == ExamPosture.CORNER_TOUCH_DEMO -> "Corner-Touch · Fingertip Demo"
                        site == ExamSite.HALLUX_LEFT -> "Left Hallux · Light Touch"
                        else -> "Right Hallux · Light Touch"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                    color = c.textPrimary
                )
                Text(
                    text = if (posture == ExamPosture.FLOOR_REST_HOME) {
                        "Foot flat on floor. Rest one phone corner lightly (0.45x–0.94x coupling) without pressing down."
                    } else {
                        "Hold one bottom corner gently against the fingertip pad for a quick 30s demo."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textSecondary
                )
            }
        }
    }
}

/**
 * Segmented donut chart displaying Romberg's 3-band postural sway PSD breakdown.
 */
@Composable
fun PosturalBandDonutChart(
    romberg: RombergResult,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val vis = romberg.psdVisualPct.coerceAtLeast(0f)
    val prop = romberg.psdProprioceptivePct.coerceAtLeast(0f)
    val trem = romberg.psdTremorPct.coerceAtLeast(0f)
    val total = (vis + prop + trem).coerceAtLeast(1f)

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(104.dp)) {
            Canvas(modifier = Modifier.size(104.dp)) {
                val sw = 12.dp.toPx()
                val slices = listOf(
                    (vis / total) * 360f to c.accent,
                    (prop / total) * 360f to c.indigo,
                    (trem / total) * 360f to c.amber
                )
                var start = -90f
                slices.forEach { (sweep, col) ->
                    if (sweep > 1f) {
                        drawArc(
                            color = col,
                            startAngle = start,
                            sweepAngle = (sweep - 3f).coerceAtLeast(1f),
                            useCenter = false,
                            style = Stroke(width = sw, cap = StrokeCap.Round)
                        )
                    }
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${romberg.balanceStabilityPct}%",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = c.textPrimary
                )
                Text(
                    text = "Stability",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = c.textTertiary
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            BandLegendRow("Visual (0.1–0.5 Hz)", String.format(Locale.US, "%.0f%%", vis), c.accent)
            BandLegendRow("Proprioception (0.5–1.5)", String.format(Locale.US, "%.0f%%", prop), c.indigo)
            BandLegendRow("Tremor (1.5–5 Hz)", String.format(Locale.US, "%.0f%%", trem), c.amber)
        }
    }
}

@Composable
private fun BandLegendRow(label: String, pct: String, color: Color) {
    val c = LocalSparshColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        }
        Text(pct, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = c.textPrimary)
    }
}

/**
 * Dual-layer bar + monotonic PAVA LUT curve for closed-loop LRA-IMU calibration.
 */
@Composable
fun CalibrationCurveChart(
    profile: CalibrationProfile,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Surface(
        color = c.bg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, c.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            for (g in 1..3) {
                val gy = size.height * (g / 4f)
                drawLine(c.border, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f, pathEffect = dash)
            }
            val n = profile.lutGrms.size.coerceAtLeast(1)
            val maxG = (profile.lutGrms.maxOrNull() ?: 0.5f).coerceAtLeast(0.05f)
            val slotW = size.width / n

            // Soft translucent step bars underneath
            profile.lutGrms.forEachIndexed { i, gVal ->
                val hFrac = (gVal / maxG).coerceIn(0.02f, 1f)
                val barH = hFrac * size.height
                val barW = slotW * 0.54f
                val active = (profile.lutAmps.getOrNull(i) ?: 0) >= profile.deadzoneAmpMin
                drawRoundRect(
                    color = if (active) c.accent.copy(alpha = 0.16f) else c.border.copy(alpha = 0.6f),
                    topLeft = Offset(i * slotW + (slotW - barW) / 2f, size.height - barH),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                )
            }

            // Smooth monotonic curve
            val path = Path()
            profile.lutGrms.forEachIndexed { idx, gVal ->
                val x = idx * slotW + slotW / 2f
                val y = size.height - (gVal / maxG) * size.height
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = c.accent, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))

            profile.lutGrms.forEachIndexed { idx, gVal ->
                val x = idx * slotW + slotW / 2f
                val y = size.height - (gVal / maxG) * size.height
                val active = (profile.lutAmps.getOrNull(idx) ?: 0) >= profile.deadzoneAmpMin
                val dotCol = if (active) c.emerald else c.amber
                drawCircle(Color.White, radius = 6.dp.toPx(), center = Offset(x, y))
                drawCircle(dotCol, radius = 3.8.dp.toPx(), center = Offset(x, y))
            }
        }
    }
}
