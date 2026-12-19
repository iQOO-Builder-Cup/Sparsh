package com.sparsh.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.R
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.rememberReducedMotion
import com.sparsh.app.ui.common.rememberSparshHaptics
import com.sparsh.app.ui.common.tactilePressScale
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.app.ui.theme.SparshSerifFamily
import com.sparsh.dsp.model.ContactState
import com.sparsh.dsp.model.IwgdfScreeningTier
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Compact 3-column KPI strip placed inside Royal-Cobalt hero headers or white summary cards.
 */
data class HeroKpiCell(
    val label: String,
    val value: String,
    val sub: String? = null
)

@Composable
fun HeroKpiStrip(
    cells: List<HeroKpiCell>,
    onHeroSurface: Boolean = true,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (onHeroSurface) Color(0x22FFFFFF) else c.surfaceAlt,
        border = BorderStroke(1.dp, if (onHeroSurface) Color(0x38FFFFFF) else c.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            cells.forEachIndexed { idx, cell ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = cell.label.uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp
                        ),
                        color = if (onHeroSurface) Color(0xFFD9E8FF) else c.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = cell.value,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (onHeroSurface) Color.White else c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    cell.sub?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (onHeroSurface) Color(0xCCFFFFFF) else c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (idx < cells.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(34.dp)
                            .background(if (onHeroSurface) Color(0x30FFFFFF) else c.borderStrong)
                    )
                }
            }
        }
    }
}

/**
 * Horizontal numbered stepper showing the current stage across Intake -> Calibrate -> Sensory -> Balance.
 * Rendered inside Royal-Cobalt hero headers to keep the 90s screening flow crystal clear.
 */
@Composable
fun ScreeningStepHeaderRail(
    activeStep: Int,
    labels: List<String> = listOf("Intake", "2s Cal", "Sensory", "Balance"),
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        labels.forEachIndexed { idx, label ->
            val done = idx < activeStep
            val current = idx == activeStep
            val bgCol by animateColorAsState(
                targetValue = when {
                    current -> Color.White
                    done -> Color(0xFF4ADE80)
                    else -> Color(0x28FFFFFF)
                },
                animationSpec = tween(MotionTokens.ENTER_MS, easing = MotionTokens.EaseOut),
                label = "step_bg_$idx"
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(bgCol)
                        .border(
                            width = 1.dp,
                            color = if (current || done) Color.White else Color(0x45FFFFFF),
                            shape = CircleShape
                        )
                ) {
                    Text(
                        text = if (done) "✓" else "${idx + 1}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = when {
                            current -> Color(0xFF0F3B84)
                            done -> Color(0xFF064E3B)
                            else -> Color(0xCCFFFFFF)
                        }
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (current) Color.White else Color(0xCCD9E8FF)
                )
            }
            if (idx < labels.lastIndex) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                        .padding(bottom = 16.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(if (idx < activeStep) Color(0xFF4ADE80) else Color(0x38FFFFFF))
                )
            }
        }
    }
}

/**
 * Compact circular radial progress ring for Royal-Cobalt heroes (e.g. live IDRS score,
 * calibration sweep steps, Romberg 15s countdown).
 */
