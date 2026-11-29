package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.shortcuts.CommandShortcut
import com.example.shortcuts.CommandShortcutStepPresets
import com.example.shortcuts.ShortcutCategory
import com.example.shortcuts.ShortcutStep
import com.example.shortcuts.ShortcutStepKind
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommandShortcutEditorDialog(
    initialShortcut: CommandShortcut?,
    userId: String,
    onDismiss: () -> Unit,
    onSave: (CommandShortcut) -> Unit
) {
    BackHandler(onBack = onDismiss)

    var name by remember(initialShortcut) { mutableStateOf(initialShortcut?.name.orEmpty()) }
    var triggerPhrase by remember(initialShortcut) { mutableStateOf(initialShortcut?.triggerPhrase.orEmpty()) }
    var aliasesCsv by remember(initialShortcut) { mutableStateOf(initialShortcut?.aliasesCsv().orEmpty()) }
    var description by remember(initialShortcut) { mutableStateOf(initialShortcut?.description.orEmpty()) }
    var category by remember(initialShortcut) {
        mutableStateOf(initialShortcut?.category ?: ShortcutCategory.ASSISTIVE_VOICE)
    }

    val steps = remember(initialShortcut) {
        mutableStateListOf<ShortcutStep>().apply {
            addAll(initialShortcut?.steps.orEmpty())
        }
    }

    var draftKind by remember { mutableStateOf(ShortcutStepKind.APPS_CLI) }
    var draftCommand by remember { mutableStateOf("") }
    var draftLabel by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 580.dp)
                .heightIn(max = 760.dp)
                .testTag("shortcut_editor_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = CyanTertiary)
                        Text(
                            text = if (initialShortcut == null) "New Command Shortcut" else "Edit Command Shortcut",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_shortcut_editor_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close shortcut editor")
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(80)
                        validationError = null
                    },
                    label = { Text("Shortcut Name") },
                    placeholder = { Text("e.g. Morning Hands-Free Briefing") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_name_input")
                )

                OutlinedTextField(
                    value = triggerPhrase,
                    onValueChange = {
                        triggerPhrase = it.take(120)
                        validationError = null
                    },
                    label = { Text("Voice Trigger Phrase") },
                    placeholder = { Text("e.g. morning briefing") },
                    supportingText = { Text("Say \"Hey Sarah, <trigger>\" in Voice, Chat, or Terminal") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_trigger_input")
                )

                OutlinedTextField(
                    value = aliasesCsv,
                    onValueChange = { aliasesCsv = it.take(300) },
                    label = { Text("Alternative Voice Phrases (comma separated)") },
                    placeholder = { Text("e.g. start my day, daily brief") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_aliases_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(300) },
                    label = { Text("Description (optional)") },
                    placeholder = { Text("What this chained automation accomplishes") },
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_description_input")
                )

                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ShortcutCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.displayName) },
                            modifier = Modifier.testTag("shortcut_category_${cat.name.lowercase()}")
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Chained Action Steps (${steps.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    StatusPill(
                        label = if (steps.isEmpty()) "Add >= 1 step" else "Sequential",
                        color = if (steps.isEmpty()) AmberSecondary else EmeraldHealthy
                    )
                }

                steps.forEachIndexed { idx, step ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            1.dp,
                            if (step.isPotentiallySensitive()) AmberSecondary.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("editor_step_card_$idx")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StatusPill(label = "${idx + 1}. ${step.kind.shortTag}", color = CyanTertiary)
                                if (step.isPotentiallySensitive()) {
                                    Icon(
                                        Icons.Rounded.WarningAmber,
                                        contentDescription = "Safety confirmation prompt on execution",
                                        tint = AmberSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = step.displayLabel(),
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = step.enabled,
                                    onCheckedChange = { checked ->
                                        steps[idx] = step.copy(enabled = checked)
                                    },
                                    modifier = Modifier.testTag("toggle_editor_step_$idx")
                                )
                            }
                            Text(
                                text = step.command,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        if (idx > 0) {
                                            val item = steps.removeAt(idx)
                                            steps.add(idx - 1, item)
                                        }
                                    },
                                    enabled = idx > 0,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("move_step_up_$idx")
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move step up")
                                }
                                IconButton(
                                    onClick = {
                                        if (idx < steps.lastIndex) {
                                            val item = steps.removeAt(idx)
                                            steps.add(idx + 1, item)
                                        }
                                    },
                                    enabled = idx < steps.lastIndex,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("move_step_down_$idx")
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move step down")
                                }
                                IconButton(
                                    onClick = { steps.removeAt(idx) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("delete_editor_step_$idx")
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove step",
                                        tint = CoralPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                // Add Step Form
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Add Step to Chain",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ShortcutStepKind.entries.forEach { kind ->
                                FilterChip(
                                    selected = draftKind == kind,
                                    onClick = { draftKind = kind },
                                    label = { Text(kind.displayName) },
                                    modifier = Modifier.testTag("step_kind_${kind.name.lowercase()}")
                                )
                            }
                        }

                        Text(
                            text = "1-Tap Action Presets",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CommandShortcutStepPresets.presets.forEach { preset ->
                                OutlinedButton(
                                    onClick = {
                                        steps.add(
                                            ShortcutStep(
                                                id = "step_${UUID.randomUUID().toString().take(8)}",
                                                kind = preset.kind,
                                                command = preset.command,
                                                label = preset.label,
                                                stopOnError = preset.kind != ShortcutStepKind.DELAY
                                            )
                                        )
                                        validationError = null
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("preset_step_${preset.id}")
                                ) {
                                    Text(preset.label)
                                }
                            }
                        }

                        OutlinedTextField(
                            value = draftCommand,
                            onValueChange = { draftCommand = it },
                            label = { Text("Command / Argument") },
                            placeholder = { Text(draftKind.placeholder) },
                            singleLine = draftKind != ShortcutStepKind.SARAH_ASK,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("new_step_command_input")
                        )

                        OutlinedTextField(
                            value = draftLabel,
                            onValueChange = { draftLabel = it.take(80) },
                            label = { Text("Step Label (optional)") },
                            placeholder = { Text("e.g. Open Gmail Inbox") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("new_step_label_input")
                        )

                        OutlinedButton(
                            onClick = {
                                val cmd = draftCommand.trim()
                                val normalizedCmd = if (draftKind == ShortcutStepKind.DELAY && cmd.isBlank()) "1000" else cmd
                                if (normalizedCmd.isBlank()) {
                                    validationError = "Enter a command or pick a 1-tap preset to add a step."
                                } else {
                                    steps.add(
                                        ShortcutStep(
                                            id = "step_${UUID.randomUUID().toString().take(8)}",
                                            kind = draftKind,
                                            command = normalizedCmd,
                                            label = draftLabel.trim(),
                                            stopOnError = draftKind != ShortcutStepKind.DELAY
                                        )
                                    )
                                    draftCommand = ""
                                    draftLabel = ""
                                    validationError = null
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("add_shortcut_step_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Append Step to Chain")
                        }
                    }
                }

                validationError?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("cancel_shortcut_editor_button")
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            when {
                                name.trim().isBlank() -> validationError = "Please enter a shortcut name."
                                triggerPhrase.trim().isBlank() -> validationError = "Please enter a voice trigger phrase."
                                steps.isEmpty() -> validationError = "Add at least one step to chain."
                                else -> {
                                    val parsedAliases = aliasesCsv
                                        .split(",")
                                        .map { it.trim() }
                                        .filter { it.isNotBlank() }
                                    val result = CommandShortcut(
                                        id = initialShortcut?.id ?: "sc_${UUID.randomUUID().toString().take(12)}",
                                        userId = initialShortcut?.userId?.ifBlank { userId } ?: userId,
                                        name = name.trim().take(80),
                                        triggerPhrase = triggerPhrase.trim().take(120),
                                        aliases = parsedAliases,
                                        category = category,
                                        description = description.trim().take(300),
                                        steps = steps.toList(),
                                        isEnabled = initialShortcut?.isEnabled ?: true,
                                        runCount = initialShortcut?.runCount ?: 0L,
                                        lastRunAtMs = initialShortcut?.lastRunAtMs ?: 0L,
                                        syncedToCloud = false,
                                        updatedAtMs = System.currentTimeMillis()
                                    )
                                    onSave(result)
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("save_shortcut_button")
                    ) {
                        Text("Save Shortcut")
                    }
                }
            }
        }
    }
}
