package com.sparsh.app.bench

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparsh.app.AppContainer
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.theme.LocalSparshColors
import java.util.Locale

/**
 * Floating live HackMatrix performance monitor visible across every screen when enabled.
 */
@Composable
fun LiveMetricsOverlay(
    container: AppContainer,
    onOpenBench: () -> Unit,
    onHide: () -> Unit,
    bottomOffsetDp: Dp = 8.dp
) {
    val c = LocalSparshColors.current
    val snap by container.telemetry.state.collectAsState()
    var expanded by remember { mutableStateOf(false) }

    val netZero = snap.sessionTxBytes == 0L && snap.sessionRxBytes == 0L
    val fpsOk = snap.uiFps == 0f || snap.uiFps >= (snap.displayMaxHz * 0.75f)
    val accentBorder = if (netZero && fpsOk) c.emerald else c.amber

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = bottomOffsetDp),
        contentAlignment = Alignment.BottomEnd
    ) {
        Surface(
            color = c.surface.copy(alpha = 0.96f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, accentBorder.copy(alpha = 0.45f)),
            shadowElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier
                        .clickable { expanded = !expanded },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "HM %.0fHz · P95 %.1fms · %.0fMB · TX %dB",
                            snap.uiFps,
                            snap.uiFrameP95Ms,
                            snap.pssMb,
                            snap.sessionTxBytes
                        ),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (netZero) c.accent else c.coral
                    )
                    Text(
                        text = if (expanded) "▼" else "▲",
                        fontSize = 10.sp,
                        color = c.textSecondary
                    )
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(tween(MotionTokens.ENTER_MS, easing = MotionTokens.EaseOut)) +
                        scaleIn(
                            initialScale = 0.96f,
                            transformOrigin = TransformOrigin(1f, 1f),
                            animationSpec = tween(MotionTokens.ENTER_MS, easing = MotionTokens.EaseOut)
                        ) +
                        expandVertically(tween(MotionTokens.ENTER_MS, easing = MotionTokens.EaseOut)),
                    exit = fadeOut(tween(MotionTokens.EXIT_MS, easing = MotionTokens.EaseOut)) +
                        scaleOut(
                            targetScale = 0.97f,
                            transformOrigin = TransformOrigin(1f, 1f),
                            animationSpec = tween(MotionTokens.EXIT_MS, easing = MotionTokens.EaseOut)
                        ) +
                        shrinkVertically(tween(MotionTokens.EXIT_MS, easing = MotionTokens.EaseOut))
                ) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        val lineStyle = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "UI: %.1f/%.0f fps · Jank %.1f%% · Cold %d ms · Nav %d ms",
                                snap.uiFps,
                                snap.displayMaxHz,
                                snap.uiJankPct,
                                snap.coldStartMs,
                                snap.lastRouteMs
                            ),
                            style = lineStyle,
                            color = c.textPrimary
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "IMU: %.1f Hz (jit %.2f ms) · LRA: %s (lat %.1f ms)",
                                snap.imuActualHz,
                                snap.imuJitterMs,
                                snap.lraDriverMode.name,
                                snap.actuatorLatencyMs
                            ),
                            style = lineStyle,
                            color = c.textSecondary
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "Mem: %s %.1f/%.1f GB · Therm %.2f · AI: %s %.1f t/s",
                                snap.lifecyclePhase,
                                snap.pssMb / 1024f,
                                snap.totalRamGb,
                                snap.thermalHeadroom,
                                snap.vlmBackend,
                                snap.vlmTokensPerSec
                            ),
                            style = lineStyle,
                            color = c.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = {
                                expanded = false
                                onHide()
                            }) {
                                Text("Hide", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                            TextButton(onClick = {
                                expanded = false
                                onOpenBench()
                            }) {
                                Text("Open Bench Suite →", style = MaterialTheme.typography.labelSmall, color = c.accent)
                            }
                        }
                    }
                }
            }
        }
    }
}
