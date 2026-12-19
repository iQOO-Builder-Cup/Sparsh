package com.sparsh.app.ui

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sparsh.ai.DeterministicCarePlan
import com.sparsh.app.AppContainer
import com.sparsh.app.bench.HardwareBenchScreen
import com.sparsh.app.bench.LiveMetricsOverlay
import com.sparsh.app.dev.TraceCollectorScreen
import com.sparsh.app.hud.TelemetryHudSheet
import com.sparsh.app.ui.calibration.CalibrationScreen
import com.sparsh.app.ui.common.MotionTokens
import com.sparsh.app.ui.common.StopScreeningDialog
import com.sparsh.app.ui.common.rememberReducedMotion
import com.sparsh.app.ui.components.BottomNavTab
import com.sparsh.app.ui.components.QuickActionFabSheet
import com.sparsh.app.ui.components.SparshFloatingBottomBar
import com.sparsh.app.ui.components.SparshSplashOverlay
import com.sparsh.app.ui.components.SparshSplashState
import com.sparsh.app.ui.exam.PlantarVisionScreen
import com.sparsh.app.ui.exam.RombergScreen
import com.sparsh.app.ui.exam.SensoryExamScreen
import com.sparsh.app.ui.guide.GuideScreen
import com.sparsh.app.ui.history.HistoryScreen
import com.sparsh.app.ui.home.HomeScreen
import com.sparsh.app.ui.intake.IntakeScreen
import com.sparsh.app.ui.pdf.PdfPreviewScreen
import com.sparsh.app.ui.results.ResultsScreen
import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.FusionInputs
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PriorExam
import com.sparsh.dsp.model.SensoryExamResult
import com.sparsh.vault.SampleHistorySeeder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

object Routes {
    const val HOME = "home"
    const val HISTORY = "history"
    const val GUIDE = "guide"
    const val INTAKE = "intake"
    const val CALIBRATION = "calibration"
    const val SENSORY = "sensory"
    const val ROMBERG = "romberg"
    const val PLANTAR = "plantar"
    const val RESULTS_VIEW = "results/{sessionId}"
    const val PDF_VIEW = "pdf/{sessionId}"
    const val TRACES = "traces"
    const val HW_BENCH = "hw_bench"
    const val HW_BENCH_ROUTE = "hw_bench?card={card}"

    fun hwBenchRoute(card: Int = 0): String = if (card > 0) "hw_bench?card=$card" else HW_BENCH
}

