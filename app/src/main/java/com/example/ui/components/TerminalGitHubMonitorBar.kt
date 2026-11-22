package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.integrations.GitHubMonitorPhase
import com.example.integrations.GitHubMonitorSnapshot
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface

/**
 * Interactive GitHub Repository Monitor bar embedded directly inside the Sarah Terminal interface.
 *
 * Displays live monitor service state (`ACTIVE` / `POLLING` / `IDLE` / `BLOCKED`), allows adding/removing
 * `owner/repo` targets, toggling periodic background polling, and streaming combined Issue & PR digests
 * directly into the terminal output history.
 */
@Composable
fun TerminalGitHubMonitorBar(
    monitorState: GitHubMonitorSnapshot,
    accentColor: Color,
    onWatchRepo: (String) -> Unit,
    onUnwatchRepo: (String) -> Unit,
    onPollNow: () -> Unit,
    onToggleMonitoring: () -> Unit,
    onSummarizeRepoInTerminal: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var repoInput by remember { mutableStateOf("") }

    val statusColor = when (monitorState.phase) {
        GitHubMonitorPhase.MONITORING -> EmeraldHealthy
        GitHubMonitorPhase.POLLING -> AmberSecondary
        GitHubMonitorPhase.BLOCKED -> CoralPrimary
        GitHubMonitorPhase.ERROR -> CrimsonAlert
        GitHubMonitorPhase.IDLE -> if (monitorState.watchedRepos.isNotEmpty()) CyanTertiary else GraphiteBorder
    }

    val statusLabel = when {
        monitorState.isPolling -> "POLLING"
        monitorState.phase == GitHubMonitorPhase.BLOCKED -> "BLOCKED"
        monitorState.isMonitoring -> "LIVE ${monitorState.intervalSeconds}s"
        monitorState.watchedRepos.isNotEmpty() -> "${monitorState.watchedRepos.size} WATCHED"
        else -> "IDLE"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CarbonSurface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("terminal_github_monitor_bar")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { expanded = !expanded }
                        .padding(vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = "GitHub repository monitor",
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "GH Monitor",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    StatusPill(label = statusLabel, color = statusColor)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = accentColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(enabled = !monitorState.isPolling, onClick = onPollNow)
                            .testTag("terminal_gh_poll_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Poll watched repositories",
                                tint = accentColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Poll",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = accentColor
                            )
                        }
                    }

                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("terminal_gh_monitor_toggle")
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "Collapse GitHub monitor" else "Expand GitHub monitor",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    Text(
                        text = monitorState.lastSummaryHeadline,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = if (monitorState.lastError != null) CrimsonAlert else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("terminal_gh_monitor_headline")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = repoInput,
                            onValueChange = { repoInput = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    "owner/repo (e.g. square/retrofit)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
                                )
                            },
                            textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = ObsidianBg,
                                unfocusedContainerColor = ObsidianBg,
                                focusedBorderColor = accentColor,
                                unfocusedBorderColor = GraphiteBorder
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (repoInput.isNotBlank()) {
                                        onWatchRepo(repoInput.trim())
                                        repoInput = ""
                                    }
                                }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("terminal_gh_repo_input")
                        )

                        OutlinedButton(
                            onClick = {
                                if (repoInput.isNotBlank()) {
                                    onWatchRepo(repoInput.trim())
                                    repoInput = ""
                                }
                            },
                            enabled = repoInput.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = accentColor),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("terminal_gh_watch_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Watch repository", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Watch", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily))
                        }
                    }

                    if (monitorState.watchedRepos.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            monitorState.watchedRepos.forEach { fullName ->
                                val digest = monitorState.digests[fullName]
                                val badge = if (digest != null) {
                                    " • I:${digest.openIssuesCount} PR:${digest.openPrsCount}"
                                } else ""
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = SlateSurface,
                                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 2.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                                    ) {
                                        Text(
                                            text = "$fullName$badge",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .clickable { onSummarizeRepoInTerminal(fullName) }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .testTag("terminal_gh_watched_chip_$fullName")
                                        )
                                        IconButton(
                                            onClick = { onUnwatchRepo(fullName) },
                                            modifier = Modifier
                                                .size(24.dp)
                                                .testTag("terminal_gh_unwatch_$fullName")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Remove $fullName from monitor",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onToggleMonitoring,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            border = BorderStroke(
                                1.dp,
                                (if (monitorState.isMonitoring) CoralPrimary else EmeraldHealthy).copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("terminal_gh_service_toggle")
                        ) {
                            Icon(
                                imageVector = if (monitorState.isMonitoring) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = if (monitorState.isMonitoring) "Stop background monitor" else "Start background monitor",
                                tint = if (monitorState.isMonitoring) CoralPrimary else EmeraldHealthy,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (monitorState.isMonitoring) "Stop Monitor" else "Start Auto-Monitor",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = if (monitorState.isMonitoring) CoralPrimary else EmeraldHealthy
                            )
                        }

                        OutlinedButton(
                            onClick = onPollNow,
                            enabled = !monitorState.isPolling,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("terminal_gh_summarize_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Summarize issues and PRs now",
                                tint = CyanTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (monitorState.isPolling) "Polling..." else "Summarize All",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = CyanTertiary
                            )
                        }
                    }
                }
            }
        }
    }
}