@Composable
fun HeroCompactRadialGauge(
    valueText: String,
    unitText: String,
    badgeText: String,
    progress: Float,
    arcColor: Color,
    size: Dp = 108.dp,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val animFrac by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 220f),
        label = "compact_hero_arc"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size)
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val sw = 8.5.dp.toPx()
            val pad = sw / 2f + 2.dp.toPx()
            val arcSz = Size(this.size.width - pad * 2f, this.size.height - pad * 2f)
            val tl = Offset(pad, pad)
            drawArc(
                color = Color(0x2EFFFFFF),
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = tl,
                size = arcSz,
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
            if (animFrac > 0.005f) {
                drawArc(
                    color = arcColor,
                    startAngle = 135f,
                    sweepAngle = 270f * animFrac,
                    useCenter = false,
                    topLeft = tl,
                    size = arcSz,
                    style = Stroke(width = sw, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = Color.White
            )
            Text(
                text = unitText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = Color(0xFFD9E8FF)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Surface(
                color = Color(0x30FFFFFF),
                shape = RoundedCornerShape(99.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
    }
}

/**
 * Semi-circular skin coupling arc gauge rendered inside the Sensory Exam hero header.
 * Visually maps the 0.45x - 0.94x emerald sweet spot against over-damped (< 0.45x) and free-air (> 0.94x).
 */
@Composable
fun CouplingSweetSpotArcGauge(
    couplingRatio: Float,
    contactState: ContactState,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val normTarget = (couplingRatio / 1.2f).coerceIn(0f, 1f)
    val animNorm by animateFloatAsState(
        targetValue = normTarget,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.clinicalSpring(),
        label = "coupling_needle"
    )
    val stateColor = when (contactState) {
        ContactState.OPTIMAL_LIGHT_TOUCH -> Color(0xFF4ADE80)
        ContactState.OVER_DAMPED -> Color(0xFFFDA4AF)
        ContactState.MOTION_ARTIFACT, ContactState.FREE_AIR_NO_CONTACT -> Color(0xFFFCD34D)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .width(220.dp)
                .height(122.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .width(210.dp)
                    .height(120.dp)
            ) {
                val sw = 13.dp.toPx()
                val r = (size.width / 2f) - sw
                val cx = size.width / 2f
                val cy = size.height - 10.dp.toPx()
                val tl = Offset(cx - r, cy - r)
                val arcSz = Size(r * 2f, r * 2f)

                // Over-damped band: 0.0 -> 0.45 (0 -> 67.5 deg)
                drawArc(
                    color = Color(0xFFFDA4AF).copy(alpha = 0.72f),
                    startAngle = 180f,
                    sweepAngle = 67.5f,
                    useCenter = false,
                    topLeft = tl,
                    size = arcSz,
                    style = Stroke(width = sw, cap = StrokeCap.Round)
                )
                // Optimal sweet spot: 0.45 -> 0.94 (67.5 -> 141 deg)
                drawArc(
                    color = Color(0xFF4ADE80).copy(alpha = 0.92f),
                    startAngle = 247.5f,
                    sweepAngle = 73.5f,
                    useCenter = false,
                    topLeft = tl,
                    size = arcSz,
                    style = Stroke(width = sw, cap = StrokeCap.Round)
                )
                // Free-air zone: 0.94 -> 1.20 (141 -> 180 deg)
                drawArc(
                    color = Color(0xFFFCD34D).copy(alpha = 0.78f),
                    startAngle = 321f,
                    sweepAngle = 39f,
                    useCenter = false,
                    topLeft = tl,
                    size = arcSz,
                    style = Stroke(width = sw, cap = StrokeCap.Round)
                )

                // Needle dot on arc
                val deg = 180.0 + animNorm * 180.0
                val rad = deg * PI / 180.0
                val nx = cx + (r * cos(rad)).toFloat()
                val ny = cy + (r * sin(rad)).toFloat()
                drawCircle(color = stateColor.copy(alpha = 0.45f), radius = 12.dp.toPx(), center = Offset(nx, ny))
                drawCircle(color = Color.White, radius = 7.dp.toPx(), center = Offset(nx, ny))
                drawCircle(color = Color(0xFF0F3B84), radius = 3.dp.toPx(), center = Offset(nx, ny))
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Text(
                    text = String.format(Locale.US, "%.2fx", couplingRatio),
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 28.sp),
                    color = Color.White
                )
                Text(
                    text = contactState.name.replace('_', ' '),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = stateColor
                )
            }
        }
        Row(
            modifier = Modifier.width(210.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("0x pressed", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = Color(0xCCFFFFFF))
            Text("0.45–0.94 ideal", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold), color = Color(0xFFD1FAE5))
            Text("1.2x air", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = Color(0xCCFFFFFF))
        }
    }
}

/**
 * 8-step radial dial gauge rendered inside the Calibration hero header.
 */
@Composable
fun CalibrationSweepDial(
    completedSteps: Int,
    totalSteps: Int = 8,
    centerTitle: String,
    centerSubtitle: String,
    accentColor: Color = Color(0xFF7CE8FF),
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val animProgress by animateFloatAsState(
        targetValue = (completedSteps.toFloat() / totalSteps.coerceAtLeast(1)).coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 300f),
        label = "cal_dial_prog"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(164.dp)
    ) {
        Canvas(modifier = Modifier.size(164.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rOuter = size.width * 0.45f
            val rSeg = size.width * 0.39f
            drawCircle(Color(0x16FFFFFF), radius = rOuter, center = Offset(cx, cy), style = Stroke(1.5.dp.toPx()))
            val segSweep = (360f / totalSteps) - 10f
            for (i in 0 until totalSteps) {
                val start = -90f + i * (360f / totalSteps) + 5f
                val active = i < completedSteps
                drawArc(
                    color = if (active) accentColor else Color(0x2EFFFFFF),
                    startAngle = start,
                    sweepAngle = segSweep,
                    useCenter = false,
                    topLeft = Offset(cx - rSeg, cy - rSeg),
                    size = Size(rSeg * 2f, rSeg * 2f),
                    style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            if (animProgress > 0.01f) {
                drawCircle(
                    color = Color(0x14FFFFFF),
                    radius = size.width * 0.30f,
                    center = Offset(cx, cy)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                color = Color.White
            )
            Text(
                text = centerSubtitle,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFD9E8FF),
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Interactive IWGDF 0-3 Risk Ladder card showing where the patient currently sits.
 */
@Composable
fun IwgdfRiskLadderCard(
    activeTier: IwgdfScreeningTier,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val steps = listOf(
        Triple(IwgdfScreeningTier.TIER_0_VERY_LOW, "Tier 0 · Very Low", "Annual routine foot check"),
        Triple(IwgdfScreeningTier.TIER_1_LOW, "Tier 1 · Low Risk", "6-month re-screen · footwear advice"),
        Triple(IwgdfScreeningTier.TIER_2_MODERATE, "Tier 2 · Moderate", "3–6 month clinician review"),
        Triple(IwgdfScreeningTier.TIER_3_HIGH, "Tier 3 · High Risk", "Prompt clinic biothesiometer & exam")
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = c.surface,
        border = BorderStroke(0.8.dp, c.border),
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "IWGDF SCREENING LADDER",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.7.sp
                    ),
                    color = c.textTertiary
                )
                SparshStatusPill(
                    label = "Non-Diagnostic",
                    fgColor = c.textSecondary,
                    bgColor = c.surfaceAlt
                )
            }
            steps.forEach { (tier, title, sub) ->
                val isHere = tier == activeTier
                val tierCol = when (tier) {
                    IwgdfScreeningTier.TIER_0_VERY_LOW -> c.emerald
                    IwgdfScreeningTier.TIER_1_LOW, IwgdfScreeningTier.TIER_2_MODERATE -> c.amber
                    IwgdfScreeningTier.TIER_3_HIGH -> c.coral
                }
                val tierSoft = when (tier) {
                    IwgdfScreeningTier.TIER_0_VERY_LOW -> c.emeraldSoft
                    IwgdfScreeningTier.TIER_1_LOW, IwgdfScreeningTier.TIER_2_MODERATE -> c.amberSoft
                    IwgdfScreeningTier.TIER_3_HIGH -> c.coralSoft
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isHere) tierSoft else Color.Transparent)
                        .border(
                            width = if (isHere) 1.dp else 0.dp,
                            color = if (isHere) tierCol.copy(alpha = 0.4f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isHere) 12.dp else 8.dp)
                            .clip(CircleShape)
                            .background(if (isHere) tierCol else c.borderStrong)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 13.5.sp,
                                fontWeight = if (isHere) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isHere) tierCol else c.textSecondary
                        )
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (isHere) c.textPrimary else c.textTertiary
                        )
                    }
                    if (isHere) {
                        SparshStatusPill(label = "Current", fgColor = tierCol, bgColor = Color.White)
                    }
                }
            }
        }
    }
}

