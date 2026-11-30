package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.appscli.DoctorReport
import com.example.core.security.SarahSettingsState
import com.example.data.local.AuditLogEntity
import com.example.integrations.GitHubContentDto
import com.example.integrations.GitHubRepoDto
import com.example.integrations.ShadowSarahState
import com.example.integrations.WebResearchTool
import com.example.ui.GitHubBrowserState
import com.example.ui.StorageWorkspaceState
import com.example.ui.WebWorkspaceState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import com.example.ui.components.OfflineAssetWebViewSupport
import com.example.ui.components.ShadowSarahPanel
import com.example.ui.components.StatusPill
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

@Composable
fun WorkspaceScreen(
    githubState: GitHubBrowserState,
    webState: WebWorkspaceState,
    storageState: StorageWorkspaceState,
    settings: SarahSettingsState,
    onSaveGithubToken: (String) -> Unit,
    onLoadMyRepos: () -> Unit,
    onSearchPublicRepos: (String) -> Unit,
    onOpenRepo: (GitHubRepoDto, String) -> Unit,
    onOpenFile: (GitHubContentDto) -> Unit,
    onSelectRepoSection: (Int) -> Unit = {},
    onLoadRepoIssues: (GitHubRepoDto, String) -> Unit = { _, _ -> },
    onLoadRepoPrSummary: (GitHubRepoDto, String) -> Unit = { _, _ -> },
    onRefreshGithubActivity: () -> Unit = {},
    onAskSarahAboutGithub: (String) -> Unit = {},
    onRunWebResearch: (String) -> Unit,
    onRefineBrowserContent: (url: String, title: String, visibleText: String) -> Unit = { _, _, _ -> },
    onIndexDocument: (Uri) -> Unit,
    onIndexFolder: (Uri) -> Unit,
    shadowSarahState: ShadowSarahState = ShadowSarahState(),
    onToggleStealthDarkMode: (Boolean) -> Unit = {},
    onConfirmAdultAge: () -> Unit = {},
    onProbeTorProxy: (String, Int) -> Unit = { _, _ -> },
    onBrowseOnionUrl: (String, String, Int) -> Unit = { _, _, _ -> },
    appsDoctorReport: DoctorReport? = null,
    appsCliLastOutput: String = "",
    auditLogs: List<AuditLogEntity> = emptyList(),
    onRunAppsCliCommand: (String) -> Unit = {},
    onRefreshAppsDoctor: () -> Unit = {},
    onOpenAccessibilitySettings: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onRequestVoicePermission: () -> Unit = {},
    initialSubTab: Int = 0,
    modifier: Modifier = Modifier
) {
    var selectedSubTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
    ) {
        TabRow(
            selectedTabIndex = selectedSubTab,
            containerColor = CarbonSurface.copy(alpha = 0.92f),
            contentColor = CoralPrimary
        ) {
            listOf("GitHub", "Live Web", "Storage", "Shadow", "Apps CLI").forEachIndexed { idx, label ->
                Tab(
                    selected = selectedSubTab == idx,
                    onClick = { selectedSubTab = idx },
                    text = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier.testTag("workspace_tab_$idx")
                )
            }
        }

        AnimatedContent(
            targetState = selectedSubTab,
            transitionSpec = {
                val forward = targetState >= initialState
                (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                    slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { w ->
                        if (forward) w / 10 else -w / 10
                    }) togetherWith
                    (fadeOut(tween(140)) +
                        slideOutHorizontally(tween(150)) { w ->
                            if (forward) -w / 12 else w / 12
                        })
            },
            label = "workspace_subtab_transition",
            modifier = Modifier.weight(1f)
        ) { tabIdx ->
            when (tabIdx) {
                0 -> GitHubWorkspaceTab(
                    state = githubState,
                    hasToken = settings.hasGithubToken,
                    localOnlyLocked = settings.localOnlyMode,
                    onSaveToken = onSaveGithubToken,
                    onLoadMyRepos = onLoadMyRepos,
                    onSearchPublic = onSearchPublicRepos,
                    onOpenRepo = onOpenRepo,
                    onOpenFile = onOpenFile,
                    onSelectRepoSection = onSelectRepoSection,
                    onLoadRepoIssues = onLoadRepoIssues,
                    onLoadRepoPrSummary = onLoadRepoPrSummary,
                    onRefreshActivity = onRefreshGithubActivity,
                    onAskSarahAboutActivity = onAskSarahAboutGithub
                )

                1 -> LiveWebWorkspaceTab(
                    state = webState,
                    allowWebResearch = settings.allowWebResearch,
                    onRunResearch = onRunWebResearch,
                    onRefineBrowserContent = onRefineBrowserContent
                )

                2 -> StorageSafWorkspaceTab(
                    state = storageState,
                    onIndexDocument = onIndexDocument,
                    onIndexFolder = onIndexFolder
                )

                3 -> ShadowSarahPanel(
                    state = shadowSarahState,
                    stealthDarkMode = settings.stealthDarkMode,
                    onToggleStealthMode = onToggleStealthDarkMode,
                    onProbeTorProxy = onProbeTorProxy,
                    onBrowseOnionUrl = onBrowseOnionUrl,
                    adultModeVerified = settings.adultModeVerified,
                    onConfirmAdultAge = onConfirmAdultAge
                )

                else -> AppsCliWorkspaceTab(
                    doctorReport = appsDoctorReport,
                    lastOutput = appsCliLastOutput,
                    auditLogs = auditLogs,
                    onRunCommand = onRunAppsCliCommand,
                    onRefreshDoctor = onRefreshAppsDoctor,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onRequestVoicePermission = onRequestVoicePermission
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GitHubWorkspaceTab(
    state: GitHubBrowserState,
    hasToken: Boolean,
    localOnlyLocked: Boolean = false,
    onSaveToken: (String) -> Unit,
    onLoadMyRepos: () -> Unit,
    onSearchPublic: (String) -> Unit,
    onOpenRepo: (GitHubRepoDto, String) -> Unit,
    onOpenFile: (GitHubContentDto) -> Unit,
    onSelectRepoSection: (Int) -> Unit = {},
    onLoadRepoIssues: (GitHubRepoDto, String) -> Unit = { _, _ -> },
    onLoadRepoPrSummary: (GitHubRepoDto, String) -> Unit = { _, _ -> },
    onRefreshActivity: () -> Unit = {},
    onAskSarahAboutActivity: (String) -> Unit = {}
) {
    var patInput by remember { mutableStateOf("") }
    var searchInput by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = AmberSecondary)
                            Text("Keystore GitHub Vault", style = MaterialTheme.typography.titleSmall)
                        }
                        StatusPill(
                            label = if (hasToken) "AES-256-GCM READY" else "NO PAT",
                            color = if (hasToken) EmeraldHealthy else AmberSecondary
                        )
                    }
                    state.authenticatedLogin?.let { login ->
                        Text(
                            text = "Verified GitHub user: @$login",
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldHealthy
                        )
                    }
                    OutlinedTextField(
                        value = patInput,
                        onValueChange = { patInput = it },
                        label = { Text("GitHub Personal Access Token (optional for public repos)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CoralPrimary,
                            unfocusedBorderColor = GraphiteBorder,
                            focusedContainerColor = SlateSurface,
                            unfocusedContainerColor = SlateSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("github_pat_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onSaveToken(patInput)
                                patInput = ""
                            },
                            enabled = patInput.isNotBlank() && !state.isLoading,
                            colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("save_github_pat_button")
                        ) {
                            Text("Encrypt & Verify")
                        }
                        OutlinedButton(
                            onClick = onLoadMyRepos,
                            enabled = hasToken && !state.isLoading,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("load_my_repos_button")
                        ) {
                            Text("My Repos")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchInput,
                    onValueChange = { searchInput = it },
                    placeholder = { Text("Search public GitHub repos (e.g. compose)") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanTertiary,
                        unfocusedBorderColor = GraphiteBorder,
                        focusedContainerColor = CarbonSurface,
                        unfocusedContainerColor = CarbonSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("github_search_input")
                )
                Button(
                    onClick = { onSearchPublic(searchInput) },
                    enabled = searchInput.isNotBlank() && !state.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanTertiary),
                    modifier = Modifier
                        .height(54.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("github_search_button")
                ) {
                    Text("Find", color = MaterialTheme.colorScheme.onTertiary)
                }
            }
        }

        if (state.selectedRepo == null && (state.activitySnapshot != null || state.isActivityLoading || state.activityError != null || hasToken)) {
            item {
                com.example.ui.components.GitHubActivityFeedCard(
                    snapshot = state.activitySnapshot,
                    isLoading = state.isActivityLoading,
                    error = state.activityError,
                    localOnlyLocked = localOnlyLocked,
                    hasToken = hasToken,
                    onRefresh = onRefreshActivity,
                    onOpenRepoSlug = { slug ->
                        val found = state.repos.firstOrNull { it.fullName.equals(slug, ignoreCase = true) }
                            ?: GitHubRepoDto(
                                id = slug.hashCode().toLong(),
                                name = slug.substringAfter('/', slug),
                                fullName = slug,
                                htmlUrl = "https://github.com/$slug"
                            )
                        onOpenRepo(found, "")
                    },
                    onAskSarahAboutActivity = onAskSarahAboutActivity,
                    compactStageMode = false
                )
            }
        }

        if (state.isLoading) {
            item {
                LinearProgressIndicator(
                    color = CoralPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        state.error?.let { err ->
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, CrimsonAlert),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        // Open File Viewer + Context-Aware Neural Code Analysis
        if (state.openFileContent != null && state.openFileName != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("github_neural_analysis_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                                Icon(Icons.Rounded.Code, contentDescription = null, tint = CyanTertiary)
                                Text(
                                    text = state.openFileName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CyanTertiary
                                )
                            }
                            state.lastFileAnalysis?.let { neuralAnalysis ->
                                StatusPill(
                                    label = "${neuralAnalysis.symbols.language} • ${(neuralAnalysis.inference.confidence * 100).toInt()}%",
                                    color = CoralPrimary
                                )
                            }
                        }

                        state.lastFileAnalysis?.let { neuralAnalysis ->
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StatusPill("+${neuralAnalysis.triplesLearned} KG Triples", EmeraldHealthy)
                                StatusPill("Hebbian #${neuralAnalysis.hebbianStepsAfter}", CyanTertiary)
                                neuralAnalysis.symbols.complexityHints.take(3).forEach { hint ->
                                    StatusPill(hint, AmberSecondary)
                                }
                            }
                        }

                        state.openFileAnalysis?.let { analysis ->
                            Text(
                                text = analysis,
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldHealthy
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.openFileContent,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Selected Repo Directory View
        if (state.selectedRepo != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, GraphiteBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                val parent = state.currentPath.substringBeforeLast('/', "")
                                if (state.currentPath.isBlank()) {
                                    onLoadMyRepos()
                                } else {
                                    onOpenRepo(state.selectedRepo, if (parent == state.currentPath) "" else parent)
                                }
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up directory")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(state.selectedRepo.fullName, style = MaterialTheme.typography.titleSmall, color = CoralPrimary)
                            Text(
                                text = "/${state.currentPath}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Repo Section Switcher: Files | Issues | PRs | Activity
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Files", "Issues", "PRs", "Activity").forEachIndexed { idx, label ->
                        val active = state.selectedRepoSection == idx
                        Surface(
                            onClick = { onSelectRepoSection(idx) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) CoralPrimary.copy(alpha = 0.22f) else CarbonSurface,
                            border = BorderStroke(1.dp, if (active) CoralPrimary else GraphiteBorder),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("github_repo_section_$idx")
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) CoralPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }

            when (state.selectedRepoSection) {
                1 -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CarbonSurface,
                            border = BorderStroke(1.dp, AmberSecondary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_issues_header_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Repository Issues", style = MaterialTheme.typography.titleSmall, color = AmberSecondary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("open", "closed", "all").forEach { filter ->
                                            val selected = (state.issuesReport?.stateFilter ?: "open") == filter
                                            Surface(
                                                onClick = { onLoadRepoIssues(state.selectedRepo, filter) },
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (selected) AmberSecondary.copy(alpha = 0.22f) else SlateSurface,
                                                border = BorderStroke(1.dp, if (selected) AmberSecondary else GraphiteBorder),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("github_issues_filter_$filter")
                                            ) {
                                                Text(
                                                    text = filter.uppercase(Locale.US),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (selected) AmberSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                state.issuesReport?.let { rep ->
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StatusPill("${rep.openCount} OPEN", EmeraldHealthy)
                                        StatusPill("${rep.closedCount} CLOSED", CyanTertiary)
                                        rep.topLabels.take(3).forEach { (lbl, count) ->
                                            StatusPill("$lbl ($count)", AmberSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.issues.isEmpty() && !state.isLoading) {
                        item {
                            Text(
                                text = "No issues found for this filter.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    } else {
                        items(state.issues, key = { it.id }) { issue ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = CarbonSurface,
                                border = BorderStroke(1.dp, GraphiteBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("github_issue_card_${issue.number}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "#${issue.number} ${issue.title}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        StatusPill(
                                            label = issue.state.uppercase(Locale.US),
                                            color = if (issue.state == "open") EmeraldHealthy else CyanTertiary
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "@${issue.user?.login ?: "unknown"} • ${issue.comments} comments",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (issue.labels.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            issue.labels.take(4).forEach { lbl ->
                                                StatusPill(lbl.name, AmberSecondary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CarbonSurface,
                            border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_pr_activity_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Pull Request Activity Summary", style = MaterialTheme.typography.titleSmall, color = CyanTertiary)
                                    OutlinedButton(
                                        onClick = { onLoadRepoPrSummary(state.selectedRepo, "all") },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("github_pr_refresh_button")
                                    ) {
                                        Text("Refresh")
                                    }
                                }

                                val summary = state.prActivitySummary
                                if (summary == null) {
                                    Text(
                                        text = if (state.isLoading) "Analyzing pull request activity..." else "Tap Refresh to summarize recent pull requests.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = summary.headline,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StatusPill("${summary.openCount} OPEN", EmeraldHealthy)
                                        StatusPill("${summary.mergedCount} MERGED", CyanTertiary)
                                        if (summary.draftCount > 0) StatusPill("${summary.draftCount} DRAFT", AmberSecondary)
                                        if (summary.closedUnmergedCount > 0) StatusPill("${summary.closedUnmergedCount} CLOSED", CoralPrimary)
                                    }
                                    if (summary.topContributors.isNotEmpty()) {
                                        Text(
                                            text = "Top contributors: " + summary.topContributors.joinToString(", ") {
                                                "@${it.login} (${it.pullRequestCount} PRs)"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = AmberSecondary
                                        )
                                    }
                                    if (summary.targetBranches.isNotEmpty()) {
                                        Text(
                                            text = "Target branches: ${summary.targetBranches.joinToString(", ")}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val prs = state.prActivitySummary?.pullRequests.orEmpty()
                    items(prs, key = { it.id }) { pr ->
                        val statusTag = when {
                            !pr.mergedAt.isNullOrBlank() -> "MERGED"
                            pr.draft -> "DRAFT"
                            else -> pr.state.uppercase(Locale.US)
                        }
                        val statusColor = when (statusTag) {
                            "MERGED" -> CyanTertiary
                            "OPEN" -> EmeraldHealthy
                            "DRAFT" -> AmberSecondary
                            else -> CoralPrimary
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CarbonSurface,
                            border = BorderStroke(1.dp, GraphiteBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_pr_card_${pr.number}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "#${pr.number} ${pr.title}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusPill(statusTag, statusColor)
                                }
                                val branchFlow = if (!pr.head?.ref.isNullOrBlank() && !pr.base?.ref.isNullOrBlank()) {
                                    " • ${pr.head?.ref} → ${pr.base?.ref}"
                                } else ""
                                Text(
                                    text = "@${pr.user?.login ?: "unknown"}$branchFlow",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                3 -> {
                    item {
                        com.example.ui.components.GitHubActivityFeedCard(
                            snapshot = state.activitySnapshot,
                            isLoading = state.isActivityLoading,
                            error = state.activityError,
                            localOnlyLocked = localOnlyLocked,
                            hasToken = hasToken,
                            onRefresh = onRefreshActivity,
                            onOpenRepoSlug = { slug ->
                                val found = state.repos.firstOrNull { it.fullName.equals(slug, ignoreCase = true) }
                                    ?: state.selectedRepo
                                if (found != null) onOpenRepo(found, "")
                            },
                            onAskSarahAboutActivity = onAskSarahAboutActivity,
                            compactStageMode = false
                        )
                    }
                }

                else -> {
                    items(state.directoryItems, key = { it.path }) { item ->
                        Surface(
                            onClick = { onOpenFile(item) },
                            shape = RoundedCornerShape(12.dp),
                            color = CarbonSurface,
                            border = BorderStroke(1.dp, GraphiteBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.type == "dir") Icons.Rounded.Folder else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (item.type == "dir") AmberSecondary else CyanTertiary
                                )
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (item.type != "dir") {
                                    Text(
                                        text = "${item.size} B",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            items(state.repos, key = { it.id }) { repo ->
                Surface(
                    onClick = { onOpenRepo(repo, "") },
                    shape = RoundedCornerShape(14.dp),
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, GraphiteBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(repo.fullName, style = MaterialTheme.typography.titleSmall, color = CoralPrimary)
                            StatusPill("★ ${repo.stars}", AmberSecondary)
                        }
                        repo.description?.let { desc ->
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(repo.language ?: "Multi", CyanTertiary)
                            StatusPill(if (repo.private) "PRIVATE" else "PUBLIC", EmeraldHealthy)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveWebWorkspaceTab(
    state: WebWorkspaceState,
    allowWebResearch: Boolean,
    onRunResearch: (String) -> Unit,
    onRefineBrowserContent: (url: String, title: String, visibleText: String) -> Unit
) {
    var queryOrUrl by remember { mutableStateOf("") }
    var showBrowserDialog by remember { mutableStateOf(false) }

    if (showBrowserDialog) {
        val initialUrl = remember(queryOrUrl, state.lastResult) {
            val candidate = queryOrUrl.trim()
            when {
                WebResearchTool.looksLikeUrl(candidate) -> WebResearchTool.normalizeWebUrl(candidate)
                !state.lastResult?.sourceUrl.isNullOrBlank() -> state.lastResult?.sourceUrl.orEmpty()
                candidate.isNotBlank() ->
                    "https://en.wikipedia.org/wiki/Special:Search?search=" +
                        Uri.encode(candidate)
                else -> "https://en.wikipedia.org/wiki/Artificial_neural_network"
            }
        }
        EmbeddedResearchBrowserDialog(
            initialUrl = initialUrl,
            onDismiss = { showBrowserDialog = false },
            onIngestDom = { pageUrl, pageTitle, domText ->
                showBrowserDialog = false
                onRefineBrowserContent(pageUrl, pageTitle, domText)
            }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, tint = CyanTertiary)
                            Text("WebResearchTool • HTTP & Browser", style = MaterialTheme.typography.titleSmall)
                        }
                        StatusPill(
                            label = if (allowWebResearch) "POLICY OPEN" else "BLOCKED",
                            color = if (allowWebResearch) EmeraldHealthy else CrimsonAlert
                        )
                    }
                    OutlinedTextField(
                        value = queryOrUrl,
                        onValueChange = { queryOrUrl = it },
                        placeholder = { Text("Enter HTTPS URL or research topic...") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanTertiary,
                            unfocusedBorderColor = GraphiteBorder,
                            focusedContainerColor = SlateSurface,
                            unfocusedContainerColor = SlateSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("web_research_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onRunResearch(queryOrUrl) },
                            enabled = queryOrUrl.isNotBlank() && !state.isLoading && allowWebResearch,
                            colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("web_research_button")
                        ) {
                            Text("Fetch & Refine")
                        }
                        OutlinedButton(
                            onClick = { showBrowserDialog = true },
                            enabled = allowWebResearch && !state.isLoading,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_web_browser_button")
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open Web Browser", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Browser")
                        }
                    }
                }
            }
        }

        if (state.isLoading) {
            item {
                LinearProgressIndicator(color = CyanTertiary, modifier = Modifier.fillMaxWidth())
            }
        }

        state.error?.let { err ->
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, CrimsonAlert),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        state.lastRefinement?.let { rep ->
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, EmeraldHealthy.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("web_refinement_report_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = EmeraldHealthy)
                            Text("Sarah-Neural Refinement Applied", style = MaterialTheme.typography.titleSmall, color = EmeraldHealthy)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusPill("+${rep.triplesLearned} KG Triples", CyanTertiary)
                            StatusPill("Hebbian #${rep.hebbianStepsAfter}", CoralPrimary)
                            StatusPill(
                                "Loss ${"%.3f".format(Locale.US, rep.lossBefore)} → ${"%.3f".format(Locale.US, rep.lossAfter)}",
                                AmberSecondary
                            )
                        }
                    }
                }
            }
        }

        state.lastResult?.let { result ->
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(result.title, style = MaterialTheme.typography.titleMedium, color = CoralPrimary)
                        Text(
                            text = result.sourceUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanTertiary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill("${result.wordCount} words", EmeraldHealthy)
                            StatusPill("${result.fetchMs}ms", AmberSecondary)
                        }
                        Text(
                            text = result.summaryText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun EmbeddedResearchBrowserDialog(
    initialUrl: String,
    onDismiss: () -> Unit,
    onIngestDom: (url: String, title: String, domText: String) -> Unit
) {
    var addressBar by remember { mutableStateOf(initialUrl) }
    var activeUrl by remember { mutableStateOf(initialUrl) }
    var pageTitle by remember { mutableStateOf("") }
    var blockedNotice by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = CarbonSurface,
            border = BorderStroke(1.dp, GraphiteBorder),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = pageTitle.ifBlank { "Sarah Research Browser" },
                        style = MaterialTheme.typography.titleSmall,
                        color = CyanTertiary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Browser")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = addressBar,
                        onValueChange = { addressBar = it },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanTertiary,
                            unfocusedBorderColor = GraphiteBorder,
                            focusedContainerColor = SlateSurface,
                            unfocusedContainerColor = SlateSurface
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val target = WebResearchTool.normalizeWebUrl(addressBar)
                            activeUrl = target
                            if (NetworkGate.shared.checkAllowed(NetworkFeature.WEB)) {
                                blockedNotice = null
                                webViewRef?.settings?.blockNetworkLoads = false
                                NetworkGate.shared.recordBytesSent(NetworkFeature.WEB, target.length.toLong())
                                webViewRef?.loadUrl(target)
                            } else {
                                blockedNotice = "Research browser blocked: Local-Only Privacy Mode is active (0 B sent)."
                                webViewRef?.settings?.blockNetworkLoads = true
                            }
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Go")
                    }
                }

                blockedNotice?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("research_browser_blocked_notice")
                    )
                }

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.domStorageEnabled = true
                            settings.blockNetworkLoads = NetworkGate.shared.isLocalOnly
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase(Locale.US)
                                    if (scheme != "https" && scheme != "http") return true
                                    return !NetworkGate.shared.checkAllowed(NetworkFeature.WEB)
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    return OfflineAssetWebViewSupport.checkResearchBrowserRequest(
                                        uri = request?.url,
                                        networkGate = NetworkGate.shared
                                    )
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) {
                                        activeUrl = url
                                        addressBar = url
                                    }
                                    pageTitle = view?.title.orEmpty()
                                }
                            }
                            if (NetworkGate.shared.checkAllowed(NetworkFeature.WEB)) {
                                blockedNotice = null
                                NetworkGate.shared.recordBytesSent(NetworkFeature.WEB, activeUrl.length.toLong())
                                loadUrl(activeUrl)
                            } else {
                                blockedNotice = "Research browser blocked: Local-Only Privacy Mode is active (0 B sent)."
                            }
                            webViewRef = this
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                Button(
                    onClick = {
                        val wv = webViewRef
                        if (wv == null) {
                            onDismiss()
                        } else {
                            wv.evaluateJavascript(
                                "(function(){ return document.body ? document.body.innerText : ''; })();"
                            ) { rawJsonString ->
                                val decoded = runCatching {
                                    org.json.JSONTokener(rawJsonString).nextValue() as? String
                                }.getOrNull() ?: rawJsonString.trim('"')
                                onIngestDom(activeUrl, pageTitle, decoded)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("browser_extract_refine_button")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Parse Page & Refine Sarah-Neural")
                }
            }
        }
    }
}

@Composable
private fun StorageSafWorkspaceTab(
    state: StorageWorkspaceState,
    onIndexDocument: (Uri) -> Unit,
    onIndexFolder: (Uri) -> Unit
) {
    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onIndexDocument(uri)
    }

    val openFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) onIndexFolder(uri)
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Scoped Device Storage (SAF)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Grant read-only access to specific files or directories using Android's Storage Access Framework—zero broad storage permissions required.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { openDocLauncher.launch(arrayOf("*/*")) },
                            colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("saf_pick_file_button")
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Index File")
                        }
                        OutlinedButton(
                            onClick = { openFolderLauncher.launch(null) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("saf_pick_folder_button")
                        ) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Index Folder")
                        }
                    }
                }
            }
        }

        if (state.isLoading) {
            item { LinearProgressIndicator(color = CoralPrimary, modifier = Modifier.fillMaxWidth()) }
        }

        state.error?.let { err ->
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        items(state.indexedFiles, key = { it.uriString }) { file ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(file.displayName, style = MaterialTheme.typography.titleSmall, color = CyanTertiary)
                        StatusPill("${file.sizeBytes} B", AmberSecondary)
                    }
                    Text(file.mimeType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(file.excerpt.take(280), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppsCliWorkspaceTab(
    doctorReport: DoctorReport?,
    lastOutput: String,
    auditLogs: List<AuditLogEntity>,
    onRunCommand: (String) -> Unit,
    onRefreshDoctor: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestVoicePermission: () -> Unit
) {
    var cliInput by remember { mutableStateOf("doctor") }
    var jsonMode by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshDoctor()
    }

    val appsCliAuditLogs = remember(auditLogs) {
        auditLogs.filter {
            it.pipeline == "APPS_CLI" ||
                it.action.startsWith("APPS_CLI") ||
                it.action.startsWith("TERMINAL_APPS") ||
                it.action.startsWith("TERMINAL_SCREEN") ||
                it.action.startsWith("TERMINAL_NOTIF") ||
                it.action.startsWith("TERMINAL_DOCTOR")
        }.take(25)
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("workspace_apps_cli_tab")
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = CyanTertiary)
                            Text("Sarah Apps CLI Doctor", style = MaterialTheme.typography.titleSmall)
                        }
                        val readyLabel = when {
                            doctorReport == null -> "CHECKING..."
                            doctorReport.fullDeviceModeReady -> "FULL VOICE READY"
                            else -> "${doctorReport.readyCount}/${doctorReport.totalChecks} READY"
                        }
                        StatusPill(
                            label = readyLabel,
                            color = if (doctorReport?.fullDeviceModeReady == true) EmeraldHealthy else AmberSecondary
                        )
                    }

                    Text(
                        text = if (doctorReport != null) {
                            "Full Device Mode discovered ${doctorReport.installedAppCount} launchable apps (${doctorReport.googleAppCount} Google apps). Secure banking/password screens are strictly blocked."
                        } else {
                            "Inspecting device permissions for hands-free voice control..."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    doctorReport?.checks?.forEach { chk ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SlateSurface,
                            border = BorderStroke(
                                1.dp,
                                (if (chk.granted) EmeraldHealthy else AmberSecondary).copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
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
                                        Icon(
                                            imageVector = if (chk.granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                            contentDescription = null,
                                            tint = if (chk.granted) EmeraldHealthy else AmberSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(chk.title, style = MaterialTheme.typography.labelLarge)
                                    }
                                    StatusPill(
                                        label = if (chk.granted) "OK" else "MISSING",
                                        color = if (chk.granted) EmeraldHealthy else CrimsonAlert
                                    )
                                }
                                Text(
                                    text = chk.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!chk.granted) {
                                    Text(
                                        text = "Setup: ${chk.actionHint}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberSecondary
                                    )
                                    when (chk.key) {
                                        "accessibility_service" -> OutlinedButton(
                                            onClick = onOpenAccessibilitySettings,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("apps_cli_enable_accessibility_btn")
                                        ) {
                                            Text("Open Accessibility Settings")
                                        }
                                        "notification_listener" -> OutlinedButton(
                                            onClick = onOpenNotificationSettings,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("apps_cli_enable_notif_btn")
                                        ) {
                                            Text("Open Notification Access")
                                        }
                                        "record_audio" -> OutlinedButton(
                                            onClick = onRequestVoicePermission,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("apps_cli_enable_mic_btn")
                                        ) {
                                            Text("Grant Microphone Permission")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onRefreshDoctor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("apps_cli_refresh_doctor_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Re-run Doctor Check")
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, tint = CoralPrimary)
                            Text("Apps CLI Console", style = MaterialTheme.typography.titleSmall)
                        }
                        FilterChip(
                            selected = jsonMode,
                            onClick = { jsonMode = !jsonMode },
                            label = { Text("--json", style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanTertiary.copy(alpha = 0.22f),
                                selectedLabelColor = CyanTertiary
                            ),
                            modifier = Modifier.testTag("workspace_apps_cli_json_toggle")
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "doctor",
                            "apps list",
                            "apps search google",
                            "apps guide gmail",
                            "screen read",
                            "notifications list"
                        ).forEach { preset ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    cliInput = preset
                                    val fullCmd = if (jsonMode && !preset.contains("--json")) "$preset --json" else preset
                                    onRunCommand(fullCmd)
                                },
                                label = {
                                    Text(
                                        text = preset,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
                                    )
                                }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = cliInput,
                            onValueChange = { cliInput = it },
                            placeholder = { Text("e.g. apps open gmail | screen tap Compose") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CoralPrimary,
                                unfocusedBorderColor = GraphiteBorder,
                                focusedContainerColor = SlateSurface,
                                unfocusedContainerColor = SlateSurface
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("workspace_apps_cli_input")
                        )
                        Button(
                            onClick = {
                                val trimmed = cliInput.trim()
                                if (trimmed.isNotEmpty()) {
                                    val fullCmd = if (jsonMode && !trimmed.contains("--json")) "$trimmed --json" else trimmed
                                    onRunCommand(fullCmd)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("workspace_apps_cli_run_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Run Apps CLI command", modifier = Modifier.size(18.dp))
                        }
                    }

                    if (lastOutput.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianBg,
                            border = BorderStroke(1.dp, GraphiteBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("workspace_apps_cli_output")
                        ) {
                            Text(
                                text = lastOutput,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = EmeraldHealthy,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Workspace Apps CLI Action Log (${appsCliAuditLogs.size})",
                style = MaterialTheme.typography.titleSmall,
                color = CyanTertiary
            )
        }

        if (appsCliAuditLogs.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, GraphiteBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Every Apps CLI command, screen action, notification open, confirmation, and security block is recorded here automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(appsCliAuditLogs, key = { it.id }) { log ->
                val statusColor = when (log.status.uppercase(Locale.US)) {
                    "SUCCESS" -> EmeraldHealthy
                    "DENIED" -> CrimsonAlert
                    else -> AmberSecondary
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, GraphiteBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = log.action,
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = CyanTertiary
                            )
                            StatusPill(label = log.status, color = statusColor)
                        }
                        Text(
                            text = log.detail,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
                        )
                        Text(
                            text = "${timeFmt.format(Date(log.createdAtMs))} • ${log.latencyMs}ms • #${log.integrityHash.take(8)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
