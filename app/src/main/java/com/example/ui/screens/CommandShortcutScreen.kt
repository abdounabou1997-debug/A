package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.shortcuts.CommandShortcut
import com.example.shortcuts.ShortcutCategory
import com.example.shortcuts.ShortcutExecutionState
import com.example.shortcuts.ShortcutExecutionStatus
import com.example.shortcuts.ShortcutStepStatus
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommandShortcutScreen(
    userId: String,
    shortcuts: List<CommandShortcut>,
    executionState: ShortcutExecutionState,
    isLocalOnly: Boolean,
    isOnline: Boolean,
    onRunShortcut: (String) -> Unit,
    onRunVoiceTriggerPhrase: (String) -> Unit,
    onApprovePausedShortcut: () -> Unit,
    onCancelPausedShortcut: () -> Unit,
    onDismissExecutionMonitor: () -> Unit,
    onToggleShortcutEnabled: (String, Boolean) -> Unit,
    onSaveShortcut: (CommandShortcut) -> Unit,
    onDuplicateShortcut: (CommandShortcut) -> Unit,
    onDeleteShortcut: (String) -> Unit,
    onAddStarterTemplate: (CommandShortcut) -> Unit,
    onSyncCloud: () -> Unit,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf<ShortcutCategory?>(null) }
    var testPhrase by remember { mutableStateOf("") }
    var editorTarget by remember { mutableStateOf<CommandShortcut?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    BackHandler(enabled = !showEditor) {
        onBack()
    }

    val filteredShortcuts = remember(shortcuts, selectedCategory) {
        if (selectedCategory == null) shortcuts else shortcuts.filter { it.category == selectedCategory }
    }
    val activeCount = remember(shortcuts) { shortcuts.count { it.isEnabled } }
    val totalRuns = remember(shortcuts) { shortcuts.sumOf { it.runCount } }
    val starterTemplates = remember(userId) { CommandShortcut.starterTemplates(userId) }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Voice Trigger Test & Telemetry Hero Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Voice Chain Automation",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Chain Google Apps, Screen actions, Terminal ops & Sarah prompts into a single spoken phrase.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onSyncCloud,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("shortcut_sync_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudSync,
                                    contentDescription = "Sync shortcuts to cloud",
                                    tint = if (isLocalOnly) AmberSecondary else CyanTertiary
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusPill(label = "$activeCount Active", color = EmeraldHealthy)
                            StatusPill(label = "$totalRuns Runs", color = CyanTertiary)
                            StatusPill(
                                label = when {
                                    isLocalOnly -> "Local-Only Vault"
                                    isOnline -> "Cloud Sync Ready"
                                    else -> "Offline Cached"
                                },
                                color = if (isLocalOnly) AmberSecondary else EmeraldHealthy
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = testPhrase,
                                onValueChange = { testPhrase = it },
                                label = { Text("Test Spoken Trigger") },
                                placeholder = { Text("e.g. Hey Sarah, morning briefing") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("shortcut_test_phrase_input")
                            )
                            Button(
                                onClick = {
                                    val phrase = testPhrase.trim()
                                    if (phrase.isNotBlank()) {
                                        onRunVoiceTriggerPhrase(phrase)
                                    }
                                },
                                modifier = Modifier
                                    .heightIn(min = 52.dp)
                                    .testTag("shortcut_test_run_button")
                            ) {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Trigger")
                            }
                        }
                    }
                }
            }

            // 2. Live Chain Execution Monitor Card
            item {
                AnimatedVisibility(
                    visible = executionState.isActive,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    ShortcutExecutionMonitorCard(
                        state = executionState,
                        onApproveAndResume = onApprovePausedShortcut,
                        onCancelPaused = onCancelPausedShortcut,
                        onDismiss = onDismissExecutionMonitor
                    )
                }
            }

            // 3. Category Filter Strip
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All (${shortcuts.size})") },
                        modifier = Modifier.testTag("filter_shortcuts_all")
                    )
                    ShortcutCategory.entries.forEach { cat ->
                        val count = shortcuts.count { it.category == cat }
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            label = { Text("${cat.displayName} ($count)") },
                            modifier = Modifier.testTag("filter_shortcuts_${cat.name.lowercase()}")
                        )
                    }
                }
            }

            // 4. Quick Starter Templates
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Quick Starter Chains (1-Tap Clone)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        starterTemplates.forEach { tpl ->
                            OutlinedButton(
                                onClick = { onAddStarterTemplate(tpl) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("starter_template_${tpl.id}")
                            ) {
                                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("${tpl.name} (${tpl.steps.size})")
                            }
                        }
                    }
                }
            }

            // 5. Shortcut Cards List
            if (filteredShortcuts.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "No shortcuts in this filter yet",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Button(
                                onClick = {
                                    editorTarget = null
                                    showEditor = true
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("empty_new_shortcut_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Create First Chain")
                            }
                        }
                    }
                }
            } else {
                items(filteredShortcuts, key = { it.id }) { shortcut ->
                    ShortcutCard(
                        shortcut = shortcut,
                        onRun = { onRunShortcut(shortcut.id) },
                        onToggleEnabled = { enabled -> onToggleShortcutEnabled(shortcut.id, enabled) },
                        onEdit = {
                            editorTarget = shortcut
                            showEditor = true
                        },
                        onDuplicate = { onDuplicateShortcut(shortcut) },
                        onDelete = { onDeleteShortcut(shortcut.id) }
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editorTarget = null
                showEditor = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("new_shortcut_button")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Create Command Shortcut")
        }
    }

    if (showEditor) {
        CommandShortcutEditorDialog(
            initialShortcut = editorTarget,
            userId = userId,
            onDismiss = { showEditor = false },
            onSave = { saved ->
                showEditor = false
                onSaveShortcut(saved)
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutCard(
    shortcut: CommandShortcut,
    onRun: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (shortcut.isEnabled) MaterialTheme.colorScheme.outlineVariant
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shortcut_card_${shortcut.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shortcut.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Say: \"Hey Sarah, ${shortcut.triggerPhrase}\"",
                        style = MaterialTheme.typography.labelLarge,
                        color = CyanTertiary
                    )
                }
                Switch(
                    checked = shortcut.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("toggle_shortcut_${shortcut.id}")
                )
            }

            if (shortcut.description.isNotBlank()) {
                Text(
                    text = shortcut.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(label = shortcut.category.shortBadge, color = EmeraldHealthy)
                StatusPill(label = "${shortcut.steps.size} steps", color = CyanTertiary)
                StatusPill(label = "${shortcut.runCount} runs", color = AmberSecondary)
                if (shortcut.aliases.isNotEmpty()) {
                    StatusPill(
                        label = "Aliases: ${shortcut.aliases.joinToString(" / ")}",
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            // Sequential Step Pipeline Preview
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                shortcut.steps.forEachIndexed { idx, step ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = "${idx + 1}. ${step.displayLabel()}",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                    if (idx < shortcut.steps.lastIndex) {
                        Text(
                            text = "→",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRun,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("run_shortcut_${shortcut.id}")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Run Chain")
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("edit_shortcut_${shortcut.id}")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit shortcut ${shortcut.name}")
                }
                IconButton(
                    onClick = onDuplicate,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("duplicate_shortcut_${shortcut.id}")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate shortcut ${shortcut.name}")
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_shortcut_${shortcut.id}")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete shortcut ${shortcut.name}",
                        tint = CoralPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortcutExecutionMonitorCard(
    state: ShortcutExecutionState,
    onApproveAndResume: () -> Unit,
    onCancelPaused: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = when (state.status) {
        ShortcutExecutionStatus.COMPLETED -> EmeraldHealthy
        ShortcutExecutionStatus.PAUSED_CONFIRMATION -> AmberSecondary
        ShortcutExecutionStatus.BLOCKED, ShortcutExecutionStatus.FAILED -> CoralPrimary
        else -> CyanTertiary
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.5.dp, accent),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shortcut_execution_monitor_card")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.shortcutName.ifBlank { "Shortcut Execution" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.summaryMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(label = state.status.name.replace('_', ' '), color = accent)
            }

            if (state.totalSteps > 0) {
                val doneCount = state.stepOutcomes.count {
                    it.status != ShortcutStepStatus.RUNNING && it.status != ShortcutStepStatus.PENDING
                }
                LinearProgressIndicator(
                    progress = { (doneCount.toFloat() / state.totalSteps.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            state.stepOutcomes.forEach { outcome ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_outcome_${outcome.stepIndex}")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${outcome.stepIndex + 1}. ${outcome.step.displayLabel()}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${outcome.status.name} • ${outcome.durationMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = accent
                            )
                        }
                        if (outcome.output.isNotBlank()) {
                            Text(
                                text = outcome.output.take(260),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (state.isPausedForConfirmation) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AmberSecondary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AmberSecondary)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = AmberSecondary)
                            Text(
                                text = state.pendingConfirmationSummary ?: "Sensitive Step Confirmation Required",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        state.pendingConfirmationRiskNote?.let {
                            Text(text = it, style = MaterialTheme.typography.bodySmall)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onCancelPaused,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("shortcut_cancel_paused_button")
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = onApproveAndResume,
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldHealthy),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("shortcut_approve_resume_button")
                            ) {
                                Text("Approve & Resume")
                            }
                        }
                    }
                }
            } else if (state.status != ShortcutExecutionStatus.RUNNING) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.End)
                        .heightIn(min = 48.dp)
                        .testTag("shortcut_dismiss_monitor_button")
                ) {
                    Text("Dismiss Run Log")
                }
            }
        }
    }
}
