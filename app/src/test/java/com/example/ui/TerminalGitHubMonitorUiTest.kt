package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.core.security.SarahSettingsState
import com.example.integrations.GitHubMonitorPhase
import com.example.integrations.GitHubMonitorSnapshot
import com.example.integrations.GitHubMonitoredRepoDigest
import com.example.ui.screens.TerminalScreen
import com.example.ui.theme.SarahTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TerminalGitHubMonitorUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun terminalScreen_githubMonitorBar_displaysWatchedReposDispatchesWatchPollAndDigest() {
        val watchedCalls = mutableListOf<String>()
        val unwatchedCalls = mutableListOf<String>()
        val executedCommands = mutableListOf<String>()
        var pollClicked = false
        var serviceToggled = false

        val snapshot = GitHubMonitorSnapshot(
            phase = GitHubMonitorPhase.IDLE,
            isMonitoring = false,
            intervalSeconds = 300,
            watchedRepos = listOf("acme/sarah"),
            digests = mapOf(
                "acme/sarah" to GitHubMonitoredRepoDigest(
                    fullName = "acme/sarah",
                    openIssuesCount = 3,
                    closedIssuesCount = 5,
                    recentIssues = emptyList(),
                    openPrsCount = 2,
                    mergedPrsCount = 4,
                    draftPrsCount = 1,
                    closedUnmergedPrsCount = 0,
                    recentPullRequests = emptyList(),
                    topContributors = emptyList(),
                    topLabels = emptyList(),
                    targetBranches = listOf("main"),
                    cursorSignature = "sig",
                    hasNewActivity = true,
                    newActivityNote = "NEW ACTIVITY DETECTED",
                    triplesLearned = 2,
                    fetchedAtMs = 1000L,
                    latencyMs = 45L,
                    terminalSummary = "digest"
                )
            ),
            lastSummaryHeadline = "acme/sarah: 3 open issues • 2 open / 4 merged PRs"
        )

        composeRule.setContent {
            SarahTheme {
                TerminalScreen(
                    history = emptyList(),
                    settings = SarahSettingsState(),
                    githubMonitorState = snapshot,
                    onWatchGithubRepo = { watchedCalls.add(it) },
                    onUnwatchGithubRepo = { unwatchedCalls.add(it) },
                    onPollGithubMonitor = { pollClicked = true },
                    onToggleGithubMonitor = { serviceToggled = true },
                    onExecuteCommand = { executedCommands.add(it) },
                    onUpdateConfig = { _, _ -> }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("terminal_github_monitor_bar").assertIsDisplayed()
        composeRule.onNodeWithText("GH Monitor").assertIsDisplayed()
        composeRule.onNodeWithText("1 WATCHED").assertIsDisplayed()

        // Quick poll directly from collapsed strip
        composeRule.onNodeWithTag("terminal_gh_poll_button").performClick()
        composeRule.waitForIdle()
        assertTrue(pollClicked)

        // Expand interactive monitor drawer
        composeRule.onNodeWithTag("terminal_gh_monitor_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("terminal_gh_monitor_headline").assertIsDisplayed()
        composeRule.onNodeWithText("acme/sarah: 3 open issues • 2 open / 4 merged PRs").assertIsDisplayed()

        // Tap watched repo chip -> runs summary directly in terminal
        composeRule.onNodeWithTag("terminal_gh_watched_chip_acme/sarah").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("github monitor summary acme/sarah"), executedCommands)

        // Watch a new repo via inline input
        composeRule.onNodeWithTag("terminal_gh_repo_input").performTextInput("square/retrofit")
        composeRule.onNodeWithTag("terminal_gh_watch_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("square/retrofit"), watchedCalls)

        // Toggle auto-monitor service & unwatch existing chip
        composeRule.onNodeWithTag("terminal_gh_service_toggle").performClick()
        composeRule.onNodeWithTag("terminal_gh_unwatch_acme/sarah").performClick()
        composeRule.waitForIdle()
        assertTrue(serviceToggled)
        assertEquals(listOf("acme/sarah"), unwatchedCalls)
    }
}