/**
 * 4-stage visual screening protocol timeline used inside GuideScreen.
 */
data class ProtocolStepData(
    val stepNumber: String,
    val title: String,
    val durationBadge: String,
    val detail: String,
    val icon: ImageVector,
    val tint: Color,
    val softBg: Color
)

@Composable
fun ProtocolTimelineCard(
    steps: List<ProtocolStepData>,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = c.surface,
        border = BorderStroke(0.8.dp, c.border),
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "90-SECOND PROTOCOL",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                ),
                color = c.textTertiary
            )
            Spacer(modifier = Modifier.height(10.dp))
            steps.forEachIndexed { idx, step ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "0${step.stepNumber}",
                        fontFamily = SparshSerifFamily,
                        fontSize = 30.sp,
                        lineHeight = 30.sp,
                        color = step.tint,
                        modifier = Modifier.width(38.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = step.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                                color = c.textPrimary,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                text = step.durationBadge,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = c.textTertiary
                            )
                        }
                        Text(
                            text = step.detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textSecondary
                        )
                    }
                }
                if (idx < steps.lastIndex) {
                    HorizontalDivider(thickness = 0.8.dp, color = c.border)
                }
            }
        }
    }
}

/**
 * Hardware Compatibility Reality Matrix reflecting actual tested physical devices.
 */
