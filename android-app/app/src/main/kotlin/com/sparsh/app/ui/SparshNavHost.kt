package com.sparsh.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sparsh.app.AppContainer
import com.sparsh.app.dev.TraceCollectorScreen
import com.sparsh.app.hud.TelemetryHudSheet
import com.sparsh.app.ui.calibration.CalibrationScreen
import com.sparsh.app.ui.exam.RombergScreen
import com.sparsh.app.ui.exam.SensoryExamScreen
import com.sparsh.app.ui.home.HomeScreen
import com.sparsh.app.ui.intake.IntakeScreen
import com.sparsh.app.ui.pdf.PdfPreviewScreen
import com.sparsh.app.ui.results.ResultsScreen
import kotlinx.coroutines.flow.SharedFlow

object Routes {
    const val HOME = "home"
    const val INTAKE = "intake"
    const val CALIBRATION = "calibration"
    const val SENSORY = "sensory"
    const val ROMBERG = "romberg"
    const val RESULTS = "results"
    const val RESULTS_VIEW = "results/{sessionId}"
    const val PDF = "pdf"
    const val TRACES = "traces"
}

@Composable
fun SparshNavHost(
    container: AppContainer,
    volumeResponses: SharedFlow<Boolean>,
    onBindVolumeCapture: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    var showHud by remember { mutableStateOf(false) }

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
            IntakeScreen(
                container = container,
                onOpenHud = { showHud = true },
                onBack = { navController.popBackStack() },
                onProceedCalibration = { navController.navigate(Routes.CALIBRATION) }
            )
        }

        composable(Routes.CALIBRATION) {
            CalibrationScreen(
                container = container,
                onOpenHud = { showHud = true },
                onBack = { navController.popBackStack() },
                onProceedSensory = { navController.navigate(Routes.SENSORY) }
            )
        }

        composable(Routes.SENSORY) {
            SensoryExamScreen(
                container = container,
                volumeResponses = volumeResponses,
                onBindVolumeCapture = onBindVolumeCapture,
                onOpenHud = { showHud = true },
                onBack = { navController.popBackStack() },
                onComplete = {
                    if (container.session.value.demoMode) {
                        navController.navigate(Routes.RESULTS) {
                            popUpTo(Routes.HOME)
                        }
                    } else {
                        navController.navigate(Routes.ROMBERG)
                    }
                }
            )
        }

        composable(Routes.ROMBERG) {
            RombergScreen(
                container = container,
                onOpenHud = { showHud = true },
                onBack = { navController.popBackStack() },
                onComplete = {
                    navController.navigate(Routes.RESULTS) {
                        popUpTo(Routes.HOME)
                    }
                }
            )
        }

        composable(Routes.RESULTS) {
            ResultsScreen(
                container = container,
                viewSessionId = null,
                onOpenHud = { showHud = true },
                onBackHome = {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                },
                onAddBalance = {
                    navController.navigate(Routes.ROMBERG)
                },
                onOpenPdfPreview = {
                    navController.navigate(Routes.PDF)
                }
            )
        }

        composable(
            route = Routes.RESULTS_VIEW,
            arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
        ) { backStackEntry ->
            val sid = backStackEntry.arguments?.getString("sessionId")
            ResultsScreen(
                container = container,
                viewSessionId = sid,
                onOpenHud = { showHud = true },
                onBackHome = { navController.popBackStack(Routes.HOME, inclusive = false) },
                onAddBalance = { navController.navigate(Routes.ROMBERG) },
                onOpenPdfPreview = { navController.navigate(Routes.PDF) }
            )
        }

        composable(Routes.PDF) {
            PdfPreviewScreen(
                container = container,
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
}
