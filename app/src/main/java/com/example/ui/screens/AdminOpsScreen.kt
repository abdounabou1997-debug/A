package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.BatteryPowerSnapshot
import com.example.ai.BatteryUsageService
import com.example.ai.InferenceLatencySnapshot
import com.example.ai.ModelWorkspaceMetrics
import com.example.ai.NeuralSnapshotSummary
import com.example.ai.NeuralWorkloadCategory
import com.example.ai.PowerOptimizationProfile
import com.example.ai.SynapticFiringEvent
import com.example.ai.WeightPruningService
import com.example.core.security.SarahSettingsState
import com.example.data.local.AuditLogEntity
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.IncidentAlertEntity
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralWeightMatrixEntity
import com.example.data.sync.ConflictResolutionStrategy
import com.example.data.sync.MatrixResolutionOutcome
import com.example.data.sync.SyncProgressState
import com.example.data.sync.SyncSummary
import com.example.ui.SarahViewModel.RecoveryAction
import com.example.ui.SystemTelemetryState
import com.example.ui.components.InferenceLatencyMonitorCard
import com.example.ai.PersonalityContextMode
import com.example.ai.PersonalityDriverSnapshot
import com.example.ui.components.NeuralContextModeCard
import com.example.ui.components.NeuralLogCard
import com.example.ui.components.NeuralSnapshotCard
import com.example.ui.components.RoomFirestoreSyncIndicator
import com.example.ui.components.StatusPill
import com.example.ui.components.SynapticFiringHeatmapCard
import com.example.ui.components.TelemetrySparklineCard
import com.example.ui.components.WarmActionChip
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminOpsScreen(
    userEmail: String?,
    telemetry: SystemTelemetryState,
    modelMetrics: ModelWorkspaceMetrics?,
    settings: SarahSettingsState,
    incidents: List<IncidentAlertEntity>,
    auditLogs: List<AuditLogEntity>,
    weightMatrices: List<NeuralWeightMatrixEntity> = emptyList(),
    activationState: NeuralActivationStateEntity? = null,
    hebbianNodes: List<HebbianMemoryNodeEntity> = emptyList(),
    syncSummary: SyncSummary? = null,
    syncProgress: SyncProgressState = SyncProgressState(),
    isSyncing: Boolean = false,
    batteryPower: BatteryPowerSnapshot = BatteryPowerSnapshot(),
    inferenceLatency: InferenceLatencySnapshot = InferenceLatencySnapshot(),
    recentNeuralAlertsCount: Int = 0,
    onRunLatencyProbe: () -> Unit = {},
    onClearLatencyMonitor: () -> Unit = {},
    onRunSelfHealCheck: (() -> Unit)? = null,
    pruningServiceStatus: WeightPruningService.PruningStatus = WeightPruningService.PruningStatus(),
    neuralLogEvents: List<SynapticFiringEvent> = emptyList(),
    isNeuralLogPaused: Boolean = false,
    onToggleNeuralLogPaused: () -> Unit = {},
    onClearNeuralLog: () -> Unit = {},
    onFireNeuralProbe: () -> Unit = {},
    localSnapshots: List<NeuralSnapshotSummary> = emptyList(),
    isCreatingSnapshot: Boolean = false,
    onSaveLocalSnapshot: (String) -> Unit = {},
    onExportSnapshotToUri: (Uri, String) -> Unit = { _, _ -> },
    onDeleteLocalSnapshot: (String) -> Unit = {},
    onRefreshBatteryTelemetry: () -> Unit = {},
    onResetBatteryTelemetry: () -> Unit = {},
    onToggleBatteryEcoMode: () -> Unit = {},
    onSyncNow: (ConflictResolutionStrategy) -> Unit = {},
    onToggleCapability: (
        allowWeb: Boolean?,
        allowGithub: Boolean?,
        allowStorage: Boolean?,
        allowEvolution: Boolean?
    ) -> Unit,
    onResolveIncident: (String, String) -> Unit,
    onRunRecovery: (RecoveryAction) -> Unit,
    onSignOut: () -> Unit,
    personalityState: PersonalityDriverSnapshot = PersonalityDriverSnapshot(),
    voicePersonalityProfile: com.example.ai.VoicePersonalityProfile = com.example.ai.VoicePersonalityProfile(),
    onSelectContextMode: (PersonalityContextMode) -> Unit = {},
    onToggleLocalOnlyMode: (Boolean) -> Unit = {},
    quantumDiagnostics: com.example.ai.quantum.QuantumDiagnosticsSnapshot = com.example.ai.quantum.QuantumDiagnosticsSnapshot(),
    onRunQuantumPrune: () -> Unit = {},
    onCollapseQuantumEntanglement: () -> Unit = {},
    onRunQuantumTrainStep: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
            .testTag("admin_ops_list")
    ) {
        // 1. Live System Telemetry
        item {
            val latestLatency = telemetry.latencyHistoryMs.lastOrNull()?.toInt() ?: 16
            TelemetrySparklineCard(
                title = "Cognitive Pipeline Latency",
                valueLabel = "${latestLatency}ms • ${if (telemetry.isOnline) "ONLINE" else "OFFLINE"}",
                samples = telemetry.latencyHistoryMs,
                accentColor = CyanTertiary,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 1-latency. Sarah-Neural v1 Inference Latency Monitor (Line Chart + Percentiles)
        item {
            InferenceLatencyMonitorCard(
                snapshot = inferenceLatency,
                onRunProbe = onRunLatencyProbe,
                onClearHistory = onClearLatencyMonitor,
                recentAlertsCount = recentNeuralAlertsCount,
                onRunSelfHealCheck = onRunSelfHealCheck,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 1-quantum. Quantum-Inspired Neural Diagnostics (Bloch Sphere, SI Trend, Entanglement Heatmap)
        item {
            com.example.ui.components.QuantumMetricsSection(
                snapshot = quantumDiagnostics,
                onRunQuantumPrune = onRunQuantumPrune,
                onCollapseEntanglement = onCollapseQuantumEntanglement,
                onRunQuantumTrainStep = onRunQuantumTrainStep,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 1a. BatteryUsageService — Sarah-Neural v1 Power Monitor
        item {
            SarahNeuralPowerCard(
                batteryPower = batteryPower,
                onRefresh = onRefreshBatteryTelemetry,
                onReset = onResetBatteryTelemetry,
                onToggleEcoMode = onToggleBatteryEcoMode,
                modifier = Modifier.fillMaxWidth()
            )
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
                            Icon(Icons.Rounded.Memory, contentDescription = null, tint = CoralPrimary)
                            Text("Sarah-Neural v1 & Device Resources", style = MaterialTheme.typography.titleSmall)
                        }
                        StatusPill(
                            label = if (modelMetrics?.isHealthy == true) "WEIGHTS HEALTHY" else "INSTALLING",
                            color = if (modelMetrics?.isHealthy == true) EmeraldHealthy else AmberSecondary
                        )
                    }
                    Text(
                        text = "JVM Heap: ${telemetry.usedHeapMb}/${telemetry.maxHeapMb} MB  •  Device RAM Free: ${telemetry.availRamMb}/${telemetry.totalRamMb} MB",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanTertiary
                    )
                    Text(
                        text = "Pending Firestore Sync Queue: ${telemetry.pendingSyncCount} items",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    modelMetrics?.let { m ->
                        Text(
                            text = "Installed: ${m.installedPath} (${m.totalBytes / 1024} KB • ${m.parameterCount} params • ${m.epochsTrained} epochs)",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "MLP Acc: ${(m.mlpTrainingAccuracy * 100).toInt()}% • Hebbian Steps: ${m.hebbianUpdates} • Synaptic Norm: ${"%.3f".format(Locale.US, m.synapticFrobeniusNorm)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = EmeraldHealthy
                        )
                        m.artifacts.forEach { art ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = art.fileName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${art.sizeBytes} B",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = AmberSecondary
                                )
                            }
                        }
                    }
                    Text(
                        text = "Room SQLite Persistence: ${weightMatrices.size} matrices • ${hebbianNodes.size} Hebbian nodes • Session Energy=${"%.3f".format(Locale.US, activationState?.synapticEnergy ?: 0f)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = CyanTertiary
                    )
                }
            }
        }

        // 1a-2. Neural Node Efficiency Summary Card (Active vs Pruned)
        item {
            NeuralNodeEfficiencyCard(
                hebbianNodes = hebbianNodes,
                settings = settings,
                pruningStatus = pruningServiceStatus,
                onPruneNow = { onRunRecovery(RecoveryAction.PRUNE_WEIGHTS) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 1a-3. Real-Time Synaptic Firing Intensity Heatmap across Memory Nodes
        item {
            SynapticFiringHeatmapCard(
                hebbianNodes = hebbianNodes,
                recentEvents = neuralLogEvents,
                onFirePulse = onFireNeuralProbe,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 1a-4. Sarah-Neural Context Mode Switcher (PersonalityDriver Trait Weighting)
        item {
            NeuralContextModeCard(
                personalityState = personalityState,
                voicePersonalityProfile = voicePersonalityProfile,
                onSelectContextMode = onSelectContextMode,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 1a-3. Neural Log — Real-time Synaptic Firing Stream
        item {
            NeuralLogCard(
                events = neuralLogEvents,
                isPaused = isNeuralLogPaused,
                onTogglePaused = onToggleNeuralLogPaused,
                onClear = onClearNeuralLog,
                onFireProbe = onFireNeuralProbe,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 1a-4. Memory State Snapshots (Local Backup & SAF Version Control Export)
        item {
            NeuralSnapshotCard(
                snapshots = localSnapshots,
                isCreatingSnapshot = isCreatingSnapshot,
                onSaveLocalSnapshot = onSaveLocalSnapshot,
                onExportSnapshotToUri = onExportSnapshotToUri,
                onDeleteSnapshot = onDeleteLocalSnapshot,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 1b. DataSyncManager (Room <-> Firestore + Weight Matrix Conflict Resolution)
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("data_sync_manager_card")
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, tint = CyanTertiary)
                            Text("DataSyncManager • FedAvg Sync", style = MaterialTheme.typography.titleSmall)
                        }
                        StatusPill(
                            label = if (isSyncing) "SYNCING" else (syncSummary?.strategy?.name ?: "FEDERATED_AVG"),
                            color = if (isSyncing) AmberSecondary else EmeraldHealthy
                        )
                    }
                    RoomFirestoreSyncIndicator(
                        syncProgress = syncProgress,
                        isSyncing = isSyncing,
                        isOnline = telemetry.isOnline,
                        pendingSyncCount = telemetry.pendingSyncCount,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (syncSummary == null) {
                        Text(
                            text = "Bidirectional Room <-> Firestore sync with CRC-32 verification and FedAvg conflict resolution for neural weights & Hebbian memory nodes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "Memories: +${syncSummary.memoriesPushed} pushed, +${syncSummary.memoriesPulled} pulled • Hebbian: +${syncSummary.hebbianNodesPushed} pushed, +${syncSummary.hebbianNodesPulled} pulled, ${syncSummary.hebbianNodesMerged} merged",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = CyanTertiary
                        )
                        Text(
                            text = "Associations (KG/Markov): +${syncSummary.associationsPushed} pushed, +${syncSummary.associationsPulled} pulled • Skills restored=${syncSummary.skillsPulled} • Activation=${if (syncSummary.activationStateSynced) "SYNCED" else "CURRENT"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = EmeraldHealthy
                        )
                        syncSummary.matrixDecisions.forEach { d ->
                            val decColor = when (d.outcome) {
                                MatrixResolutionOutcome.MERGED_FEDAVG -> CoralPrimary
                                MatrixResolutionOutcome.SKIPPED_INVALID -> CrimsonAlert
                                else -> EmeraldHealthy
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${d.matrixId} (rev ${d.resolvedRevision}, ep ${d.resolvedEpochs})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = d.outcome.name,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = decColor
                                )
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onSyncNow(ConflictResolutionStrategy.FEDERATED_AVG) },
                            enabled = !isSyncing,
                            colors = ButtonDefaults.buttonColors(containerColor = CyanTertiary),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sync_data_manager_button")
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isSyncing) "Syncing..." else "Sync Room & Weights Now")
                        }
                    }
                }
            }
        }

        // 2. Zero-Trust Capability Gates & Account Session
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier.fillMaxWidth()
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = EmeraldHealthy)
                            Text("Zero-Trust Security Policy", style = MaterialTheme.typography.titleSmall)
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("admin_sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sign Out")
                        }
                    }
                    if (!userEmail.isNullOrBlank()) {
                        Text(
                            text = "Authenticated operator: $userEmail",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanTertiary
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (settings.localOnlyMode) EmeraldHealthy.copy(alpha = 0.14f) else SlateSurface,
                        border = BorderStroke(
                            1.dp,
                            if (settings.localOnlyMode) EmeraldHealthy else GraphiteBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("local_only_mode_card")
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Local-Only Privacy Mode",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (settings.localOnlyMode) EmeraldHealthy else MaterialTheme.colorScheme.onSurface
                                        )
                                        StatusPill(
                                            label = if (settings.localOnlyMode) "LOCAL-ONLY" else "CLOUD SYNC",
                                            color = if (settings.localOnlyMode) EmeraldHealthy else CyanTertiary
                                        )
                                    }
                                    Text(
                                        text = "Disables Firestore cloud sync and restricts Sarah to 100% on-device processing.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.localOnlyMode,
                                    onCheckedChange = onToggleLocalOnlyMode,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = ObsidianBg,
                                        checkedTrackColor = EmeraldHealthy
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("local_only_mode_switch")
                                )
                            }
                        }
                    }
                    PolicyToggleRow(
                        label = "Live Web Research Pipeline",
                        checked = settings.allowWebResearch && !settings.localOnlyMode,
                        tag = "toggle_web_research",
                        onCheckedChange = { onToggleCapability(it, null, null, null) }
                    )
                    PolicyToggleRow(
                        label = "GitHub Repository Access",
                        checked = settings.allowGithubAccess,
                        tag = "toggle_github_access",
                        onCheckedChange = { onToggleCapability(null, it, null, null) }
                    )
                    PolicyToggleRow(
                        label = "Scoped Storage SAF Indexing",
                        checked = settings.allowStorageIndexing,
                        tag = "toggle_storage_indexing",
                        onCheckedChange = { onToggleCapability(null, null, it, null) }
                    )
                    PolicyToggleRow(
                        label = "Background WorkManager Evolution",
                        checked = settings.allowBackgroundEvolution,
                        tag = "toggle_background_evolution",
                        onCheckedChange = { onToggleCapability(null, null, null, it) }
                    )
                }
            }
        }

        // 3. One-Tap Recovery Tools
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, AmberSecondary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Build, contentDescription = null, tint = AmberSecondary)
                        Text("Rapid Incident Recovery Tools", style = MaterialTheme.typography.titleSmall)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecoveryButton("Flush Sync Queue", "recovery_flush_sync") {
                            onRunRecovery(RecoveryAction.FLUSH_SYNC)
                        }
                        RecoveryButton("Run Replay Epoch", "recovery_replay_train") {
                            onRunRecovery(RecoveryAction.REPLAY_TRAIN)
                        }
                        RecoveryButton("Reset Model Weights", "recovery_reset_weights") {
                            onRunRecovery(RecoveryAction.RESET_MODEL_WEIGHTS)
                        }
                        RecoveryButton("Wipe GitHub PAT", "recovery_wipe_pat") {
                            onRunRecovery(RecoveryAction.WIPE_GITHUB_TOKEN)
                        }
                        RecoveryButton("Trigger Drill Alert", "recovery_drill_alert") {
                            onRunRecovery(RecoveryAction.DIAGNOSTIC_TEST_ALERT)
                        }
                        RecoveryButton("Prune Near-Zero Nodes", "recovery_prune_weights") {
                            onRunRecovery(RecoveryAction.PRUNE_WEIGHTS)
                        }
                    }
                }
            }
        }

        // 4. Incident Alerts Queue
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CoralPrimary)
                Text("Incident Alerts (${incidents.count { it.status != "resolved" }} active)", style = MaterialTheme.typography.titleMedium)
            }
        }

        if (incidents.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, GraphiteBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No active incidents. All pipelines operating nominally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldHealthy,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(incidents, key = { it.id }) { alert ->
                val sevColor = when (alert.severity) {
                    "CRITICAL" -> CrimsonAlert
                    "WARN" -> AmberSecondary
                    else -> CyanTertiary
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, sevColor.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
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
                            Text("${alert.severity} • ${alert.component}", style = MaterialTheme.typography.titleSmall, color = sevColor)
                            StatusPill(alert.status.uppercase(Locale.US), sevColor)
                        }
                        Text(alert.message, style = MaterialTheme.typography.bodySmall)
                        if (alert.status != "resolved") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (alert.status == "open") {
                                    OutlinedButton(onClick = { onResolveIncident(alert.id, "acknowledged") }) {
                                        Text("Acknowledge")
                                    }
                                }
                                Button(
                                    onClick = { onResolveIncident(alert.id, "resolved") },
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldHealthy)
                                ) {
                                    Text("Resolve")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Immutable SHA-256 Audit Log
        item {
            Text(
                text = "SHA-256 Chained Audit Trail (${auditLogs.size})",
                style = MaterialTheme.typography.titleMedium,
                color = CyanTertiary
            )
        }

        items(auditLogs.take(40), key = { it.id }) { log ->
            val stColor = when (log.status) {
                "SUCCESS" -> EmeraldHealthy
                "DENIED", "ERROR" -> CrimsonAlert
                else -> AmberSecondary
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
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
                            text = "${log.pipeline}:${log.action}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        StatusPill("${log.status} • ${log.latencyMs}ms", stColor)
                    }
                    Text(log.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "sha256:${log.integrityHash.take(24)}...",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = CyanTertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun PolicyToggleRow(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CoralPrimary,
                checkedTrackColor = CoralPrimary.copy(alpha = 0.35f)
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun RecoveryButton(
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, AmberSecondary.copy(alpha = 0.6f)),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(tag)
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = AmberSecondary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SarahNeuralPowerCard(
    batteryPower: BatteryPowerSnapshot,
    onRefresh: () -> Unit,
    onReset: () -> Unit,
    onToggleEcoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeColor = when {
        batteryPower.isCharging -> EmeraldHealthy
        batteryPower.recommendedProfile == PowerOptimizationProfile.ECO_SAVER || batteryPower.batteryPercent <= 20 -> CrimsonAlert
        batteryPower.estimatedNeuralPowerMw > 260f -> AmberSecondary
        else -> CoralPrimary
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, AmberSecondary.copy(alpha = 0.45f)),
        tonalElevation = 2.dp,
        modifier = modifier.testTag("battery_usage_card")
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (batteryPower.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = AmberSecondary
                    )
                    Text(
                        text = stringResource(R.string.battery_monitor_title),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                StatusPill(
                    label = "${batteryPower.batteryPercent}% • ${batteryPower.chargeSource}",
                    color = badgeColor
                )
            }

            // Hardware battery & thermal strip
            Text(
                text = buildString {
                    append(batteryPower.recommendedProfile.label)
                    append(" • Thermal ${batteryPower.thermalStatusLabel}")
                    append(" • ${"%.1f".format(Locale.US, batteryPower.temperatureCelsius)}°C")
                    append(" • ${batteryPower.voltageMv}mV")
                    if (batteryPower.hardwareCurrentMa > 0f) {
                        append(" • ${"%.0f".format(Locale.US, batteryPower.hardwareCurrentMa)}mA hw")
                    }
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Primary 3 power metrics row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PowerMetricTile(
                    label = "Engine Draw",
                    value = "${"%.1f".format(Locale.US, batteryPower.estimatedNeuralPowerMw)} mW",
                    subValue = "Peak ${"%.0f".format(Locale.US, batteryPower.peakNeuralPowerMw)} mW",
                    accentColor = CoralPrimary,
                    modifier = Modifier.weight(1f)
                )
                PowerMetricTile(
                    label = "Session Energy",
                    value = BatteryUsageService.formatEnergy(batteryPower.sessionEnergyMwh),
                    subValue = BatteryUsageService.formatCharge(batteryPower.sessionConsumedMah),
                    accentColor = AmberSecondary,
                    modifier = Modifier.weight(1f)
                )
                PowerMetricTile(
                    label = "Neural Compute",
                    value = "${batteryPower.totalNeuralOps} ops",
                    subValue = "${batteryPower.totalActiveComputeMs} ms active",
                    accentColor = CyanTertiary,
                    modifier = Modifier.weight(1f)
                )
            }

            // Warm neural power curve sparkline
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                val pointsRaw = if (batteryPower.powerHistoryMw.size >= 2) {
                    batteryPower.powerHistoryMw
                } else {
                    listOf(0f, batteryPower.estimatedNeuralPowerMw)
                }
                val maxMw = (pointsRaw.maxOrNull() ?: 1f).coerceAtLeast(80f)
                val stepX = size.width / (pointsRaw.size - 1).coerceAtLeast(1)
                val pts = pointsRaw.mapIndexed { idx, v ->
                    val x = idx * stepX
                    val y = size.height - ((v / maxMw).coerceIn(0f, 1f) * (size.height - 10f)) - 5f
                    Offset(x, y)
                }
                val line = Path()
                val fill = Path()
                pts.forEachIndexed { idx, pt ->
                    if (idx == 0) {
                        line.moveTo(pt.x, pt.y)
                        fill.moveTo(pt.x, size.height)
                        fill.lineTo(pt.x, pt.y)
                    } else {
                        val prev = pts[idx - 1]
                        val midX = (prev.x + pt.x) / 2f
                        line.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                        fill.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                    }
                    if (idx == pts.lastIndex) {
                        fill.lineTo(pt.x, size.height)
                        fill.close()
                    }
                }
                drawPath(
                    path = fill,
                    brush = Brush.verticalGradient(
                        listOf(CoralPrimary.copy(alpha = 0.25f), Color.Transparent)
                    )
                )
                drawPath(
                    path = line,
                    brush = Brush.horizontalGradient(listOf(AmberSecondary, CoralPrimary)),
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                )
            }

            // Per-subsystem breakdown bars
            val activeBreakdown = batteryPower.breakdown.filter { it.invocations > 0L }
            if (activeBreakdown.isEmpty()) {
                Text(
                    text = "Run an inference, training epoch, or camera frame to view subsystem mWh breakdown.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    activeBreakdown.forEach { item ->
                        val barColor = when (item.category) {
                            NeuralWorkloadCategory.VISION -> CyanTertiary
                            NeuralWorkloadCategory.TRAINING -> CoralPrimary
                            NeuralWorkloadCategory.HEBBIAN -> EmeraldHealthy
                            NeuralWorkloadCategory.VOICE -> AmberSecondary
                            NeuralWorkloadCategory.INFERENCE -> CoralPrimary
                            NeuralWorkloadCategory.BACKGROUND -> CyanTertiary
                        }
                        val animatedFraction by animateFloatAsState(
                            targetValue = (item.sharePercent / 100f).coerceIn(0.04f, 1f),
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "power_bar_${item.category.name}"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${item.category.label} (x${item.invocations})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${BatteryUsageService.formatEnergy(item.energyMwh)} • ${item.sharePercent.toInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = barColor
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(SlateSurface)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(animatedFraction)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(barColor)
                                )
                            }
                        }
                    }
                }
            }

            // Interactive power actions
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WarmActionChip(
                    label = stringResource(R.string.battery_sample_cta),
                    accentColor = CyanTertiary,
                    onClick = onRefresh,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = CyanTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("battery_refresh_button")
                )
                WarmActionChip(
                    label = stringResource(R.string.battery_eco_cta),
                    selected = batteryPower.ecoModeForced,
                    accentColor = EmeraldHealthy,
                    onClick = onToggleEcoMode,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.BatterySaver,
                            contentDescription = null,
                            tint = EmeraldHealthy,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("battery_eco_toggle")
                )
                WarmActionChip(
                    label = stringResource(R.string.battery_reset_cta),
                    accentColor = AmberSecondary,
                    onClick = onReset,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            tint = AmberSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("battery_reset_button")
                )
            }
        }
    }
}