data class DeviceHalRow(
    val deviceName: String,
    val socAndApi: String,
    val actuatorSpec: String,
    val statusLabel: String,
    val statusKind: HalRowStatus,
    val note: String
)

enum class HalRowStatus { PASS, WARN, PENDING, GUARD }

@Composable
fun HalCompatibilityMatrixCard(
    rows: List<DeviceHalRow>,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = c.surface,
        border = BorderStroke(0.8.dp, c.border),
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "ANDROID HAPTIC HAL REALITY",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp
                        ),
                        color = c.textTertiary
                    )
                    Text(
                        text = "Empirical Multi-Path Probe Results",
                        style = MaterialTheme.typography.titleMedium,
                        color = c.textPrimary
                    )
                }
                Icon(
                    imageVector = Icons.Default.PhoneAndroid,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            rows.forEachIndexed { idx, row ->
                val (fg, bg, icon) = when (row.statusKind) {
                    HalRowStatus.PASS -> Triple(c.emerald, c.emeraldSoft, Icons.Default.CheckCircle)
                    HalRowStatus.WARN -> Triple(c.amber, c.amberSoft, Icons.Default.WarningAmber)
                    HalRowStatus.PENDING -> Triple(c.accent, c.accentSoft, Icons.Default.Memory)
                    HalRowStatus.GUARD -> Triple(c.coral, c.coralSoft, Icons.Default.ErrorOutline)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = row.statusLabel,
                            tint = fg,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.deviceName,
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
                                color = c.textPrimary
                            )
                            Text(
                                text = "${row.socAndApi} · ${row.actuatorSpec}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = c.textTertiary
                            )
                        }
                        SparshStatusPill(label = row.statusLabel, fgColor = fg, bgColor = bg)
                    }
                    Text(
                        text = row.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                        modifier = Modifier.padding(start = 26.dp)
                    )
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(color = c.border.copy(alpha = 0.7f))
                }
            }
        }
    }
}

/**
 * Local zero-cloud DPDP privacy flow architecture diagram rendered purely in Compose.
 */
