package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ai.ModelWorkspaceMetrics
import com.example.ai.NeuralArchitectureSnapshot
import com.example.ai.VoiceCommandModuleState
import com.example.core.security.SarahSettingsState
import com.example.core.security.TerminalThemeStyle
import com.example.data.local.TerminalHistoryEntity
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
import java.util.Locale

/**
 * Interactive Terminal Emulator composable wired directly to Sarah-Neural v1 engine controls.
 *
 * Supports manual weight resets, internal state tensor inspection (`tensors`), and multi-point
 * diagnostic health checks (`health check`), alongside full CLI command execution and theme customization.
 */
@Composable
fun TerminalEmulator(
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
    val context = LocalContext.current
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartVoiceCommand()
        } else {
            onVoicePermissionDenied()
        }
    }
    var commandInput by remember { mutableStateOf("") }
    var showConfigDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    val accentColor = remember(settings.terminalTheme) {
        Color(settings.terminalTheme.hexAccent)
    }
    val orderedHistory = remember(history) { history.asReversed() }
    val listState = rememberLazyListState()

    LaunchedEffect(orderedHistory.size) {
        if (orderedHistory.isNotEmpty()) {
            listState.animateScrollToItem(orderedHistory.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .testTag("terminal_emulator_root")
    ) {
        // Terminal Header & Engine Telemetry Strip
        Surface(
            color = CarbonSurface.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, GraphiteBorder.copy(alpha = 0.75f)),
            shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp),
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = "Terminal Emulator",
                            tint = accentColor
                        )
                        Column {
                            Text(
                                text = "Sarah-Neural Terminal Emulator",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${settings.terminalPrompt} • ${settings.terminalTheme.label}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = accentColor
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showConfigDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("terminal_customize_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Customize terminal prompt and theme",
                                tint = accentColor
                            )
                        }
                        IconButton(
                            onClick = { onExecuteCommand("clear") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("terminal_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear terminal history",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Direct Sarah-Neural Engine Control Bar (Tensors, Health Check, Weight Reset)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tensorsInteraction = remember { MutableInteractionSource() }
                    val tensorsPressed by tensorsInteraction.collectIsPressedAsState()
                    val tensorsScale by animateFloatAsState(
                        targetValue = if (tensorsPressed) 0.95f else 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "tensors_scale"
                    )
                    OutlinedButton(
                        onClick = { onExecuteCommand("tensors") },
                        interactionSource = tensorsInteraction,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .graphicsLayer { scaleX = tensorsScale; scaleY = tensorsScale }
                            .testTag("terminal_tensors_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = "View state tensors",
                            tint = CyanTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Tensors",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = CyanTertiary,
                            maxLines = 1
                        )
                    }

                    val healthInteraction = remember { MutableInteractionSource() }
                    val healthPressed by healthInteraction.collectIsPressedAsState()
                    val healthScale by animateFloatAsState(
                        targetValue = if (healthPressed) 0.95f else 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "health_scale"
                    )
                    OutlinedButton(
                        onClick = { onExecuteCommand("health check") },
                        interactionSource = healthInteraction,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        border = BorderStroke(1.dp, EmeraldHealthy.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .graphicsLayer { scaleX = healthScale; scaleY = healthScale }
                            .testTag("terminal_health_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HealthAndSafety,
                            contentDescription = "Run diagnostic health check",
                            tint = EmeraldHealthy,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Health",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = EmeraldHealthy,
                            maxLines = 1
                        )
                    }

                    val resetInteraction = remember { MutableInteractionSource() }
                    val resetPressed by resetInteraction.collectIsPressedAsState()
                    val resetScale by animateFloatAsState(
                        targetValue = if (resetPressed) 0.95f else 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "reset_scale"
                    )
                    OutlinedButton(
                        onClick = { showResetConfirmDialog = true },
                        interactionSource = resetInteraction,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        border = BorderStroke(1.dp, CoralPrimary.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .graphicsLayer { scaleX = resetScale; scaleY = resetScale }
                            .testTag("terminal_weight_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Manual weight reset",
                            tint = CoralPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = CoralPrimary,
                            maxLines = 1
                        )
                    }
                }

                if (modelMetrics != null || architectureSnapshot != null) {
                    val paramsK = (architectureSnapshot?.totalParams ?: modelMetrics?.parameterCount ?: 0L) / 1000L
                    val epochs = architectureSnapshot?.epochsTrained ?: modelMetrics?.epochsTrained ?: 0L
                    val loss = architectureSnapshot?.lastLoss ?: modelMetrics?.lastTrainingLoss ?: 0f
                    val crcVerified = architectureSnapshot?.storageCrcVerified ?: modelMetrics?.isHealthy ?: true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            label = "${paramsK}k params • ep $epochs",
                            color = CyanTertiary
                        )
                        StatusPill(
                            label = "loss ${"%.4f".format(Locale.US, loss)}",
                            color = AmberSecondary
                        )
                        StatusPill(
                            label = if (crcVerified) "CRC-32 OK" else "CHECK",
                            color = if (crcVerified) EmeraldHealthy else CrimsonAlert
                        )
                    }
                }
            }
        }

        // Quick-Command Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "help",
                "doctor",
                "apps list",
                "screen read",
                "notifications list",
                "apps guide gmail",
                "status",
                "health check",
                "tensors",
                "model inspect",
                "model train",
                "model hebbian",
                "prune",
                "weight reset",
                "skills list",
                "monitor status",
                "github monitor poll",
                "github inspect",
                "audit tail",
                "flush sync"
            ).forEach { quickCmd ->
                FilterChip(
                    selected = false,
                    onClick = {
                        if (quickCmd == "weight reset") {
                            showResetConfirmDialog = true
                        } else {
                            onExecuteCommand(quickCmd)
                        }
                    },
                    label = {
                        Text(
                            text = quickCmd,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = SlateSurface,
                        labelColor = if (quickCmd == "weight reset") CoralPrimary else accentColor
                    ),
                    border = BorderStroke(
                        1.dp,
                        (if (quickCmd == "weight reset") CoralPrimary else accentColor).copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.testTag("quick_cmd_${quickCmd.replace(' ', '_')}")
                )
            }
        }

        TerminalGitHubMonitorBar(
            monitorState = githubMonitorState,
            accentColor = accentColor,
            onWatchRepo = onWatchGithubRepo,
            onUnwatchRepo = onUnwatchGithubRepo,
            onPollNow = onPollGithubMonitor,
            onToggleMonitoring = onToggleGithubMonitor,
            onSummarizeRepoInTerminal = { fullName ->
                onExecuteCommand("github monitor summary $fullName")
            },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
        )

        // Console Output Stream
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("terminal_output_list")
        ) {
            if (orderedHistory.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = CarbonSurface,
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Sarah-Neural v1 Local Shell Ready",
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = accentColor
                            )
                            Text(
                                text = "Inspect internal tensors (`tensors`), run diagnostic checks (`health check`), reset model weights (`weight reset`), train (`model train`), or query (`ask <prompt>`). Every command is SHA-256 hash-chained.",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(orderedHistory, key = { it.id }) { entry ->
                    val exitColor = when (entry.exitCode) {
                        0 -> EmeraldHealthy
                        2 -> AmberSecondary
                        else -> CrimsonAlert
                    }
                    Surface(
                        onClick = { commandInput = entry.command },
                        shape = RoundedCornerShape(16.dp),
                        color = CarbonSurface.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, GraphiteBorder),
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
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
                                    text = "${settings.terminalPrompt} ${entry.command}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = accentColor,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                StatusPill(
                                    label = "exit ${entry.exitCode} • ${entry.durationMs}ms",
                                    color = exitColor
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ObsidianBg,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = entry.output,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Voice-to-Text -> Sarah-Neural v1 Command Deck
        VoiceCommandDeckBar(
            state = voiceCommandState,
            onToggleAutoExecute = onToggleVoiceAutoExecute,
            onRunResolvedCommand = { cmd -> onExecuteCommand(cmd) },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )

        // Command Composer
        Surface(
            color = CarbonSurface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, GraphiteBorder.copy(alpha = 0.75f)),
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (voiceCommandState.isListening) {
                            onStopVoiceCommand()
                        } else {
                            val hasAudioPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasAudioPerm) {
                                onStartVoiceCommand()
                            } else {
                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (voiceCommandState.isListening) CrimsonAlert else CoralPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("terminal_voice_mic_button")
                ) {
                    Icon(
                        imageVector = if (voiceCommandState.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (voiceCommandState.isListening) {
                            "Stop voice command capture"
                        } else {
                            "Speak Sarah-Neural v1 command"
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }

                OutlinedTextField(
                    value = commandInput,
                    onValueChange = { commandInput = it },
                    prefix = {
                        Text(
                            text = "${settings.terminalPrompt} ",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = accentColor
                        )
                    },
                    placeholder = {
                        Text(
                            text = "tensors | health check | weight reset | ask ...",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
                        )
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (commandInput.isNotBlank()) {
                                onExecuteCommand(commandInput)
                                commandInput = ""
                            }
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = GraphiteBorder,
                        focusedContainerColor = SlateSurface,
                        unfocusedContainerColor = SlateSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("terminal_command_input")
                )

                Button(
                    onClick = {
                        if (commandInput.isNotBlank()) {
                            onExecuteCommand(commandInput)
                            commandInput = ""
                        }
                    },
                    enabled = commandInput.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                    modifier = Modifier
                        .height(52.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("terminal_run_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Execute command",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    if (showResetConfirmDialog) {
        TerminalResetConfirmDialog(
            onDismiss = { showResetConfirmDialog = false },
            onConfirmReset = {
                showResetConfirmDialog = false
                onExecuteCommand("weight reset")
            }
        )
    }

    if (showConfigDialog) {
        TerminalCustomizeDialog(
            initialPrompt = settings.terminalPrompt,
            initialTheme = settings.terminalTheme,
            onDismiss = { showConfigDialog = false },
            onSave = { prompt, theme ->
                onUpdateConfig(prompt, theme)
                showConfigDialog = false
            }
        )
    }
}
