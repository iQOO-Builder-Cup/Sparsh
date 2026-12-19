package com.sparsh.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.rememberReducedMotion
import com.sparsh.app.ui.common.rememberSparshHaptics
import com.sparsh.app.ui.common.tactilePressScale
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.ScreeningReport
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BottomNavTab(
    val label: String,
    val icon: ImageVector,
    val activeIcon: ImageVector
) {
    HOME("Home", Icons.Outlined.Home, Icons.Rounded.Home),
    HISTORY("Trends", Icons.AutoMirrored.Outlined.ShowChart, Icons.AutoMirrored.Rounded.ShowChart),
    GUIDE("Guide", Icons.Outlined.MenuBook, Icons.Rounded.MenuBook),
    BENCH("Bench", Icons.Outlined.Memory, Icons.Rounded.Memory)
}

/**
 * Refined single-height frosted navigation capsule inspired by iOS 18 / Apple Health / Linear:
 * - Zero protruding oversized blue bubble hanging over cards
 * - Smooth sliding active indicator pill under the selected tab
 * - Integrated obsidian `+` quick-screen action cleanly tucked at right end
 */
@Composable
fun SparshFloatingBottomBar(
    activeTab: BottomNavTab,
    onSelectTab: (BottomNavTab) -> Unit,
    onCenterFabClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val reducedMotion = rememberReducedMotion()
    val haptics = rememberSparshHaptics()
    val tabs = BottomNavTab.entries

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.40f to c.bg.copy(alpha = 0.85f),
                    1f to c.bg
                )
            )
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Liquid-glass frosted capsule with bright top specular rim (Apple §12)
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = Color(0xECFFFFFF),
                border = BorderStroke(
                    width = 0.9.dp,
                    brush = Brush.verticalGradient(
                        0f to Color(0xFFFFFFFF),
                        0.45f to Color(0xFFE4E8F0),
                        1f to Color(0xFFD6DCE7)
                    )
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
                    .shadow(
                        elevation = 16.dp,
                        shape = RoundedCornerShape(99.dp),
                        ambientColor = Color(0x1C0B1220),
                        spotColor = Color(0x1C0B1220)
                    )
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                ) {
                    val slotW = maxWidth / tabs.size
                    val activeIdx = tabs.indexOf(activeTab).coerceAtLeast(0)
                    val indicatorX by animateDpAsState(
                        targetValue = slotW * activeIdx,
                        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 460f),
                        label = "nav_pill_slide"
                    )

                    // Smooth critically-damped sliding glass capsule
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorX)
                            .width(slotW)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color(0xFFEEF1F6))
                            .border(0.6.dp, Color(0xFFE2E6EE), RoundedCornerShape(99.dp))
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tabs.forEach { tab ->
                            val selected = tab == activeTab
                            val src = remember(tab) { MutableInteractionSource() }
                            val fg by animateColorAsState(
                                targetValue = if (selected) c.textPrimary else c.textTertiary,
                                animationSpec = tween(if (reducedMotion) 1 else 160, easing = MotionTokens.EaseOut),
                                label = "nav_fg_${tab.name}"
                            )
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(99.dp))
                                    .tactilePressScale(src, pressedScale = 0.94f)
                                    .clickable(interactionSource = src, indication = null) {
                                        if (!selected) haptics.select()
                                        onSelectTab(tab)
                                    }
                            ) {
                                Icon(
                                    imageVector = if (selected) tab.activeIcon else tab.icon,
                                    contentDescription = tab.label,
                                    tint = fg,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.height(1.dp))
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        letterSpacing = 0.15.sp
                                    ),
                                    color = fg,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Sleek integrated obsidian `+` action button with specular top rim
            val fabSrc = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(58.dp)
                    .tactilePressScale(fabSrc, pressedScale = 0.94f)
                    .shadow(
                        elevation = 16.dp,
                        shape = CircleShape,
                        ambientColor = Color(0x300B1424),
                        spotColor = Color(0x300B1424)
                    )
                    .clip(CircleShape)
                    .background(c.heroGradient())
                    .border(
                        width = 0.9.dp,
                        brush = Brush.verticalGradient(0f to Color(0x55FFFFFF), 1f to Color(0x10FFFFFF)),
                        shape = CircleShape
                    )
                    .clickable(interactionSource = fabSrc, indication = null) {
                        haptics.select()
                        onCenterFabClick()
                    }
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Quick Screening",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

