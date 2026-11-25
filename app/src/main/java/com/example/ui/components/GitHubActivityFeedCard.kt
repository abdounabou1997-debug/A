package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.integrations.GitHubActivityCategory
import com.example.integrations.GitHubActivityItem
import com.example.integrations.GitHubCiHealth
import com.example.integrations.GitHubWorkspaceActivityModule
import com.example.integrations.GitHubWorkspaceActivitySnapshot
import com.example.integrations.RepoStatusUpdate
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.SarahAtmosphere
import com.example.ui.theme.SarahAtmospherePresets
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GitHubActivityFeedCard(
    snapshot: GitHubWorkspaceActivitySnapshot?,
    isLoading: Boolean,
    error: String?,
    localOnlyLocked: Boolean,
    hasToken: Boolean,
    onRefresh: () -> Unit,
    onOpenRepoSlug: (String) -> Unit,
    onAskSarahAboutActivity: (String) -> Unit,
    compactStageMode: Boolean = true,
    atmosphere: SarahAtmosphere = SarahAtmospherePresets.WarmHearth,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf(GitHubActivityCategory.ALL) }

    val allActivities = snapshot?.activities.orEmpty()
    val filteredActivities = remember(allActivities, selectedCategory) {
        if (selectedCategory == GitHubActivityCategory.ALL) {
            allActivities
        } else {
            allActivities.filter { it.category == selectedCategory }
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = atmosphere.surfaceElevated.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, atmosphere.border),
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("github_activity_feed_card")
    ) {
        Column(
            modifier = Modifier.padding(if (compactStageMode) 10.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactStageMode) 6.dp else 8.dp)
        ) {
            // Header strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Timeline,
                        contentDescription = null,
                        tint = CyanTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Repo Activity & Status",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val subtitleText = snapshot?.scopeLabel?.takeIf { it.isNotBlank() }
                            ?: if (hasToken) "Token ready • tap sync" else "Public / PAT stream"
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = CyanTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (snapshot != null && snapshot.activities.isNotEmpty()) {
                        StatusPill(
                            label = "${snapshot.activities.size} LIVE",
                            color = EmeraldHealthy
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isLoading && !localOnlyLocked,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("github_activity_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh GitHub activity",
                            tint = if (localOnlyLocked) MaterialTheme.colorScheme.onSurfaceVariant else atmosphere.accentPrimary
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isLoading, enter = fadeIn(), exit = fadeOut()) {
                LinearProgressIndicator(
                    color = atmosphere.accentPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (localOnlyLocked) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = EmeraldHealthy.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, EmeraldHealthy.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = EmeraldHealthy, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Local-Only 0B mode active — GitHub live activity polling paused.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldHealthy
                        )
                    }
                }
            }

            error?.takeIf { it.isNotBlank() }?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CrimsonAlert.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Repo Status Updates strip
            val statuses = snapshot?.repoStatuses.orEmpty()
            if (statuses.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("github_status_strip"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    statuses.forEach { status ->
                        RepoStatusMiniCard(
                            status = status,
                            atmosphere = atmosphere,
                            onClick = { onOpenRepoSlug(status.repoFullName) }
                        )
                    }
                }
            }

            // Category filter pills
            if (allActivities.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GitHubActivityCategory.entries.forEach { category ->
                        val active = selectedCategory == category
                        val count = if (category == GitHubActivityCategory.ALL) {
                            allActivities.size
                        } else {
                            allActivities.count { it.category == category }
                        }
                        Surface(
                            onClick = { selectedCategory = category },
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) atmosphere.accentPrimary.copy(alpha = 0.2f) else atmosphere.surface,
                            border = BorderStroke(1.dp, if (active) atmosphere.accentPrimary else atmosphere.border),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("github_activity_filter_${category.name.lowercase(Locale.US)}")
                        ) {
                            Text(
                                text = if (count > 0) "${category.label} ($count)" else category.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) atmosphere.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Activity feed or empty state
            if (filteredActivities.isEmpty() && !isLoading) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = atmosphere.surface.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, atmosphere.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Hub, contentDescription = null, tint = CyanTertiary, modifier = Modifier.size(18.dp))
                            Text(
                                text = snapshot?.summaryHeadline?.takeIf { it.isNotBlank() }
                                    ?: "No repository activities synced yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!localOnlyLocked) {
                            OutlinedButton(
                                onClick = onRefresh,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = atmosphere.accentPrimary),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("github_activity_sync_cta")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Fetch Live Activity")
                            }
                        }
                    }
                }
            } else if (filteredActivities.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (compactStageMode) {
                                Modifier
                            } else {
                                Modifier
                                    .heightIn(max = 420.dp)
                                    .verticalScroll(rememberScrollState())
                            }
                        )
                        .testTag("github_activity_feed_list")
                ) {
                    filteredActivities.forEach { item ->
                        GitHubActivityTimelineRow(
                            item = item,
                            atmosphere = atmosphere,
                            onClick = {
                                onAskSarahAboutActivity(
                                    "Summarize and assess this GitHub ${item.badge} activity in ${item.repoFullName}: '${item.title}' (${item.detail}) by ${item.actor}."
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RepoStatusMiniCard(
    status: RepoStatusUpdate,
    atmosphere: SarahAtmosphere,
    onClick: () -> Unit
) {
    val (ciColor, ciIcon) = when (status.ciHealth) {
        GitHubCiHealth.PASSING -> EmeraldHealthy to Icons.Rounded.CheckCircle
        GitHubCiHealth.FAILING -> CrimsonAlert to Icons.Rounded.ErrorOutline
        GitHubCiHealth.RUNNING -> AmberSecondary to Icons.Rounded.Schedule
        GitHubCiHealth.UNKNOWN -> CyanTertiary to Icons.Rounded.Code
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = atmosphere.surface,
        border = BorderStroke(1.dp, ciColor.copy(alpha = 0.45f)),
        modifier = Modifier
            .widthIn(min = 165.dp, max = 230.dp)
            .minimumInteractiveComponentSize()
            .testTag("github_status_card_${status.repoFullName}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = status.repoFullName.substringAfter('/'),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = atmosphere.accentPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(ciIcon, contentDescription = null, tint = ciColor, modifier = Modifier.size(13.dp))
                    Text(
                        text = status.ciHealth.badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = ciColor
                    )
                }
            }

            Text(
                text = status.ciSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val commitLine = buildString {
                append(status.defaultBranch)
                status.latestCommitSha?.let { append(" • $it") }
                append(" • ${status.openIssuesCount} iss • ${status.openPrsCount} pr")
            }
            Text(
                text = commitLine,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GitHubActivityTimelineRow(
    item: GitHubActivityItem,
    atmosphere: SarahAtmosphere,
    onClick: () -> Unit
) {
    val badgeColor: Color = when {
        item.badge.contains("FAIL") -> CrimsonAlert
        item.badge.contains("PASS") || item.badge.contains("MERGED") -> EmeraldHealthy
        item.badge.contains("PR") -> CyanTertiary
        item.badge.contains("ISSUE") || item.badge.contains("COMMENT") -> AmberSecondary
        item.badge.contains("RELEASE") -> atmosphere.accentPrimary
        else -> CyanTertiary
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = atmosphere.surface.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, atmosphere.border),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("github_activity_item_${item.id}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    StatusPill(label = item.badge, color = badgeColor)
                    Text(
                        text = item.repoFullName,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = atmosphere.accentPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = GitHubWorkspaceActivityModule.formatShortTimestamp(item.timestampIso),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${item.actor} • ${item.detail}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Ask Sarah about this activity",
                    tint = atmosphere.accentPrimary.copy(alpha = 0.78f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
