package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.TerminalExecutionBlock
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface

/**
 * Inline monospace Sandboxed Terminal output card rendered directly inside a Sarah chat bubble.
 */
@Composable
fun ChatTerminalOutputBlock(
    block: TerminalExecutionBlock,
    onRerunCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor = when {
        block.isBlocked -> CoralPrimary
        block.exitCode == 0 -> EmeraldHealthy
        else -> AmberSecondary
    }
    val statusLabel = when {
        block.isBlocked -> "BLOCKED"
        block.exitCode == 0 -> "EXIT 0"
        else -> "EXIT ${block.exitCode}"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianBg,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("chat_terminal_output_block")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (block.isBlocked) Icons.Rounded.Shield else Icons.Rounded.Terminal,
                        contentDescription = "Sandboxed terminal output",
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = block.workingDir,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(label = statusLabel, color = accentColor)
                    Text(
                        text = "${block.durationMs}ms",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = CyanTertiary
                    )
                    if (!block.isBlocked) {
                        IconButton(
                            onClick = { onRerunCommand("!${block.command}") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chat_terminal_rerun_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Re-run terminal command",
                                tint = EmeraldHealthy,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = CarbonSurface.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "$ ${block.command}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    ),
                    color = CyanTertiary,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            val outputVerticalScroll = rememberScrollState()
            val outputHorizontalScroll = rememberScrollState()
            Text(
                text = block.output.ifBlank { "(no output)" },
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                ),
                color = if (block.isBlocked) CoralPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(outputVerticalScroll)
                    .horizontalScroll(outputHorizontalScroll)
                    .padding(horizontal = 4.dp)
                    .testTag("chat_terminal_stdout")
            )
        }
    }
}

private data class QuickSandboxCommand(
    val label: String,
    val command: String,
    val tag: String
)

private val QUICK_SANDBOX_COMMANDS = listOf(
    QuickSandboxCommand("sysinfo", "!sysinfo", "sysinfo"),
    QuickSandboxCommand("uname -a", "!uname -a", "uname"),
    QuickSandboxCommand("free", "!free", "free"),
    QuickSandboxCommand("df", "!df", "df"),
    QuickSandboxCommand("ls", "!ls", "ls"),
    QuickSandboxCommand("ps", "!ps", "ps"),
    QuickSandboxCommand("net", "!net", "net"),
    QuickSandboxCommand("status", "!status", "status"),
    QuickSandboxCommand("help", "!help", "help")
)

/**
 * Collapsible quick-launch Sandboxed Terminal drawer above the chat composer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatSandboxedTerminalDrawer(
    onRunCommand: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianBg.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, EmeraldHealthy.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("chat_sandbox_terminal_drawer")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = EmeraldHealthy,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Sandboxed Local Terminal",
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldHealthy
                        )
                        Text(
                            text = "Prefix chat with !cmd or /run cmd • Jailed to /sandbox",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close terminal drawer",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QUICK_SANDBOX_COMMANDS.forEach { item ->
                    Surface(
                        onClick = { onRunCommand(item.command) },
                        shape = RoundedCornerShape(10.dp),
                        color = SlateSurface,
                        border = BorderStroke(1.dp, EmeraldHealthy.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sandbox_chip_${item.tag}")
                    ) {
                        Text(
                            text = "$ ${item.label}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                            color = CyanTertiary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
