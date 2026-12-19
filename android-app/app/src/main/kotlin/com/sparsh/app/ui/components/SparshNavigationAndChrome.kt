package com.sparsh.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Timeline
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.tactilePressScale
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.ScreeningReport
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BottomNavTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    HISTORY("History", Icons.Default.Timeline),
    GUIDE("Guide", Icons.Default.MenuBook),
    BENCH("Bench", Icons.Default.Memory)
}

/**
 * Floating white bottom navigation dock with a raised circular Royal-Cobalt `+` FAB
 * directly inspired by the middle-right phone in our reference suite.
 */
@Composable
fun SparshFloatingBottomBar(
    activeTab: BottomNavTab,
    onSelectTab: (BottomNavTab) -> Unit,
    onCenterFabClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .fillMaxWidth()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.38f to c.bg.copy(alpha = 0.86f),
                    1f to c.bg
                )
            )
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, top = 22.dp, bottom = 10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.border),
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                BottomBarItem(
                    tab = BottomNavTab.HOME,
                    selected = activeTab == BottomNavTab.HOME,
                    onClick = { onSelectTab(BottomNavTab.HOME) },
                    modifier = Modifier.weight(1f)
                )
                BottomBarItem(
                    tab = BottomNavTab.HISTORY,
                    selected = activeTab == BottomNavTab.HISTORY,
                    onClick = { onSelectTab(BottomNavTab.HISTORY) },
                    modifier = Modifier.weight(1f)
                )
                // Center slot reserved for raised FAB
                Spacer(modifier = Modifier.width(64.dp))
                BottomBarItem(
                    tab = BottomNavTab.GUIDE,
                    selected = activeTab == BottomNavTab.GUIDE,
                    onClick = { onSelectTab(BottomNavTab.GUIDE) },
                    modifier = Modifier.weight(1f)
                )
                BottomBarItem(
                    tab = BottomNavTab.BENCH,
                    selected = activeTab == BottomNavTab.BENCH,
                    onClick = { onSelectTab(BottomNavTab.BENCH) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        val fabSrc = remember { MutableInteractionSource() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset(y = (-18).dp)
                .size(58.dp)
                .tactilePressScale(fabSrc)
                .shadow(10.dp, CircleShape, ambientColor = c.heroStart, spotColor = c.heroMid)
                .clip(CircleShape)
                .background(c.heroGradient())
                .clickable(interactionSource = fabSrc, indication = null, onClick = onCenterFabClick)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(58.dp)
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(Color.Transparent)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Quick Screening",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun BottomBarItem(
    tab: BottomNavTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalSparshColors.current
    val src = remember(tab) { MutableInteractionSource() }
    val fg by animateColorAsState(
        targetValue = if (selected) c.accent else c.textTertiary,
        animationSpec = tween(MotionTokens.ENTER_MS, easing = MotionTokens.EaseOut),
        label = "nav_fg"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .tactilePressScale(src)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            tint = fg,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = fg,
            maxLines = 1
        )
    }
}

/**
 * Horizontal overlapping patient/profile cards inspired by the `My Patients` blue carousel
 * in our reference suite. Active profile uses deep cobalt-tinted highlight.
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
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        profiles.forEach { prof ->
            val selected = prof.profileId == activeProfileId
            val src = remember(prof.profileId) { MutableInteractionSource() }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (selected) c.surface else Color(0x28FFFFFF),
                border = BorderStroke(
                    1.dp,
                    if (selected) Color.White else Color(0x45FFFFFF)
                ),
                shadowElevation = if (selected) 6.dp else 0.dp,
                modifier = Modifier
                    .width(176.dp)
                    .tactilePressScale(src)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(interactionSource = src, indication = null) { onSelectProfile(prof) }
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SparshAvatarBadge(
                        name = prof.displayName,
                        size = 38.dp,
                        borderColor = if (selected) c.accent.copy(alpha = 0.25f) else Color.White
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = prof.displayName,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
                            color = if (selected) c.textPrimary else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${prof.ageYears}y · ${if (prof.isKnownDiabetic) "DM" else "Screen"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = if (selected) c.textSecondary else Color(0xFFD9E8FF),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        val addSrc = remember { MutableInteractionSource() }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0x24FFFFFF),
            border = BorderStroke(1.dp, Color(0x55FFFFFF)),
            modifier = Modifier
                .height(58.dp)
                .tactilePressScale(addSrc)
                .clip(RoundedCornerShape(16.dp))
                .clickable(interactionSource = addSrc, indication = null, onClick = onAddProfile)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add Profile",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Add",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
        }
    }
}

/**
 * Vertical screening visit timeline feed inspired by the middle-right screen of our reference suite.
 * Left rail: compact date + time. Center: dotted vertical connector + risk-colored dot. Right: white card.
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

    Column(modifier = modifier.fillMaxWidth()) {
        reports.forEachIndexed { idx, rep ->
            val tierCol = when (rep.iwgdfTier) {
                IwgdfScreeningTier.TIER_0_VERY_LOW -> c.emerald
                IwgdfScreeningTier.TIER_1_LOW, IwgdfScreeningTier.TIER_2_MODERATE -> c.amber
                IwgdfScreeningTier.TIER_3_HIGH -> c.coral
            }
            val tierBg = when (rep.iwgdfTier) {
                IwgdfScreeningTier.TIER_0_VERY_LOW -> c.emeraldSoft
                IwgdfScreeningTier.TIER_1_LOW, IwgdfScreeningTier.TIER_2_MODERATE -> c.amberSoft
                IwgdfScreeningTier.TIER_3_HIGH -> c.coralSoft
            }
            val tierShort = when (rep.iwgdfTier) {
                IwgdfScreeningTier.TIER_0_VERY_LOW -> "Tier 0"
                IwgdfScreeningTier.TIER_1_LOW -> "Tier 1"
                IwgdfScreeningTier.TIER_2_MODERATE -> "Tier 2"
                IwgdfScreeningTier.TIER_3_HIGH -> "Tier 3"
            }
            val src = remember(rep.sessionId) { MutableInteractionSource() }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier
                        .width(54.dp)
                        .padding(top = 12.dp)
                ) {
                    Text(
                        text = dayFmt.format(Date(rep.timestampMs)),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = c.textPrimary
                    )
                    Text(
                        text = timeFmt.format(Date(rep.timestampMs)),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = c.textTertiary
                    )
                }

                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier
                        .width(26.dp)
                        .height(86.dp)
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 6f), 0f)
                        val cx = size.width / 2f
                        if (idx > 0) {
                            drawLine(c.borderStrong, Offset(cx, 0f), Offset(cx, 16.dp.toPx()), strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
                        }
                        if (idx < reports.lastIndex) {
                            drawLine(c.borderStrong, Offset(cx, 24.dp.toPx()), Offset(cx, size.height), strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
                        }
                        drawCircle(tierCol.copy(alpha = 0.22f), radius = 8.dp.toPx(), center = Offset(cx, 18.dp.toPx()))
                        drawCircle(Color.White, radius = 5.5.dp.toPx(), center = Offset(cx, 18.dp.toPx()))
                        drawCircle(tierCol, radius = 3.8.dp.toPx(), center = Offset(cx, 18.dp.toPx()))
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = c.surface,
                    border = BorderStroke(1.dp, c.border),
                    shadowElevation = 1.5.dp,
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 10.dp)
                        .tactilePressScale(src)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(interactionSource = src, indication = null) { onOpenReport(rep.sessionId) }
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = rep.sensory.site.name.replace('_', ' '),
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
                                color = c.textPrimary
                            )
                            SparshStatusPill(
                                label = if (rep.isSampleRecord) "$tierShort · Sample" else tierShort,
                                fgColor = tierCol,
                                bgColor = tierBg
                            )
                        }
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.1f V-eqv* · Bal %s · Honesty %d%% · IDRS %d",
                                rep.sensory.provisionalVeqv,
                                rep.romberg?.let { "${it.balanceStabilityPct}%" } ?: "—",
                                rep.sensory.catchHonestyPct,
                                rep.idrsScore
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                }
            }
        }
    }
}
