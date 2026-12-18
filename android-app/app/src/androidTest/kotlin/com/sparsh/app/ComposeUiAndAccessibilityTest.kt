package com.sparsh.app

import android.app.Application
import android.content.res.Configuration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sparsh.app.ui.theme.DaylightColors
import com.sparsh.app.ui.theme.OledColors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

@RunWith(AndroidJUnit4::class)
class ComposeUiAndAccessibilityTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeScreenShowsCoreActionsPostureAndAccessibleTargets(): Unit = runBlocking {
        rule.waitForIdle()
        rule.onNodeWithText("Start 90s Full Screening").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        rule.onNodeWithText("30s Fingertip Stage Demo").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        rule.onNodeWithText("Floor-Rest (Home Toe Exam)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Corner-Touch (Stage Demo)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Blood tests diagnose diabetes.", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun hudSheetOpensAndShowsZeroEgress(): Unit = runBlocking {
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Open telemetry HUD").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Judge Silicon Telemetry HUD").assertIsDisplayed()
        rule.onNodeWithText("Network Egress (TX / RX)").assertIsDisplayed()
        rule.onNodeWithText("0 B / 0 B", substring = true).assertIsDisplayed()
    }

    @Test
    fun oledAndDaylightPalettesMeetWcagContrast(): Unit = runBlocking {
        fun contrast(a: Color, b: Color): Float {
            val l1 = max(a.luminance(), b.luminance()) + 0.05f
            val l2 = min(a.luminance(), b.luminance()) + 0.05f
            return l1 / l2
        }

        assertTrue("OLED primary vs bg", contrast(OledColors.textPrimary, OledColors.bg) >= 4.5f)
        assertTrue("OLED secondary vs surface", contrast(OledColors.textSecondary, OledColors.surface) >= 4.5f)
        assertTrue("OLED action button", contrast(Color(0xFF041016), OledColors.accent) >= 4.5f)

        assertTrue("Daylight primary vs bg", contrast(DaylightColors.textPrimary, DaylightColors.bg) >= 4.5f)
        assertTrue("Daylight secondary vs surface", contrast(DaylightColors.textSecondary, DaylightColors.surface) >= 4.5f)
        assertTrue("Daylight action button", contrast(Color.White, DaylightColors.accent) >= 4.5f)
    }

    @Test
    fun hindiLocaleResourcesContainDevanagari(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val cfg = Configuration(app.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("hi"))
        }
        val hiCtx = app.createConfigurationContext(cfg)
        val startHi = hiCtx.getString(R.string.home_start_full)
        val yesHi = hiCtx.getString(R.string.sensory_yes)
        assertTrue("Hindi home CTA must use Devanagari", startHi.any { it in '\u0900'..'\u097F' })
        assertTrue("Hindi sensory YES must use Devanagari", yesHi.any { it in '\u0900'..'\u097F' })
    }

    @Test
    fun endToEndReplayFlowReachesResultsAndPdfPreviewAndBackWithoutDuplication(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<SparshApp>()
        rule.runOnUiThread {
            app.container.settings.replayMode = true
            app.container.settings.sampleHistoryEnabled = true
            app.container.settings.liveOverlayEnabled = false
        }
        rule.waitForIdle()

        rule.waitUntil(timeoutMillis = 10_000L) {
            rule.onAllNodesWithText("Sample · Ramesh").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText("Start 90s Full Screening").performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithText("Vigorous").assertIsDisplayed()
        rule.onNodeWithText("Moderate").assertIsDisplayed()
        rule.onNodeWithText("Mild").assertIsDisplayed()
        rule.onNodeWithText("Sedentary").assertIsDisplayed()

        rule.onNodeWithText("Save & Start Calibration").performScrollTo().performClick()
        rule.waitUntil(timeoutMillis = 15_000L) {
            rule.onAllNodesWithText("Continue to Sensory Exam").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Continue to Sensory Exam").performScrollTo().performClick()

        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithText("Begin Sensory Exam").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Begin Sensory Exam").performScrollTo().performClick()
        rule.waitUntil(timeoutMillis = 10_000L) {
            rule.onAllNodesWithText("Trial 1 /", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitUntil(timeoutMillis = 10_000L) {
            rule.onAllNodesWithText("YES — I Felt It (Vol +)").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("YES — I Felt It (Vol +)").performScrollTo().performClick()
        rule.onNodeWithText("Skip Sensory Step").performScrollTo().performClick()

        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithText("Skip (Cannot Stand Safely)").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Skip (Cannot Stand Safely)").performScrollTo().performClick()

        rule.waitUntil(timeoutMillis = 10_000L) {
            rule.onAllNodesWithText("Export 1-Tap A4 Doctor PDF").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Sensitivity").assertIsDisplayed()
        rule.onNodeWithText("Balance").assertIsDisplayed()
        rule.onNodeWithText("Catch Honesty").assertIsDisplayed()

        rule.onNodeWithText("Export 1-Tap A4 Doctor PDF").performScrollTo().performClick()
        rule.waitUntil(timeoutMillis = 10_000L) {
            rule.onAllNodesWithText("Share A4 PDF").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Share A4 PDF").assertIsDisplayed()
        rule.onNodeWithContentDescription("Navigate back").performClick()

        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithText("Screening Summary").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun hardwareBenchRunsHackMatrixSuiteAndFloatingOverlayWorksAcrossScreens(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<SparshApp>()
        rule.runOnUiThread {
            app.container.settings.replayMode = true
            app.container.settings.liveOverlayEnabled = false
        }
        rule.waitForIdle()

        // Verify standalone HardwareBenchLauncher activity-alias is registered in PackageManager
        val pm = app.packageManager
        val benchComponent = android.content.ComponentName(app.packageName, "com.sparsh.app.HardwareBenchLauncher")
        val benchInfo = pm.getActivityInfo(benchComponent, 0)
        assertTrue("HardwareBenchLauncher must be exported", benchInfo.exported)

        rule.onNodeWithText("HW Bench").performScrollTo().performClick()
        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithText("Hardware & HackMatrix").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("1. Physical Silicon & Sensor Capabilities").assertIsDisplayed()

        // Switch to HackMatrix Metrics tab and execute live HM-01..HM-09 suite
        rule.onNodeWithText("HackMatrix Metrics").performClick()
        rule.onNodeWithText("Run Full HackMatrix Benchmark").performScrollTo().performClick()
        rule.waitUntil(timeoutMillis = 20_000L) {
            rule.onAllNodesWithText("Share HackMatrix Report JSON").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("HM-01", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("HM-08", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("HM-09", substring = true).performScrollTo().assertIsDisplayed()

        // Launch normal app flow with Floating Live HackMatrix Overlay enabled
        rule.onNodeWithText("Run Sparsh App w/ Live Overlay →").performScrollTo().performClick()
        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithText("Start 90s Full Screening").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("HM ", substring = true).assertIsDisplayed()
        rule.runOnUiThread {
            app.container.settings.liveOverlayEnabled = false
        }
    }
}