/**
 * Clean minimal porcelain patient switcher pills (no heavy blue boxes or borders).
 */
@Composable
fun PatientCarouselRow(
    profiles: List<PatientProfile>,
    activeProfileId: String?,
    onSelectProfile: (PatientProfile) -> Unit,
    onAddProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        profiles.forEach { prof ->
            val selected = prof.profileId == activeProfileId
            val src = remember(prof.profileId) { MutableInteractionSource() }
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = if (selected) c.textPrimary else c.surface,
                border = BorderStroke(0.8.dp, if (selected) c.textPrimary else c.border),
                modifier = Modifier
                    .tactilePressScale(src)
                    .clip(RoundedCornerShape(99.dp))
                    .clickable(interactionSource = src, indication = null) { onSelectProfile(prof) }
            ) {
                Row(
                    modifier = Modifier.padding(start = 5.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SparshAvatarBadge(
                        name = prof.displayName,
                        size = 26.dp,
                        borderColor = if (selected) Color(0x33FFFFFF) else c.border
                    )
                    Text(
                        text = prof.displayName,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (selected) Color.White else c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        val addSrc = remember { MutableInteractionSource() }
        Surface(
            shape = RoundedCornerShape(99.dp),
            color = c.surface,
            border = BorderStroke(0.8.dp, c.borderStrong),
            modifier = Modifier
                .tactilePressScale(addSrc)
                .clip(RoundedCornerShape(99.dp))
                .clickable(interactionSource = addSrc, indication = null, onClick = onAddProfile)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add Profile",
                    tint = c.textPrimary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "New",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = c.textPrimary
                )
            }
        }
    }
}

/**
 * Editorial grouped visit timeline inspired by Apple Health / One Medical:
 * crisp single outer white sheet, hairline horizontal dividers, risk status dots, zero nested card spam.
 */
@Composable
fun VisitTimelineFeed(
    reports: List<ScreeningReport>,
    onOpenReport: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val dayFmt = remember { SimpleDateFormat("dd MMM", Locale.US) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = c.surface,
        border = BorderStroke(0.8.dp, c.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            reports.forEachIndexed { idx, rep ->
                val tierCol = when (rep.iwgdfTier) {
                    IwgdfScreeningTier.TIER_0_VERY_LOW -> c.emerald
                    IwgdfScreeningTier.TIER_1_LOW, IwgdfScreeningTier.TIER_2_MODERATE -> c.amber
                    IwgdfScreeningTier.TIER_3_HIGH -> c.coral
                }
                val tierShort = when (rep.iwgdfTier) {
                    IwgdfScreeningTier.TIER_0_VERY_LOW -> "Tier 0"
                    IwgdfScreeningTier.TIER_1_LOW -> "Tier 1"
                    IwgdfScreeningTier.TIER_2_MODERATE -> "Tier 2"
                    IwgdfScreeningTier.TIER_3_HIGH -> "Tier 3"
                }
                val siteLabel = when {
                    rep.sensory.site.name.contains("RIGHT") -> "Right big toe"
                    rep.sensory.site.name.contains("LEFT") -> "Left big toe"
                    rep.sensory.site.name.contains("FINGERTIP") -> "Fingertip demo"
                    else -> "Screening visit"
                }
                val src = remember(rep.sessionId) { MutableInteractionSource() }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePressScale(src)
                        .clickable(interactionSource = src, indication = null) { onOpenReport(rep.sessionId) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.Start,
                        modifier = Modifier.width(50.dp)
                    ) {
                        Text(
                            text = dayFmt.format(Date(rep.timestampMs)),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = c.textPrimary
                        )
                        Text(
                            text = timeFmt.format(Date(rep.timestampMs)),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = c.textTertiary
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(tierCol)
                    )

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (rep.isSampleRecord) "$siteLabel · Sample" else siteLabel,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                            color = c.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "%s · Balance %s · Honesty %d%%",
                                tierShort,
                                rep.romberg?.let { "${it.balanceStabilityPct}%" } ?: "—",
                                rep.sensory.catchHonestyPct
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = String.format(Locale.US, "%.1f V*", rep.sensory.provisionalVeqv),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = c.textPrimary
                    )
                }

                if (idx < reports.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.8.dp,
                        color = c.border,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}
