package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.SynapticFiringEvent
import com.example.ai.v2.ActionLogEntry
import com.example.ai.v2.NetworkGateSnapshot
import com.example.ai.v2.ThermalGovernanceState
import com.example.data.local.AuditLogEntity
import com.example.data.local.TerminalHistoryEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class RetroPhosphorTheme(
    val label: String,
    val primary: Color,
    val dim: Color,
    val alert: Color,
    val screenBg: Color,
    val bezelBg: Color
) {
    PHOSPHOR_GREEN(
        label = "P31 GRN",
        primary = Color(0xFF39FF88),
        dim = Color(0xFF1F9D55),
        alert = Color(0xFFFFB347),
        screenBg = Color(0xFF040B06),
        bezelBg = Color(0xFF0A140D)
    ),
    PHOSPHOR_AMBER(
        label = "P3 AMB",
        primary = Color(0xFFFFB347),
        dim = Color(0xFFB3741B),
        alert = Color(0xFFFF6E6E),
        screenBg = Color(0xFF0D0803),
        bezelBg = Color(0xFF160F06)
    ),
    PHOSPHOR_CYAN(
        label = "CYBER CY",
        primary = Color(0xFF5CE1E6),
        dim = Color(0xFF288D94),
        alert = Color(0xFFFF7A9E),
        screenBg = Color(0xFF030A0F),
        bezelBg = Color(0xFF08131B)
    )
}

enum class RetroTerminalTab(val label: String) {
    CONSOLE("CONSOLE"),
    SYSTEM_LOGS("SYS LOGS")
}

enum class RetroLogFilter(val label: String) {
    ALL("ALL"),
    AUDIT("AUDIT"),
    GOVERNOR("GOV/SYS"),
    NEURAL("NEURAL")
}

data class RetroSystemLogLine(
    val id: String,
    val timestampMs: Long,
    val formattedTime: String,
    val source: RetroLogFilter,
    val badge: String,
    val severityOk: Boolean,
    val summary: String,
    val metadata: String
)

private val RETRO_ADMIN_QUICK_COMMANDS = listOf(
    "status",
    "health check",
    "model inspect",
    "tensors",
    "audit tail",
    "doctor",
    "apps list",
    "screen read",
    "notifications list",
    "apps guide gmail",
    "model train",
    "model prune",
    "flush sync",
    "uname -a",
    "skills list",
    "help",
    "clear"
)

fun buildRetroSystemLogFeed(
    auditLogs: List<AuditLogEntity>,
    v2ActionLog: List<ActionLogEntry>,
    neuralLogEvents: List<SynapticFiringEvent>,
    filter: RetroLogFilter = RetroLogFilter.ALL,
    query: String = ""
): List<RetroSystemLogLine> {
    val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
    val lines = mutableListOf<RetroSystemLogLine>()

    if (filter == RetroLogFilter.ALL || filter == RetroLogFilter.AUDIT) {
        auditLogs.forEach { audit ->
            lines += RetroSystemLogLine(
                id = "audit_${audit.id}",
                timestampMs = audit.createdAtMs,
                formattedTime = formatter.format(Date(audit.createdAtMs)),
                source = RetroLogFilter.AUDIT,
                badge = "AUDIT/${audit.status.uppercase(Locale.US)}",
                severityOk = !audit.status.contains("err", ignoreCase = true) &&
                    !audit.status.contains("block", ignoreCase = true) &&
                    !audit.status.contains("fail", ignoreCase = true),
                summary = "${audit.pipeline}: ${audit.action} :: ${audit.detail}",
                metadata = "${audit.latencyMs}ms • #${audit.integrityHash.take(8)}"
            )
        }
    }

    if (filter == RetroLogFilter.ALL || filter == RetroLogFilter.GOVERNOR) {
        v2ActionLog.forEach { entry ->
            lines += RetroSystemLogLine(
                id = "gov_${entry.id}",
                timestampMs = entry.timestampMs,
                formattedTime = formatter.format(Date(entry.timestampMs)),
                source = RetroLogFilter.GOVERNOR,
                badge = "GOV/${entry.lane.badge}",
                severityOk = !entry.outcome.contains("error", ignoreCase = true) &&
                    !entry.outcome.contains("blocked", ignoreCase = true) &&
                    !entry.outcome.contains("denied", ignoreCase = true),
                summary = "${entry.action} -> ${entry.outcome}",
                metadata = "${entry.latencyMs}ms • ${entry.bytesOut}B out"
            )
        }
    }

    if (filter == RetroLogFilter.ALL || filter == RetroLogFilter.NEURAL) {
        neuralLogEvents.forEach { ev ->
            val confPct = (ev.confidence * 100).toInt()
            val detailSuffix = if (ev.detail.isNotBlank()) " • ${ev.detail}" else ""
            lines += RetroSystemLogLine(
                id = "neu_${ev.id}",
                timestampMs = ev.timestampMs,
                formattedTime = formatter.format(Date(ev.timestampMs)),
                source = RetroLogFilter.NEURAL,
                badge = ev.type.badge,
                severityOk = true,
                summary = "#${ev.sequenceNumber} ${ev.expertLabel}/${ev.conceptLabel}$detailSuffix",
                metadata = "${ev.activeNeurons}/${ev.totalNeurons}n • ${confPct}% • ${ev.latencyMs}ms"
            )
        }
    }

    val cleanQuery = query.trim()
    return lines
        .asSequence()
        .filter { line ->
            cleanQuery.isBlank() ||
                line.summary.contains(cleanQuery, ignoreCase = true) ||
                line.badge.contains(cleanQuery, ignoreCase = true) ||
                line.metadata.contains(cleanQuery, ignoreCase = true)
        }
        .sortedByDescending { it.timestampMs }
        .take(60)
        .toList()
}

