package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.example.core.security.TerminalThemeStyle
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SlateSurface

@Composable
internal fun TerminalResetConfirmDialog(
    onDismiss: () -> Unit,
    onConfirmReset: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CarbonSurface,
        title = { Text("Reset Sarah-Neural Weights?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Text(
                text = "This restores local MLP, Hebbian, and Room weight matrices to the calibrated v1 baseline and re-runs warmup initialization.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmReset,
                colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_weight_reset_button")
            ) {
                Text("Reset Weights")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
internal fun TerminalCustomizeDialog(
    initialPrompt: String,
    initialTheme: TerminalThemeStyle,
    onDismiss: () -> Unit,
    onSave: (String, TerminalThemeStyle) -> Unit
) {
    var promptText by remember(initialPrompt) { mutableStateOf(initialPrompt) }
    var selectedTheme by remember(initialTheme) { mutableStateOf(initialTheme) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CarbonSurface,
        title = { Text("Customize Terminal", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it },
                    label = { Text("Shell Prompt Prefix") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("terminal_prompt_edit")
                )
                Text("Accent Palette", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TerminalThemeStyle.entries.forEach { theme ->
                        val active = selectedTheme == theme
                        val color = Color(theme.hexAccent)
                        Surface(
                            onClick = { selectedTheme = theme },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) color.copy(alpha = 0.16f) else SlateSurface,
                            border = BorderStroke(1.dp, if (active) color else GraphiteBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = theme.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (active) color else MaterialTheme.colorScheme.onSurface
                                )
                                StatusPill(
                                    label = if (active) "ACTIVE" else "SELECT",
                                    color = if (active) color else CyanTertiary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(promptText, selectedTheme) },
                colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("terminal_save_config_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel")
            }
        }
    )
}
