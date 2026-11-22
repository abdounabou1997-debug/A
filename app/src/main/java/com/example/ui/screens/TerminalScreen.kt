package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.ai.ModelWorkspaceMetrics
import com.example.ai.NeuralArchitectureSnapshot
import com.example.ai.VoiceCommandModuleState
import com.example.core.security.SarahSettingsState
import com.example.core.security.TerminalThemeStyle
import com.example.data.local.TerminalHistoryEntity
import com.example.integrations.GitHubMonitorSnapshot
import com.example.ui.components.TerminalEmulator

@Composable
fun TerminalScreen(
    history: List<TerminalHistoryEntity>,
    settings: SarahSettingsState,
    onExecuteCommand: (String) -> Unit,
    onUpdateConfig: (String, TerminalThemeStyle) -> Unit,
    modifier: Modifier = Modifier,
    modelMetrics: ModelWorkspaceMetrics? = null,
    architectureSnapshot: NeuralArchitectureSnapshot? = null,
    voiceCommandState: VoiceCommandModuleState = VoiceCommandModuleState(),
    onStartVoiceCommand: () -> Unit = {},
    onStopVoiceCommand: () -> Unit = {},
    onToggleVoiceAutoExecute: () -> Unit = {},
    onVoicePermissionDenied: () -> Unit = {},
    githubMonitorState: GitHubMonitorSnapshot = GitHubMonitorSnapshot(),
    onWatchGithubRepo: (String) -> Unit = {},
    onUnwatchGithubRepo: (String) -> Unit = {},
    onPollGithubMonitor: () -> Unit = {},
    onToggleGithubMonitor: () -> Unit = {}
) {
    TerminalEmulator(
        history = history,
        settings = settings,
        onExecuteCommand = onExecuteCommand,
        onUpdateConfig = onUpdateConfig,
        modelMetrics = modelMetrics,
        architectureSnapshot = architectureSnapshot,
        voiceCommandState = voiceCommandState,
        onStartVoiceCommand = onStartVoiceCommand,
        onStopVoiceCommand = onStopVoiceCommand,
        onToggleVoiceAutoExecute = onToggleVoiceAutoExecute,
        onVoicePermissionDenied = onVoicePermissionDenied,
        githubMonitorState = githubMonitorState,
        onWatchGithubRepo = onWatchGithubRepo,
        onUnwatchGithubRepo = onUnwatchGithubRepo,
        onPollGithubMonitor = onPollGithubMonitor,
        onToggleGithubMonitor = onToggleGithubMonitor,
        modifier = modifier
    )
}
