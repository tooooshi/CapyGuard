package com.sentinel.edge.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end Compose UI instrumentation tests for CapyGuard.
 * Runs on an Android Emulator in CI via `connectedDebugAndroidTest`.
 */
@RunWith(AndroidJUnit4::class)
class SentinelDashboardInstrumentedTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun dashboardLoadsAndRunsSevenPointSelfTest() {
        // Navigate to the Advanced tab where Self-Test & Simulator live
        composeTestRule.onNodeWithText("Advanced").performClick()

        // Scroll the LazyColumn to the self-test card and tap it
        composeTestRule
            .onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Run 7-Point Self-Test"))

        val selfTestButton = composeTestRule.onNodeWithText("Run 7-Point Self-Test")
        selfTestButton.assertIsDisplayed()
        selfTestButton.performClick()

        // Wait for the async 7-point self-test coroutine to render results
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule
                .onAllNodesWithText("7. Local DNS Sinkhole Rules", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        // Scroll down to ensure expanded self-test result rows are visible on screen
        composeTestRule
            .onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("7. Local DNS Sinkhole Rules", substring = true))

        composeTestRule
            .onNodeWithText("6. Night Owl Schedule Math", substring = true)
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText("7. Local DNS Sinkhole Rules", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun simulateIgBikiniBlockTriggersFeedbackDialog() {
        // Navigate to the Advanced tab where Self-Test & Simulator live
        composeTestRule.onNodeWithText("Advanced").performClick()

        composeTestRule
            .onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Simulate IG Bikini Block"))

        val simButton = composeTestRule.onNodeWithText("Simulate IG Bikini Block")
        simButton.assertIsDisplayed()
        simButton.performClick()

        // Verify the simulated block feedback dialog opens
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule
                .onAllNodes(hasText("Simulated IG Feed Post", substring = true))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun openScriptureReaderFromDashboardLoadsProverbs() {
        composeTestRule
            .onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("📖 Read Now"))

        composeTestRule
            .onNodeWithText("📖 Read Now")
            .performScrollTo()
            .performClick()

        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithText("📖 Scripture Gate", substring = true)
            .assertExists()

        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule
                .onAllNodes(hasText("Proverbs", substring = true))
                .fetchSemanticsNodes()
                .isNotEmpty() ||
                composeTestRule
                    .onAllNodes(hasText("Unable to load Scripture", substring = true))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
        }
        val errNodes = composeTestRule
            .onAllNodes(hasText("Unable to load Scripture", substring = true))
            .fetchSemanticsNodes()
        if (errNodes.isNotEmpty()) {
            throw AssertionError("Reader showed error: ${errNodes.first().config}")
        }
        composeTestRule
            .onNodeWithText("Proverbs", substring = true)
            .assertExists()
    }
}
