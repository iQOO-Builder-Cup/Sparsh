package com.sparsh.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sparsh.ai.DeterministicCarePlan
import com.sparsh.app.AppContainer
import com.sparsh.app.dev.TraceCollectorScreen
import com.sparsh.app.hud.TelemetryHudSheet
import com.sparsh.app.ui.calibration.CalibrationScreen
import com.sparsh.app.ui.common.StopScreeningDialog
import com.sparsh.app.ui.exam.RombergScreen
import com.sparsh.app.ui.exam.SensoryExamScreen
import com.sparsh.app.ui.home.HomeScreen
import com.sparsh.app.ui.intake.IntakeScreen
import com.sparsh.app.ui.pdf.PdfPreviewScreen
import com.sparsh.app.ui.results.ResultsScreen
import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.FusionInputs
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PriorExam
import com.sparsh.dsp.model.SensoryExamResult
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.util.UUID

object Routes {
    const val HOME = "home"
    const val INTAKE = "intake"
    const val CALIBRATION = "calibration"
    const val SENSORY = "sensory"
    const val ROMBERG = "romberg"
    const val RESULTS_VIEW = "results/{sessionId}"
    const val PDF_VIEW = "pdf/{sessionId}"
    const val TRACES = "traces"
}

@Composable
fun SparshNavHost(
    container: AppContainer,
    volumeResponses: SharedFlow<Boolean>,
    onBindVolumeCapture: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    var showHud by remember { mutableStateOf(false) }
    var showStopConfirm by remember { mutableStateOf(false) }

    suspend fun finalizeAndNavigateToResults() {
        container.lifecycle.closePhaseA {
            container.releasePhaseAHardware()
        }
        val currentSess = container.session.value
        val pid = currentSess.profileId ?: container.settings.activeProfileId ?: run {
            navController.popBackStack(Routes.HOME, inclusive = false)
            return
        }
        val loadedProfile = container.reports.getProfile(pid) ?: run {
            navController.popBackStack(Routes.HOME, inclusive = false)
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
            navController.navigate("results/${built.sessionId}") {
                popUpTo(Routes.HOME) { inclusive = false }
            }
        } else {
            navController.popBackStack(Routes.HOME, inclusive = false)
        }
    }

    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                container = container,
                onOpenHud = { showHud = true },
                onStartIntake = { navController.navigate(Routes.INTAKE) },
                onStartQuickDemo = { hasCachedCal ->
                    if (hasCachedCal) {
                        navController.navigate(Routes.SENSORY)
                    } else {
                        navController.navigate(Routes.CALIBRATION)
                    }
                },
                onViewReport = { sid -> navController.navigate("results/$sid") }
            )
        }

        composable(Routes.INTAKE) {
            BackHandler { showStopConfirm = true }
            IntakeScreen(
                container = container,
                onOpenHud = { showHud = true },
                onBack = { showStopConfirm = true },
                onProceedCalibration = { navController.navigate(Routes.CALIBRATION) }
            )
        }

        composable(Routes.CALIBRATION) {
            BackHandler { showStopConfirm = true }
            CalibrationScreen(
                container = container,
                onOpenHud = { showHud = true },
                onBack = { showStopConfirm = true },
                onProceedSensory = { navController.navigate(Routes.SENSORY) }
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
                onComplete = {
                    if (container.session.value.demoMode) {
                        scope.launch { finalizeAndNavigateToResults() }
                    } else {
                        navController.navigate(Routes.ROMBERG)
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

        composable(
            route = Routes.RESULTS_VIEW,
            arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
        ) { backStackEntry ->
            val sid = backStackEntry.arguments?.getString("sessionId") ?: ""
            ResultsScreen(
                container = container,
                sessionId = sid,
                onOpenHud = { showHud = true },
                onBackHome = {
                    scope.launch {
                        container.coPilot.release()
                        navController.popBackStack(Routes.HOME, inclusive = false)
                    }
                },
                onAddBalance = {
                    navController.navigate(Routes.ROMBERG)
                },
                onOpenPdfPreview = { repId ->
                    navController.navigate("pdf/$repId")
                }
            )
        }

        composable(
            route = Routes.PDF_VIEW,
            arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
        ) { backStackEntry ->
            val sid = backStackEntry.arguments?.getString("sessionId") ?: ""
            PdfPreviewScreen(
                container = container,
                sessionId = sid,
                onOpenHud = { showHud = true },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.TRACES) {
            TraceCollectorScreen(
                container = container,
                onBack = { navController.popBackStack() }
            )
        }
    }

    if (showHud) {
        TelemetryHudSheet(
            container = container,
            onDismiss = { showHud = false },
            onOpenTraceCollector = { navController.navigate(Routes.TRACES) }
        )
    }

    if (showStopConfirm) {
        StopScreeningDialog(
            onConfirmStop = {
                showStopConfirm = false
                scope.launch {
                    container.releasePhaseAHardware()
                    container.lifecycle.resetToIdle()
                    navController.popBackStack(Routes.HOME, inclusive = false)
                }
            },
            onDismiss = { showStopConfirm = false }
        )
    }
}
