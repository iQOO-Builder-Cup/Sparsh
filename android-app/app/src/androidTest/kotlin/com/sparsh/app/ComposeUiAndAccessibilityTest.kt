package com.sparsh.app

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposeUiAndAccessibilityTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeScreenShowsCoreActionsPostureAndAccessibleTargets(): Unit = runBlocking {
        rule.waitForIdle()
        rule.onNodeWithText("Start 90s Full Screening").assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        rule.onNodeWithText("30s Fingertip Stage Demo").assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        rule.onNodeWithText("Floor-Rest (Home Toe Exam)").assertIsDisplayed()
        rule.onNodeWithText("Corner-Touch (Stage Demo)").assertIsDisplayed()
        rule.onNodeWithText("Blood tests diagnose diabetes.", substring = true).assertIsDisplayed()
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
    fun endToEndReplayFlowReachesResultsAndPdfPreview(): Unit = runBlocking {
        rule.waitForIdle()
        // Wait until Sample · Ramesh profile finishes auto-seeding
        rule.waitUntil(timeoutMillis = 10_000L) {
            rule.onAllNodesWithText("Enable Replay Mode").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Enable Replay Mode").performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithText("Start 90s Full Screening").performScrollTo().performClick()
        rule.waitForIdle()

        // Verify all 4 activity chips are untruncated on IntakeScreen
        rule.onNodeWithText("Vigorous").assertIsDisplayed()
        rule.onNodeWithText("Moderate").assertIsDisplayed()
        rule.onNodeWithText("Mild").assertIsDisplayed()
        rule.onNodeWithText("Sedentary").assertIsDisplayed()

        rule.onNodeWithText("Save & Start Calibration").performScrollTo().performClick()
        rule.waitUntil(timeoutMillis = 15_000L) {
            rule.onAllNodesWithText("Continue to Sensory Exam").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Continue to Sensory Exam").performClick()

        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithText("Skip Sensory Step").fetchSemanticsNodes().isNotEmpty()
        }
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
    }
}