@Composable
fun ZeroCloudPrivacyDiagramCard(modifier: Modifier = Modifier) {
    val c = LocalSparshColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = c.surface,
        border = BorderStroke(0.8.dp, c.border),
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "ZERO-CLOUD ARCHITECTURE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp
                        ),
                        color = c.emerald
                    )
                    Text(
                        text = "0 Bytes Leave This Device",
                        style = MaterialTheme.typography.titleMedium,
                        color = c.textPrimary
                    )
                }
                SparshStatusPill(label = "No INTERNET", fgColor = c.emerald, bgColor = c.emeraldSoft, showDot = true)
            }

            PulsingRenderFrame(
                drawableRes = R.drawable.sparsh_offline_vault,
                contentDescription = "Offline local silicon privacy vault",
                aspectRatio = 16f / 9.5f,
                cornerRadius = 14.dp,
                pulseOrigin = Offset(0.50f, 0.48f),
                pulseColor = Color(0xFF10B981),
                overlayBadge = "Local Enclave · Room SQLite"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                PrivacyNodeBox("Sensors", "IMU + LRA", Icons.Default.GraphicEq, c.accent, c.accentSoft, Modifier.weight(1f))
                Text("→", color = c.textTertiary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                PrivacyNodeBox("DSP Core", "Pure Kotlin", Icons.Default.Memory, c.indigo, c.indigoSoft, Modifier.weight(1f))
                Text("→", color = c.textTertiary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                PrivacyNodeBox("Room Vault", "Local SQL", Icons.Default.Storage, c.emerald, c.emeraldSoft, Modifier.weight(1f))
            }

            Surface(
                color = c.emeraldSoft,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, c.emerald.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = c.emerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE, and CAMERA permissions are absent from the APK manifest. Audio notes stay in RAM only.",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun PrivacyNodeBox(
    title: String,
    sub: String,
    icon: ImageVector,
    tint: Color,
    softBg: Color,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = c.bg,
        border = BorderStroke(1.dp, c.border),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(softBg)
            ) {
                Icon(imageVector = icon, contentDescription = title, tint = tint, modifier = Modifier.size(16.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                color = c.textPrimary,
                maxLines = 1
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = c.textTertiary,
                maxLines = 1
            )
        }
    }
}

/**
 * Clickable glossary card row used in GuideScreen to launch [MetricExplainerSheet].
 */
@Composable
fun MetricGlossaryRowCard(
    topic: MetricExplainerTopic,
    icon: ImageVector,
    tint: Color,
    softBg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val src = remember(topic) { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = c.surface,
        border = BorderStroke(0.8.dp, c.border),
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .tactilePressScale(src)
            .clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = src, indication = null, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(softBg)
            ) {
                Icon(imageVector = icon, contentDescription = topic.title, tint = tint, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = topic.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                    color = c.textPrimary
                )
                Text(
                    text = topic.badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = tint
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open explainer",
                tint = c.textTertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Reusable filter pill button for range selection (1M/3M/6M/ALL) or site tabs inside heroes/cards.
 */
@Composable
fun PillSegmentSelector(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onHeroSurface: Boolean = false,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val reducedMotion = rememberReducedMotion()
    val haptics = rememberSparshHaptics()
    val density = LocalDensity.current
    val count = options.size.coerceAtLeast(1)
    val trackBg = if (onHeroSurface) Color(0x20FFFFFF) else Color(0xFFECEEF2)
    val thumbBg = if (onHeroSurface) Color.White else c.surface

    var isDragging by remember { mutableStateOf(false) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var lastCrossedIdx by remember(selectedIndex) { mutableIntStateOf(selectedIndex) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = trackBg,
        modifier = modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp)
                .height(34.dp)
        ) {
            val slotW = maxWidth / count
            val slotPx = with(density) { slotW.toPx() }.coerceAtLeast(1f)
            val maxOffsetPx = slotPx * (count - 1).coerceAtLeast(0)
            val targetPx = selectedIndex.coerceIn(0, (count - 1).coerceAtLeast(0)) * slotPx

            val springPx by animateFloatAsState(
                targetValue = if (isDragging) dragOffsetPx else targetPx,
                animationSpec = if (isDragging || reducedMotion) {
                    tween(1)
                } else {
                    MotionTokens.momentumSpring(stiffness = 440f)
                },
                label = "seg_thumb_px"
            )

            // 1:1 draggable tactile glass capsule with rubber-band edges & velocity projection
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .pointerInput(options, selectedIndex, slotPx) {
                        val vt = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                dragOffsetPx = (offset.x - slotPx / 2f).coerceIn(0f, maxOffsetPx)
                                lastCrossedIdx = (dragOffsetPx / slotPx).roundToInt().coerceIn(0, count - 1)
                                vt.resetTracking()
                            },
                            onDragCancel = {
                                isDragging = false
                            },
                            onDragEnd = {
                                val vx = vt.calculateVelocity().x
                                val projected = dragOffsetPx + MotionTokens.projectMomentum(vx, decelerationRate = 0.990f)
                                val snapIdx = (projected / slotPx).roundToInt().coerceIn(0, count - 1)
                                isDragging = false
                                if (snapIdx != selectedIndex) {
                                    haptics.select()
                                    onSelect(snapIdx)
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                vt.addPosition(change.uptimeMillis, change.position)
                                change.consume()
                                val raw = dragOffsetPx + dragAmount
                                dragOffsetPx = when {
                                    raw < 0f -> -MotionTokens.rubberband(-raw, slotPx)
                                    raw > maxOffsetPx -> maxOffsetPx + MotionTokens.rubberband(raw - maxOffsetPx, slotPx)
                                    else -> raw
                                }
                                val crossed = (dragOffsetPx / slotPx).roundToInt().coerceIn(0, count - 1)
                                if (crossed != lastCrossedIdx) {
                                    lastCrossedIdx = crossed
                                    haptics.tick()
                                }
                            }
                        )
                    }
            ) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(springPx.roundToInt(), 0) }
                        .width(slotW)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(9.dp))
                        .background(thumbBg)
                        .border(
                            width = if (onHeroSurface) 0.dp else 0.75.dp,
                            brush = Brush.verticalGradient(
                                0f to Color.White,
                                1f to if (onHeroSurface) Color.Transparent else Color(0xFFDCDFE7)
                            ),
                            shape = RoundedCornerShape(9.dp)
                        )
                )
                Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                    options.forEachIndexed { idx, label ->
                        val activeIdx = if (isDragging) lastCrossedIdx else selectedIndex
                        val sel = idx == activeIdx
                        val src = remember(label) { MutableInteractionSource() }
                        val fg by animateColorAsState(
                            targetValue = when {
                                onHeroSurface && sel -> c.heroStart
                                onHeroSurface -> Color(0xE0FFFFFF)
                                sel -> c.textPrimary
                                else -> c.textSecondary
                            },
                            animationSpec = tween(if (reducedMotion) 1 else 150, easing = MotionTokens.EaseOut),
                            label = "seg_fg_$idx"
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(9.dp))
                                .clickable(interactionSource = src, indication = null) {
                                    if (idx != selectedIndex) haptics.tick()
                                    onSelect(idx)
                                }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = fg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Elevated gradient CTA banner card for quick educational or bench navigation.
 */
@Composable
fun RoyalFeatureCalloutCard(
    kicker: String,
    title: String,
    subtitle: String,
    ctaLabel: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val src = remember(title) { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .tactilePressScale(src)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    listOf(c.heroStart, c.heroMid, c.heroEnd)
                )
            )
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x28FFFFFF))
                    .border(1.dp, Color(0x45FFFFFF), RoundedCornerShape(14.dp))
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(23.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = kicker.uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = Color(0xFFD9E8FF)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    color = Color.White
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xE0FFFFFF)
                )
            }
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(99.dp)
            ) {
                Text(
                    text = ctaLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = c.heroStart,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/**
 * Compact Shield/Security privacy strip for Home and Guide screens.
 */
@Composable
fun LocalSecurityFooterBanner(
    text: String,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Surface(
        color = c.accentSoft,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, c.accent.copy(alpha = 0.24f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(1.dp, c.accent.copy(alpha = 0.2f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(17.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = c.textPrimary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