/**
 * Specialized Retro-Terminal Mode rendered inside [SarahStageHost].
 * Features a CRT phosphor bezel with raster scanlines, blinking block cursor,
 * administrative command shell, and unified live system logs viewer.
 */
@Composable
fun RetroTerminalStageView(
    cmdInput: String,
    onCmdInputChange: (String) -> Unit,
    terminalPrompt: String,
    terminalHistory: List<TerminalHistoryEntity>,
    auditLogs: List<AuditLogEntity>,
    v2ActionLog: List<ActionLogEntry>,
    neuralLogEvents: List<SynapticFiringEvent>,
    thermalState: ThermalGovernanceState,
    networkGate: NetworkGateSnapshot,
    isExpanded: Boolean,
    onExecuteCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var phosphor by remember { mutableStateOf(RetroPhosphorTheme.PHOSPHOR_GREEN) }
    var activeTab by remember { mutableStateOf(RetroTerminalTab.CONSOLE) }
    var logFilter by remember { mutableStateOf(RetroLogFilter.ALL) }
    var logSearchQuery by remember { mutableStateOf("") }

    val totalLogCount = auditLogs.size + v2ActionLog.size + neuralLogEvents.size
    val filteredLogs = remember(auditLogs, v2ActionLog, neuralLogEvents, logFilter, logSearchQuery) {
        buildRetroSystemLogFeed(
            auditLogs = auditLogs,
            v2ActionLog = v2ActionLog,
            neuralLogEvents = neuralLogEvents,
            filter = logFilter,
            query = logSearchQuery
        )
    }

    val cursorTransition = rememberInfiniteTransition(label = "retro_crt_cursor")
    val cursorAlpha by cursorTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 540, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "retro_crt_cursor_alpha"
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("stage_scene_terminal")
    ) {
        // Outer CRT Monitor Chassis
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = phosphor.screenBg,
            border = BorderStroke(1.5.dp, phosphor.primary.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("stage_retro_terminal_chassis")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        // Subtle phosphor radial glow + horizontal CRT raster scanlines
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    phosphor.primary.copy(alpha = 0.08f),
                                    Color.Transparent
                                )
                            )
                        )
                        val stepPx = 3.dp.toPx()
                        var y = 0f
                        while (y < size.height) {
                            drawLine(
                                color = phosphor.primary.copy(alpha = 0.045f),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1f
                            )
                            y += stepPx
                        }
                    }
            ) {
                Column(
                    modifier = Modifier.padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // CRT Status & Phosphor / Tab Control Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(phosphor.bezelBg, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = phosphor.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "TTY0 // SARAH-ADMIN",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp
                                ),
                                color = phosphor.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "█",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = phosphor.primary.copy(alpha = cursorAlpha)
                            )
                            Text(
                                text = if (networkGate.localOnlyEnabled) "[0B-JAIL]" else "[NET-OK]",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
                                ),
                                color = phosphor.dim,
                                maxLines = 1
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            RetroControlPill(
                                label = phosphor.label,
                                selected = false,
                                phosphor = phosphor,
                                onClick = {
                                    val entries = RetroPhosphorTheme.entries
                                    phosphor = entries[(phosphor.ordinal + 1) % entries.size]
                                },
                                modifier = Modifier.testTag("stage_retro_phosphor_button")
                            )
                            RetroControlPill(
                                label = RetroTerminalTab.CONSOLE.label,
                                selected = activeTab == RetroTerminalTab.CONSOLE,
                                phosphor = phosphor,
                                onClick = { activeTab = RetroTerminalTab.CONSOLE },
                                modifier = Modifier.testTag("stage_terminal_tab_shell")
                            )
                            RetroControlPill(
                                label = "${RetroTerminalTab.SYSTEM_LOGS.label} ($totalLogCount)",
                                selected = activeTab == RetroTerminalTab.SYSTEM_LOGS,
                                phosphor = phosphor,
                                onClick = { activeTab = RetroTerminalTab.SYSTEM_LOGS },
                                modifier = Modifier.testTag("stage_terminal_tab_logs")
                            )
                        }
                    }

                    // Active Sub-View: Administrative Shell OR Live System Logs
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            val forward = targetState == RetroTerminalTab.SYSTEM_LOGS
                            (slideInHorizontally(tween(220)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(180))) togetherWith
                                (slideOutHorizontally(tween(180)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(140)))
                        },
                        label = "retro_terminal_tab_content"
                    ) { tab ->
                        when (tab) {
                            RetroTerminalTab.CONSOLE -> {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    // Command Input Row (preserves stage_terminal_input & stage_terminal_run_button)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = cmdInput,
                                            onValueChange = onCmdInputChange,
                                            placeholder = {
                                                Text(
                                                    text = "status, health check, audit tail, tensors...",
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                    color = phosphor.dim,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            prefix = {
                                                Text(
                                                    text = "$ ",
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = phosphor.primary
                                                )
                                            },
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                fontFamily = FontFamily.Monospace,
                                                color = phosphor.primary
                                            ),
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                            keyboardActions = KeyboardActions(
                                                onSend = {
                                                    val clean = cmdInput.trim()
                                                    if (clean.isNotEmpty()) {
                                                        onCmdInputChange("")
                                                        onExecuteCommand(clean)
                                                    }
                                                }
                                            ),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = phosphor.primary,
                                                unfocusedBorderColor = phosphor.dim.copy(alpha = 0.6f),
                                                focusedContainerColor = phosphor.bezelBg,
                                                unfocusedContainerColor = phosphor.bezelBg,
                                                cursorColor = phosphor.primary
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("stage_terminal_input")
                                        )

                                        Button(
                                            onClick = {
                                                val clean = cmdInput.trim()
                                                if (clean.isNotEmpty()) {
                                                    onCmdInputChange("")
                                                    onExecuteCommand(clean)
                                                }
                                            },
                                            enabled = cmdInput.isNotBlank(),
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = phosphor.primary,
                                                contentColor = phosphor.screenBg,
                                                disabledContainerColor = phosphor.dim.copy(alpha = 0.25f),
                                                disabledContentColor = phosphor.dim
                                            ),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("stage_terminal_run_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "Execute terminal command"
                                            )
                                        }
                                    }

                                    // Admin Quick Command Matrix
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        RETRO_ADMIN_QUICK_COMMANDS.forEach { quick ->
                                            RetroControlPill(
                                                label = "> $quick",
                                                selected = false,
                                                phosphor = phosphor,
                                                onClick = { onExecuteCommand(quick) },
                                                modifier = Modifier.testTag("stage_terminal_quick_${quick.replace(' ', '_')}")
                                            )
                                        }
                                    }

                                    HorizontalDivider(color = phosphor.dim.copy(alpha = 0.35f))

                                    // CRT Terminal Scrollback Buffer
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = if (isExpanded) 280.dp else 130.dp)
                                            .verticalScroll(rememberScrollState())
                                            .testTag("stage_retro_terminal_output")
                                    ) {
                                        if (terminalHistory.isEmpty()) {
                                            Text(
                                                text = "TTY0 READY (${thermalState.severity.label}) // Run 'status', 'audit tail', or 'help'.",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = phosphor.primary
                                            )
                                        } else {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                terminalHistory.take(8).forEach { entry ->
                                                    val exitOk = entry.exitCode == 0
                                                    Column(
                                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(phosphor.bezelBg.copy(alpha = 0.72f))
                                                            .clickable { onCmdInputChange(entry.command) }
                                                            .padding(8.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = "$terminalPrompt ${entry.command}",
                                                                style = MaterialTheme.typography.labelMedium.copy(
                                                                    fontFamily = FontFamily.Monospace,
                                                                    fontWeight = FontWeight.Bold
                                                                ),
                                                                color = phosphor.primary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            Spacer(Modifier.width(6.dp))
                                                            Text(
                                                                text = "[${if (exitOk) "OK" else "ERR"}:${entry.exitCode} • ${entry.durationMs}ms]",
                                                                style = MaterialTheme.typography.labelSmall.copy(
                                                                    fontFamily = FontFamily.Monospace,
                                                                    fontSize = 10.sp
                                                                ),
                                                                color = if (exitOk) phosphor.dim else phosphor.alert
                                                            )
                                                        }
                                                        Text(
                                                            text = entry.output.take(900),
                                                            style = MaterialTheme.typography.bodySmall.copy(
                                                                fontFamily = FontFamily.Monospace,
                                                                lineHeight = 16.sp
                                                            ),
                                                            color = phosphor.primary.copy(alpha = 0.88f)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            RetroTerminalTab.SYSTEM_LOGS -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // Filter Strip + Audit Tail Action
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RetroLogFilter.entries.forEach { filter ->
                                            RetroControlPill(
                                                label = filter.label,
                                                selected = logFilter == filter,
                                                phosphor = phosphor,
                                                onClick = { logFilter = filter },
                                                modifier = Modifier.testTag("retro_log_filter_${filter.name.lowercase(Locale.US)}")
                                            )
                                        }
                                        RetroControlPill(
                                            label = "> audit tail",
                                            selected = false,
                                            phosphor = phosphor,
                                            onClick = { onExecuteCommand("audit tail") },
                                            modifier = Modifier.testTag("retro_log_audit_tail_button")
                                        )
                                    }

                                    // Grep Filter Box
                                    OutlinedTextField(
                                        value = logSearchQuery,
                                        onValueChange = { logSearchQuery = it },
                                        placeholder = {
                                            Text(
                                                text = "grep system logs (action, lane, hash...)",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = phosphor.dim,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Search,
                                                contentDescription = "Filter system logs",
                                                tint = phosphor.dim,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            color = phosphor.primary
                                        ),
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = phosphor.primary,
                                            unfocusedBorderColor = phosphor.dim.copy(alpha = 0.55f),
                                            focusedContainerColor = phosphor.bezelBg,
                                            unfocusedContainerColor = phosphor.bezelBg,
                                            cursorColor = phosphor.primary
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("retro_log_search_input")
                                    )

                                    HorizontalDivider(color = phosphor.dim.copy(alpha = 0.35f))

                                    // Unified System Logs CRT Feed
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = if (isExpanded) 320.dp else 185.dp)
                                            .verticalScroll(rememberScrollState())
                                            .testTag("stage_retro_system_logs")
                                    ) {
                                        if (filteredLogs.isEmpty()) {
                                            Text(
                                                text = "[SYS LOG BUFFER EMPTY — RUN 'status' OR 'audit tail' TO STREAM TELEMETRY]",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = phosphor.dim
                                            )
                                        } else {
                                            filteredLogs.forEach { log ->
                                                val accent = if (log.severityOk) phosphor.primary else phosphor.alert
                                                Column(
                                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(phosphor.bezelBg.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "[${log.formattedTime}] [${log.badge}]",
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontFamily = FontFamily.Monospace,
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 10.sp
                                                            ),
                                                            color = accent
                                                        )
                                                        Text(
                                                            text = log.metadata,
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontFamily = FontFamily.Monospace,
                                                                fontSize = 10.sp
                                                            ),
                                                            color = phosphor.dim
                                                        )
                                                    }
                                                    Text(
                                                        text = log.summary,
                                                        style = MaterialTheme.typography.bodySmall.copy(
                                                            fontFamily = FontFamily.Monospace,
                                                            fontSize = 11.sp,
                                                            lineHeight = 15.sp
                                                        ),
                                                        color = accent.copy(alpha = 0.9f),
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RetroControlPill(
    label: String,
    selected: Boolean,
    phosphor: RetroPhosphorTheme,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) phosphor.primary.copy(alpha = 0.22f) else phosphor.bezelBg,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) phosphor.primary else phosphor.dim.copy(alpha = 0.55f)
        ),
        modifier = modifier.minimumInteractiveComponentSize()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 10.sp
            ),
            color = if (selected) phosphor.primary else phosphor.dim,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
