package com.sparsh.app

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
}