@Composable
fun SparshNavHost(
    container: AppContainer,
    volumeResponses: SharedFlow<Boolean>,
    onBindVolumeCapture: (Boolean) -> Unit,
    initialRoute: String = Routes.HOME,
    externalRoute: String? = null,
    onExternalRouteConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: initialRoute

    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val liveOverlay by container.settings.liveOverlayFlow.collectAsState()
    val replayMode by container.settings.replayModeFlow.collectAsState()
    val verifiedOverrideRaw by container.settings.verifiedHapticOverrideFlow.collectAsState()
    var showHud by remember { mutableStateOf(false) }
    var showQuickSheet by remember { mutableStateOf(false) }
    var showStopConfirm by remember { mutableStateOf(false) }
    var showColdSplash by remember {
        mutableStateOf(initialRoute == Routes.HOME && SparshSplashState.consumeShouldShow())
    }

    val activeProfileId by container.settings.activeProfileIdFlow.collectAsState()
    val isSampleSelected = activeProfileId == SampleHistorySeeder.SAMPLE_PROFILE_ID
    val svptEnabled = remember(replayMode, verifiedOverrideRaw, isSampleSelected) {
        replayMode || isSampleSelected || container.isSvptSupportedLive()
    }

    val activeBottomTab: BottomNavTab? = when (currentRoute) {
        Routes.HOME -> BottomNavTab.HOME
        Routes.HISTORY -> BottomNavTab.HISTORY
        Routes.GUIDE -> BottomNavTab.GUIDE
        Routes.HW_BENCH, Routes.HW_BENCH_ROUTE -> BottomNavTab.BENCH
        else -> null
    }

    fun runOnMain(block: () -> Unit) {
        val t0 = SystemClock.elapsedRealtime()
        val wrapped = {
            block()
            container.telemetry.recordRouteLatencyMs(SystemClock.elapsedRealtime() - t0)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            wrapped()
        } else {
            mainHandler.post(wrapped)
        }
    }

    fun navigateTopTab(tab: BottomNavTab) {
        val dest = when (tab) {
            BottomNavTab.HOME -> Routes.HOME
            BottomNavTab.HISTORY -> Routes.HISTORY
            BottomNavTab.GUIDE -> Routes.GUIDE
            BottomNavTab.BENCH -> Routes.hwBenchRoute(0)
        }
        runOnMain {
            navController.navigate(dest) {
                popUpTo(Routes.HOME) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    LaunchedEffect(externalRoute) {
        val target = externalRoute ?: return@LaunchedEffect
        runOnMain {
            navController.navigate(target) {
                launchSingleTop = true
            }
        }
        onExternalRouteConsumed()
    }

    suspend fun finalizeAndNavigateToResults() {
        container.lifecycle.closePhaseA {
            container.releasePhaseAHardware()
        }
        val currentSess = container.session.value
        val pid = currentSess.profileId ?: container.settings.activeProfileId ?: run {
            withContext(Dispatchers.Main.immediate) { navController.popBackStack(Routes.HOME, inclusive = false) }
            return
        }
        val loadedProfile = container.reports.getProfile(pid) ?: run {
            withContext(Dispatchers.Main.immediate) { navController.popBackStack(Routes.HOME, inclusive = false) }
            return
        }

        // If user came back via "Add Balance Check" from a quick demo report, replace the temp report cleanly
        val tempPreBalanceId = currentSess.activeReportId
        if (currentSess.demoMode && currentSess.romberg != null && tempPreBalanceId != null) {
            container.reports.deleteReport(tempPreBalanceId)
        }

        val nowMs = System.currentTimeMillis()
        val sensory = currentSess.sensory ?: SensoryExamResult.incomplete(
            site = currentSess.site,
            posture = currentSess.posture
        )
        val prior = container.reports.trendSnapshot(pid, nowMs).map {
            PriorExam(it.timestampMs, it.provisionalVeqv, ExamSite.HALLUX_RIGHT, it.reliabilityGrade, it.isSampleRecord)
        }
        val fusionInputs = FusionInputs(
            profile = loadedProfile,
            sensory = sensory,
            romberg = currentSess.romberg,
            priorExams = prior,
            nowMs = nowMs
        )
        val core = ClinicalFusion.evaluate(fusionInputs)
        val templatePlan = DeterministicCarePlan.render(core, core.borderlineSensory)
        val calJson = currentSess.calibration?.let { container.calibrationSummaryJson(it) } ?: "{}"
        val sid = UUID.randomUUID().toString()
        val assembled = ClinicalFusion.assemble(
            sessionId = sid,
            inputs = fusionInputs,
            core = core,
            carePlan = templatePlan,
            calibrationSummaryJson = calJson,
            telemetrySnapshotJson = container.telemetry.state.value.toCompactJson(),
            symptomChips = emptyList()
        )
        if (assembled is Outcome.Ok) {
            val built = assembled.value
            container.reports.insertReport(built)
            container.updateSession { it.copy(activeReport = built, activeReportId = built.sessionId) }
            withContext(Dispatchers.Main.immediate) {
                navController.navigate("results/${built.sessionId}") {
                    popUpTo(Routes.HOME) { inclusive = false }
                }
            }
        } else {
            withContext(Dispatchers.Main.immediate) {
                navController.popBackStack(Routes.HOME, inclusive = false)
            }
        }
    }

    val reducedMotion = rememberReducedMotion()
    val anyModalOpen = showQuickSheet || showHud || showStopConfirm
    val view = LocalView.current
    DisposableEffect(view, showColdSplash) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = !showColdSplash
        onDispose {
            controller?.isAppearanceLightStatusBars = true
        }
    }
    val backdropScale by animateFloatAsState(
        targetValue = if (anyModalOpen && !reducedMotion) 0.945f else 1f,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 340f),
        label = "ios_sheet_backdrop_scale"
    )
    val backdropCorner by animateDpAsState(
        targetValue = if (anyModalOpen && !reducedMotion) 24.dp else 0.dp,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 360f),
        label = "ios_sheet_backdrop_corner"
    )
    val backdropOffsetY by animateDpAsState(
        targetValue = if (anyModalOpen && !reducedMotion) 8.dp else 0.dp,
        animationSpec = if (reducedMotion) tween(1) else MotionTokens.fluidSpring(stiffness = 340f),
        label = "ios_sheet_backdrop_y"
    )

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFFD2D9E4))) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = backdropScale
                    scaleY = backdropScale
                    translationY = backdropOffsetY.toPx()
                    shape = RoundedCornerShape(backdropCorner)
                    clip = backdropCorner.value > 0.5f
                }
        ) {
        NavHost(
            navController = navController,
            startDestination = initialRoute,
            enterTransition = {
                if (reducedMotion) {
                    fadeIn(tween(140))
                } else {
                    fadeIn(tween(220, easing = MotionTokens.EaseOut)) +
                        slideInHorizontally(
                            animationSpec = MotionTokens.fluidSpring<IntOffset>(stiffness = 380f),
                            initialOffsetX = { (it * 0.22f).toInt() }
                        )
                }
            },
            exitTransition = {
                if (reducedMotion) {
                    fadeOut(tween(100))
                } else {
                    fadeOut(tween(180, easing = MotionTokens.EaseOut)) +
                        slideOutHorizontally(
                            animationSpec = MotionTokens.fluidSpring<IntOffset>(stiffness = 380f),
                            targetOffsetX = { -(it * 0.14f).toInt() }
                        )
                }
            },
            popEnterTransition = {
                if (reducedMotion) {
                    fadeIn(tween(140))
                } else {
                    fadeIn(tween(200, easing = MotionTokens.EaseOut)) +
                        slideInHorizontally(
                            animationSpec = MotionTokens.fluidSpring<IntOffset>(stiffness = 380f),
                            initialOffsetX = { -(it * 0.14f).toInt() }
                        )
                }
            },
            popExitTransition = {
                if (reducedMotion) {
                    fadeOut(tween(100))
                } else {
                    fadeOut(tween(160, easing = MotionTokens.EaseOut)) +
                        slideOutHorizontally(
                            animationSpec = MotionTokens.fluidSpring<IntOffset>(stiffness = 380f),
                            targetOffsetX = { (it * 0.24f).toInt() }
                        )
                }
            }
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    container = container,
                    onOpenHud = { showHud = true },
                    onStartIntake = { runOnMain { navController.navigate(Routes.INTAKE) } },
                    onStartQuickDemo = { hasCachedCal, skipToBalance ->
                        runOnMain {
                            when {
                                skipToBalance -> navController.navigate(Routes.ROMBERG)
                                hasCachedCal -> navController.navigate(Routes.SENSORY)
                                else -> navController.navigate(Routes.CALIBRATION)
                            }
                        }
                    },
                    onViewReport = { sid -> runOnMain { navController.navigate("results/$sid") } },
                    onOpenHistory = { navigateTopTab(BottomNavTab.HISTORY) },
                    onOpenGuide = { navigateTopTab(BottomNavTab.GUIDE) },
                    onOpenBench = {
                        runOnMain {
                            navController.navigate(Routes.hwBenchRoute(0)) { launchSingleTop = true }
                        }
                    },
                    onOpenBenchProbe = {
                        runOnMain {
                            navController.navigate(Routes.hwBenchRoute(2)) { launchSingleTop = true }
                        }
                    },
                    onOpenPlantar = {
                        runOnMain {
                            navController.navigate(Routes.PLANTAR) { launchSingleTop = true }
                        }
                    }
                )
            }

            composable(Routes.HISTORY) {
                HistoryScreen(
                    container = container,
                    onOpenHud = { showHud = true },
                    onOpenReport = { sid -> runOnMain { navController.navigate("results/$sid") } },
                    onStartScreening = { runOnMain { navController.navigate(Routes.INTAKE) } }
                )
            }

            composable(Routes.GUIDE) {
                GuideScreen(
                    container = container,
                    onOpenHud = { showHud = true },
                    onOpenBenchProbe = {
                        runOnMain {
                            navController.navigate(Routes.hwBenchRoute(2)) { launchSingleTop = true }
                        }
                    }
                )
            }

            composable(Routes.INTAKE) {
                BackHandler { showStopConfirm = true }
                IntakeScreen(
                    container = container,
                    onOpenHud = { showHud = true },
                    onBack = { showStopConfirm = true },
                    onProceedCalibration = {
                        val isSample = container.settings.activeProfileId == SampleHistorySeeder.SAMPLE_PROFILE_ID
                        val skipSvpt = !isSample && !container.isReplayEffective() && !container.isSvptSupportedLive()
                        runOnMain {
                            if (skipSvpt) {
                                navController.navigate(Routes.ROMBERG)
                            } else {
                                navController.navigate(Routes.CALIBRATION)
                            }
                        }
                    }
                )
            }

            composable(Routes.CALIBRATION) {
                BackHandler { showStopConfirm = true }
                CalibrationScreen(
                    container = container,
                    onOpenHud = { showHud = true },
                    onBack = { showStopConfirm = true },
                    onProceedSensory = { runOnMain { navController.navigate(Routes.SENSORY) } }
                )
            }

            composable(Routes.SENSORY) {
                BackHandler { showStopConfirm = true }
                SensoryExamScreen(
                    container = container,
                    volumeResponses = volumeResponses,
                    onBindVolumeCapture = onBindVolumeCapture,
                    onOpenHud = { showHud = true },
                    onBack = { showStopConfirm = true },
                    onRedirectCalibration = {
                        runOnMain {
                            navController.navigate(Routes.CALIBRATION) {
                                popUpTo(Routes.SENSORY) { inclusive = true }
                            }
                        }
                    },
                    onComplete = {
                        if (container.session.value.demoMode) {
                            scope.launch { finalizeAndNavigateToResults() }
                        } else {
                            runOnMain { navController.navigate(Routes.ROMBERG) }
                        }
                    }
                )
            }

            composable(Routes.ROMBERG) {
                BackHandler { showStopConfirm = true }
                RombergScreen(
                    container = container,
                    onOpenHud = { showHud = true },
                    onBack = { showStopConfirm = true },
                    onComplete = {
                        scope.launch { finalizeAndNavigateToResults() }
                    }
                )
            }

            composable(Routes.PLANTAR) {
                PlantarVisionScreen(
                    container = container,
                    activeProfileName = if (isSampleSelected) "Sample · Ramesh" else null,
                    onOpenHud = { showHud = true },
                    onBack = { runOnMain { navController.popBackStack() } },
                    onComplete = { result ->
                        if (result != null) {
                            container.updateSession { it.copy(plantarVision = result) }
                        }
                        runOnMain { navController.popBackStack() }
                    }
                )
            }

            composable(
                route = Routes.RESULTS_VIEW,
                arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
            ) { backStackEntryArg ->
                val sid = backStackEntryArg.arguments?.getString("sessionId") ?: ""
                ResultsScreen(
                    container = container,
                    sessionId = sid,
                    onOpenHud = { showHud = true },
                    onBackHome = {
                        scope.launch {
                            container.coPilot.release()
                            withContext(Dispatchers.Main.immediate) {
                                navController.popBackStack(Routes.HOME, inclusive = false)
                            }
                        }
                    },
                    onAddBalance = {
                        runOnMain { navController.navigate(Routes.ROMBERG) }
                    },
                    onOpenPdfPreview = { repId ->
                        runOnMain { navController.navigate("pdf/$repId") }
                    }
                )
            }

            composable(
                route = Routes.PDF_VIEW,
                arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
            ) { backStackEntryArg ->
                val sid = backStackEntryArg.arguments?.getString("sessionId") ?: ""
                PdfPreviewScreen(
                    container = container,
                    sessionId = sid,
                    onOpenHud = { showHud = true },
                    onBack = { runOnMain { navController.popBackStack() } }
                )
            }

            composable(Routes.TRACES) {
                TraceCollectorScreen(
                    container = container,
                    onBack = { runOnMain { navController.popBackStack() } }
                )
            }

            composable(
                route = Routes.HW_BENCH_ROUTE,
                arguments = listOf(navArgument("card") { type = NavType.IntType; defaultValue = 0 })
            ) { backStackEntryArg ->
                val targetCard = backStackEntryArg.arguments?.getInt("card") ?: 0
                HardwareBenchScreen(
                    container = container,
                    volumeResponses = volumeResponses,
                    onBindVolumeCapture = onBindVolumeCapture,
                    onOpenHud = { showHud = true },
                    onOpenTraceCollector = { runOnMain { navController.navigate(Routes.TRACES) } },
                    onLaunchAppWithOverlay = {
                        runOnMain {
                            navController.navigate(Routes.HOME) {
                                popUpTo(0) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    },
                    onBack = {
                        runOnMain {
                            if (!navController.popBackStack()) {
                                navController.navigate(Routes.HOME) {
                                    popUpTo(0) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        }
                    },
                    initialScrollToCard = targetCard
                )
            }
        }

        if (activeBottomTab != null) {
            SparshFloatingBottomBar(
                activeTab = activeBottomTab,
                onSelectTab = { navigateTopTab(it) },
                onCenterFabClick = { showQuickSheet = true },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        if (liveOverlay) {
            LiveMetricsOverlay(
                container = container,
                bottomOffsetDp = if (activeBottomTab != null) 94.dp else 8.dp,
                onOpenBench = {
                    runOnMain {
                        navController.navigate(Routes.HW_BENCH) { launchSingleTop = true }
                    }
                },
                onHide = { container.settings.liveOverlayEnabled = false }
            )
        }
        }
    }

    if (showQuickSheet) {
        QuickActionFabSheet(
            svptEnabled = svptEnabled,
            onStartFull = {
                val sessionReplay = container.settings.activeProfileId == SampleHistorySeeder.SAMPLE_PROFILE_ID && !container.isSvptSupportedLive()
                container.resetExamOutputs(keepCalibration = !sessionReplay && !container.session.value.useReplayHal)
                container.updateSession {
                    it.copy(
                        profileId = container.settings.activeProfileId ?: it.profileId,
                        demoMode = false,
                        useReplayHal = sessionReplay,
                        calibration = it.calibration?.takeIf { c -> !sessionReplay && !container.session.value.useReplayHal }
                    )
                }
                runOnMain { navController.navigate(Routes.INTAKE) }
            },
            onStartDemo = {
                scope.launch {
                    val isSample = container.settings.activeProfileId == SampleHistorySeeder.SAMPLE_PROFILE_ID
                    val sessionReplay = isSample && !container.isSvptSupportedLive()
                    val willReplay = container.settings.replayMode || sessionReplay
                    val skipToBalance = !willReplay && !container.isSvptSupportedLive()
                    container.resetExamOutputs(keepCalibration = false)
                    container.updateSession {
                        it.copy(
                            profileId = container.settings.activeProfileId ?: it.profileId,
                            site = ExamSite.FINGERTIP_DEMO,
                            posture = ExamPosture.CORNER_TOUCH_DEMO,
                            demoMode = true,
                            useReplayHal = sessionReplay,
                            calibration = null
                        )
                    }
                    if (skipToBalance) {
                        runOnMain { navController.navigate(Routes.ROMBERG) }
                    } else {
                        val calKey = container.calibrationDeviceKey()
                        val cached = container.reports.latestValidCalibration(deviceModel = calKey)
                            ?.takeIf { container.isCalibrationValidForCurrentHal(it) }
                        container.updateSession { it.copy(calibration = cached) }
                        runOnMain {
                            if (cached != null) navController.navigate(Routes.SENSORY)
                            else navController.navigate(Routes.CALIBRATION)
                        }
                    }
                }
            },
            onStartBalanceOnly = {
                container.resetExamOutputs(keepCalibration = false)
                container.updateSession {
                    it.copy(
                        profileId = container.settings.activeProfileId ?: it.profileId,
                        demoMode = false,
                        useReplayHal = false
                    )
                }
                runOnMain { navController.navigate(Routes.ROMBERG) }
            },
            onRunProbe = {
                runOnMain {
                    navController.navigate(Routes.hwBenchRoute(2)) { launchSingleTop = true }
                }
            },
            onDismiss = { showQuickSheet = false }
        )
    }

    if (showHud) {
        TelemetryHudSheet(
            container = container,
            onDismiss = { showHud = false },
            onOpenTraceCollector = { runOnMain { navController.navigate(Routes.TRACES) } },
            onOpenHardwareBench = {
                runOnMain {
                    navController.navigate(Routes.HW_BENCH) { launchSingleTop = true }
                }
            }
        )
    }

    if (showStopConfirm) {
        StopScreeningDialog(
            onConfirmStop = {
                showStopConfirm = false
                scope.launch {
                    container.releasePhaseAHardware()
                    container.lifecycle.resetToIdle()
                    withContext(Dispatchers.Main.immediate) {
                        navController.popBackStack(Routes.HOME, inclusive = false)
                    }
                }
            },
            onDismiss = { showStopConfirm = false }
        )
    }

    SparshSplashOverlay(
        visible = showColdSplash,
        onFinished = { showColdSplash = false }
    )
}