@Composable
private fun PowerMetricTile(
    label: String,
    value: String,
    subValue: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, GraphiteBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = JetBrainsMonoFontFamily
                ),
                color = accentColor
            )
            Text(
                text = subValue,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun NeuralNodeEfficiencyCard(
    hebbianNodes: List<HebbianMemoryNodeEntity>,
    settings: SarahSettingsState,
    pruningStatus: WeightPruningService.PruningStatus,
    onPruneNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeCount = if (hebbianNodes.isNotEmpty()) {
        hebbianNodes.size
    } else {
        pruningStatus.nodesRemaining
    }
    val nearZeroCandidateCount = hebbianNodes.count { WeightPruningService.isNearZeroCandidate(it) }
    val healthyActiveCount = (activeCount - nearZeroCandidateCount).coerceAtLeast(0)
    val prunedCount = maxOf(
        settings.cumulativePrunedNodes,
        pruningStatus.cumulativeNodesPruned,
        pruningStatus.nodesPruned
    )
    val totalTracked = activeCount + prunedCount
    val activeShareFraction = if (totalTracked > 0) {
        (activeCount.toFloat() / totalTracked.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }
    val activePercent = (activeShareFraction * 100f).toInt()
    val prunedPercent = if (totalTracked > 0) (100 - activePercent).coerceAtLeast(0) else 0
    val reclaimedBytes = maxOf(settings.lastPruningReclaimedBytes, pruningStatus.reclaimedBytes)
    val isPruning = pruningStatus.phase == WeightPruningService.PruningPhase.PRUNING

    val animatedActiveFraction by animateFloatAsState(
        targetValue = if (totalTracked > 0) activeShareFraction else 0.5f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "active_pruned_ratio"
    )

    val statusBadgeColor = when {
        isPruning -> AmberSecondary
        nearZeroCandidateCount > 0 -> AmberSecondary
        else -> EmeraldHealthy
    }
    val statusBadgeLabel = when {
        isPruning -> "PRUNING..."
        nearZeroCandidateCount > 0 -> "$nearZeroCandidateCount NEAR-ZERO QUEUED"
        totalTracked > 0 -> "$activePercent% ACTIVE"
        else -> "STANDBY"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, EmeraldHealthy.copy(alpha = 0.42f)),
        tonalElevation = 2.dp,
        modifier = modifier.testTag("neural_node_efficiency_card")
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = stringResource(R.string.admin_node_efficiency_title),
                        tint = EmeraldHealthy
                    )
                    Text(
                        text = stringResource(R.string.admin_node_efficiency_title),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                StatusPill(
                    label = statusBadgeLabel,
                    color = statusBadgeColor
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PowerMetricTile(
                    label = stringResource(R.string.admin_nodes_active_label),
                    value = "$activeCount active",
                    subValue = if (nearZeroCandidateCount > 0) {
                        "$healthyActiveCount healthy • $nearZeroCandidateCount near-zero"
                    } else {
                        "$healthyActiveCount high-signal in Room"
                    },
                    accentColor = EmeraldHealthy,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("active_nodes_metric")
                )
                PowerMetricTile(
                    label = stringResource(R.string.admin_nodes_pruned_label),
                    value = "$prunedCount pruned",
                    subValue = if (reclaimedBytes > 0L || pruningStatus.weightsZeroed > 0) {
                        "-${reclaimedBytes} B • ${(pruningStatus.sparsityRatio * 100f).toInt()}% sparse"
                    } else {
                        "Awaiting first prune sweep"
                    },
                    accentColor = CoralPrimary,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pruned_nodes_metric")
                )
            }

            // Active vs Pruned proportion bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(CoralPrimary.copy(alpha = if (totalTracked > 0 && prunedCount > 0) 0.85f else 0.18f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedActiveFraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(EmeraldHealthy)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Active ${activePercent}% • Pruned ${prunedPercent}% • Tracked $totalTracked",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (pruningStatus.weightsZeroed > 0) {
                        Text(
                            text = "${pruningStatus.weightsZeroed} w=0",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = AmberSecondary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (nearZeroCandidateCount > 0) {
                        "$nearZeroCandidateCount near-zero node(s) eligible for compaction."
                    } else {
                        "Graph sparsity and Room storage are optimized."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                WarmActionChip(
                    label = if (isPruning) "Pruning..." else stringResource(R.string.admin_prune_now_cta),
                    accentColor = CoralPrimary,
                    onClick = { if (!isPruning) onPruneNow() },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = null,
                            tint = CoralPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("efficiency_prune_now_button")
                )
            }
        }
    }
}
