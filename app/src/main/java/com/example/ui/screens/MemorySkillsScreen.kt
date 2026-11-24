package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import android.net.Uri
import com.example.ai.KnowledgeGraphBackupState
import com.example.ai.KnowledgeTriple
import com.example.ai.LexiconLearningSnapshot
import com.example.ai.MLPTrainingLoop
import com.example.ai.NeuralArchitectureSnapshot
import com.example.ai.WeightPruningService
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.LearningNoticeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralWeightMatrixEntity
import com.example.data.local.SkillEvolutionEntity
import com.example.data.local.SkillNodeEntity
import com.example.ui.components.KnowledgeGraph
import com.example.ui.components.KnowledgeGraphBackupCard
import com.example.ui.components.NeuralMemoryD3Dashboard
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetrySparklineCard
import com.example.ui.components.WarmActionChip
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.worker.SarahEvolutionWorker
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemorySkillsScreen(
    memories: List<MemoryChunkEntity>,
    skills: List<SkillNodeEntity>,
    evolutions: List<SkillEvolutionEntity>,
    triples: List<KnowledgeTriple>,
    notices: List<LearningNoticeEntity>,
    weightMatrices: List<NeuralWeightMatrixEntity> = emptyList(),
    activationState: NeuralActivationStateEntity? = null,
    hebbianNodes: List<HebbianMemoryNodeEntity> = emptyList(),
    architectureSnapshot: NeuralArchitectureSnapshot? = null,
    mlpServiceStatus: MLPTrainingLoop.LoopStatus = MLPTrainingLoop.LoopStatus(),
    pruningServiceStatus: WeightPruningService.PruningStatus = WeightPruningService.PruningStatus(),
    ngramTransitions: Map<String, Map<String, Int>> = emptyMap(),
    initialTab: Int = 0,
    onDeleteMemory: (String) -> Unit,
    onUpdateEvolutionStatus: (String, String) -> Unit,
    onMarkNoticesRead: () -> Unit,
    onRunSelfImprovement: () -> Unit = {},
    onStartMlpBackgroundService: () -> Unit = {},
    onRunWeightPruning: () -> Unit = {},
    kgBackupState: KnowledgeGraphBackupState = KnowledgeGraphBackupState(),
    autoExportKnowledgeGraph: Boolean = true,
    onToggleAutoExportKg: (Boolean) -> Unit = {},
    onExportKnowledgeGraphNow: () -> Unit = {},
    onExportKnowledgeGraphToSaf: (Uri) -> Unit = {},
    lexiconSnapshot: LexiconLearningSnapshot = LexiconLearningSnapshot(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var searchQuery by remember { mutableStateOf("") }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        SarahEvolutionWorker.runImmediate(context)
    }

    val filteredMemories = remember(memories, searchQuery) {
        if (searchQuery.isBlank()) memories
        else memories.filter {
            it.content.contains(searchQuery, ignoreCase = true) ||
                it.source.contains(searchQuery, ignoreCase = true) ||
                it.tagsCsv.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
    ) {
        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = CarbonSurface.copy(alpha = 0.92f),
            contentColor = CoralPrimary,
            edgePadding = 12.dp
        ) {
            listOf(
                "Memories (${memories.size})",
                "Knowledge Graph (${triples.size})",
                "Skills & Evolution (${skills.size})",
                "Learning Notices (${notices.count { !it.isRead }})",
                "Neural State (${hebbianNodes.size})",
                "D3 Map (${triples.size + hebbianNodes.size + memories.size})"
            ).forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = {
                        selectedTab = idx
                        if (idx == 3) onMarkNoticesRead()
                    },
                    text = { Text(title, style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.testTag("memory_tab_$idx")
                )
            }
        }

        AnimatedContent(
            targetState = selectedTab,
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
            label = "memory_subtab_transition",
            modifier = Modifier.weight(1f)
        ) { tabIdx ->
            when (tabIdx) {
                0 -> Column(modifier = Modifier.fillMaxSize()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text("Search online & offline memories...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CoralPrimary,
                        unfocusedBorderColor = GraphiteBorder,
                        focusedContainerColor = CarbonSurface,
                        unfocusedContainerColor = CarbonSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                        .testTag("memory_search_input")
                )
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (filteredMemories.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No matching memories yet",
                                subtitle = "Chat with Sarah, fetch a web article, or index a file in Workspace to populate her 384-d semantic store."
                            )
                        }
                    } else {
                        items(filteredMemories, key = { it.id }) { mem ->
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
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            StatusPill(mem.source.uppercase(Locale.US), CyanTertiary)
                                            StatusPill(
                                                label = if (mem.syncedToCloud) "CLOUD SYNCED" else "LOCAL QUEUED",
                                                color = if (mem.syncedToCloud) EmeraldHealthy else AmberSecondary
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteMemory(mem.id) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete memory",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        text = mem.content,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("knowledge_graph_tab_list")
                ) {
                    item {
                        KnowledgeGraph(
                            memories = memories,
                            hebbianNodes = hebbianNodes,
                            triples = triples,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        WarmActionChip(
                            label = "Visualize Associations in D3 Map",
                            onClick = { selectedTab = 5 },
                            accentColor = CyanTertiary,
                            modifier = Modifier.testTag("open_d3_from_kg_chip")
                        )
                    }
                    item {
                        KnowledgeGraphBackupCard(
                            backupState = kgBackupState,
                            autoSyncEnabled = autoExportKnowledgeGraph,
                            onToggleAutoSync = onToggleAutoExportKg,
                            onExportNow = onExportKnowledgeGraphNow,
                            onExportToSafUri = onExportKnowledgeGraphToSaf
                        )
                    }
                    items(triples) { triple ->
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${triple.subject}  →  ${triple.predicate.replace('_', ' ')}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = CoralPrimary
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = triple.obj,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    StatusPill(triple.source.uppercase(Locale.US), CyanTertiary)
                                }
                                if (triple.metadata.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        triple.metadata.entries
                                            .filter { (k, v) -> v.isNotBlank() && k != "object" }
                                            .take(6)
                                            .forEach { (k, v) ->
                                                StatusPill("$k: $v", AmberSecondary)
                                            }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Button(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    SarahEvolutionWorker.runImmediate(context)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("run_background_evolution_button")
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Trigger Background Self-Development Now")
                        }
                    }

                    items(skills, key = { it.id }) { skill ->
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
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(skill.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${(skill.proficiency * 100).toInt()}% • v${skill.version}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EmeraldHealthy
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { skill.proficiency.toFloat().coerceIn(0f, 1f) },
                                    color = CoralPrimary,
                                    trackColor = SlateSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                )
                                Text(
                                    text = "${skill.domain} • ${skill.usageCount} runs • ${skill.promptTemplate}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (evolutions.isNotEmpty()) {
                        item {
                            Text(
                                text = "Self-Proposed Skill & Prompt Evolutions",
                                style = MaterialTheme.typography.titleMedium,
                                color = AmberSecondary,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                        items(evolutions, key = { it.id }) { evo ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = CarbonSurface,
                                border = BorderStroke(1.dp, AmberSecondary.copy(alpha = 0.4f)),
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
                                        Text(evo.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                        StatusPill(
                                            label = evo.status.uppercase(Locale.US),
                                            color = when (evo.status) {
                                                "applied" -> EmeraldHealthy
                                                "rolled_back" -> CoralPrimary
                                                else -> AmberSecondary
                                            }
                                        )
                                    }
                                    Text(evo.rationale, style = MaterialTheme.typography.bodySmall)
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = ObsidianBg,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = evo.proposedDiff,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CyanTertiary,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = { onUpdateEvolutionStatus(evo.id, "applied") },
                                            enabled = evo.status != "applied",
                                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldHealthy)
                                        ) {
                                            Text("Approve & Apply")
                                        }
                                        OutlinedButton(
                                            onClick = { onUpdateEvolutionStatus(evo.id, "rolled_back") },
                                            enabled = evo.status != "rolled_back"
                                        ) {
                                            Text("Rollback")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (notices.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No learning notices yet",
                                subtitle = "Trigger Background Self-Development or give Sarah feedback to watch her report what she learned."
                            )
                        }
                    } else {
                        items(notices, key = { it.id }) { notice ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = CarbonSurface,
                                border = BorderStroke(1.dp, AmberSecondary.copy(alpha = 0.45f)),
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
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = AmberSecondary)
                                            Text(notice.title, style = MaterialTheme.typography.titleSmall)
                                        }
                                        StatusPill(notice.metricDelta, EmeraldHealthy)
                                    }
                                    Text(notice.summary, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("neural_state_list")
                ) {
                    architectureSnapshot?.let { arch ->
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = CarbonSurface,
                                border = BorderStroke(1.dp, CoralPrimary.copy(alpha = 0.5f)),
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
                                        Text(
                                            text = "${arch.modelName} Architecture",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = CoralPrimary
                                        )
                                        StatusPill(
                                            label = if (arch.storageCrcVerified) "CRC-32 VERIFIED" else "RECOVERING",
                                            color = if (arch.storageCrcVerified) EmeraldHealthy else AmberSecondary
                                        )
                                    }
                                    Text(
                                        text = arch.architecturePipeline,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Params: Embed=${arch.embeddingParams} • MLP=${arch.mlpParams} • Hebbian=${arch.hebbianParams} (Total=${arch.totalParams})",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = CyanTertiary
                                    )
                                    Text(
                                        text = "MLP Acc=${(arch.mlpAccuracy * 100).toInt()}% • Loss=${"%.4f".format(Locale.US, arch.lastLoss)} • BCM θ_mean=${"%.3f".format(Locale.US, arch.hebbianTelemetry.meanBcmThreshold)} • ||W_lat||F=${"%.3f".format(Locale.US, arch.hebbianTelemetry.latentFrobeniusNorm)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = EmeraldHealthy
                                    )
                                    Button(
                                        onClick = onRunSelfImprovement,
                                        colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("run_neural_cycle_button")
                                    ) {
                                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Run MLP + Hebbian Self-Improvement")
                                    }
                                }
                            }
                        }
                        if (arch.recentLossCurve.size >= 2) {
                            item {
                                TelemetrySparklineCard(
                                    title = "MLP Training Cross-Entropy Loss Curve",
                                    valueLabel = "${"%.4f".format(Locale.US, arch.lastLoss)} latest",
                                    samples = arch.recentLossCurve,
                                    accentColor = CoralPrimary,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    item {
                        val phaseColor = when (mlpServiceStatus.phase) {
                            MLPTrainingLoop.LoopPhase.RUNNING -> AmberSecondary
                            MLPTrainingLoop.LoopPhase.COMPLETED -> EmeraldHealthy
                            MLPTrainingLoop.LoopPhase.FAILED -> CoralPrimary
                            MLPTrainingLoop.LoopPhase.IDLE -> CyanTertiary
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = CarbonSurface,
                            border = BorderStroke(1.dp, phaseColor.copy(alpha = 0.45f)),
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
                                    Text(
                                        text = "MLPTrainingLoop Background Service",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = phaseColor
                                    )
                                    StatusPill(
                                        label = mlpServiceStatus.phase.name,
                                        color = phaseColor
                                    )
                                }
                                Text(
                                    text = mlpServiceStatus.statusMessage,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedButton(
                                    onClick = onStartMlpBackgroundService,
                                    enabled = mlpServiceStatus.phase != MLPTrainingLoop.LoopPhase.RUNNING,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("start_mlp_service_button")
                                ) {
                                    Text("Launch MLPTrainingLoop Background Service")
                                }
                            }
                        }
                    }

                    item {
                        val pruneColor = when (pruningServiceStatus.phase) {
                            WeightPruningService.PruningPhase.PRUNING -> AmberSecondary
                            WeightPruningService.PruningPhase.COMPLETED -> EmeraldHealthy
                            WeightPruningService.PruningPhase.FAILED -> CoralPrimary
                            WeightPruningService.PruningPhase.IDLE -> CyanTertiary
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = CarbonSurface,
                            border = BorderStroke(1.dp, pruneColor.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("weight_pruning_card")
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
                                    Text(
                                        text = "WeightPruningService (Periodic)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = pruneColor
                                    )
                                    StatusPill(
                                        label = pruningServiceStatus.phase.name,
                                        color = pruneColor
                                    )
                                }
                                Text(
                                    text = pruningServiceStatus.statusMessage,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (pruningServiceStatus.lastRunAtMs > 0L) {
                                    Text(
                                        text = "Pruned ${pruningServiceStatus.nodesPruned}/${pruningServiceStatus.nodesInspected} nodes • Reclaimed ${pruningServiceStatus.reclaimedBytes} B • Zeroed ${pruningServiceStatus.weightsZeroed} weights",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = AmberSecondary
                                    )
                                }
                                OutlinedButton(
                                    onClick = onRunWeightPruning,
                                    enabled = pruningServiceStatus.phase != WeightPruningService.PruningPhase.PRUNING,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("run_weight_pruning_button")
                                ) {
                                    Text("Prune Near-Zero Activation Nodes")
                                }
                            }
                        }
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = CarbonSurface,
                            border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.45f)),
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
                                    Text(
                                        text = "Persistent Activation State (Room)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = CyanTertiary
                                    )
                                    StatusPill(
                                        label = activationState?.activeExpertLabel ?: "INITIALIZING",
                                        color = CoralPrimary
                                    )
                                }
                                if (activationState == null) {
                                    Text(
                                        text = "Send a message or run a training cycle to persist Sarah's live 64-d ReLU and Hebbian eligibility states.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = "Last Context: ${activationState.lastQuery.ifBlank { "Calibrated baseline" }}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        text = "Confidence: ${(activationState.confidence * 100).toInt()}% • Synaptic Energy: ${"%.3f".format(Locale.US, activationState.synapticEnergy)} • Epochs: ${activationState.epochsTrained} • Hebbian Steps: ${activationState.hebbianSteps}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = EmeraldHealthy
                                    )
                                    val tracePreview = activationState.eligibilityTraceCsv
                                        .split(",")
                                        .take(6)
                                        .joinToString(", ")
                                    if (tracePreview.isNotBlank()) {
                                        Text(
                                            text = "Eligibility Trace[0..5]: [$tracePreview, ...]",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Room Weight Matrices (${weightMatrices.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = CoralPrimary
                        )
                    }

                    if (weightMatrices.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No matrices persisted in Room yet",
                                subtitle = "Sarah automatically checkpoints her 384-d embeddings, MLP weights, and Hebbian plasticity matrices to SQLite."
                            )
                        }
                    } else {
                        items(weightMatrices, key = { it.matrixId }) { matrix ->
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
                                        Text(
                                            text = matrix.matrixId,
                                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = CyanTertiary
                                        )
                                        StatusPill(
                                            label = "${(matrix.weightBlob.size + matrix.biasOrTraceBlob.size) / 1024} KB BLOB",
                                            color = EmeraldHealthy
                                        )
                                    }
                                    Text(
                                        text = "||W||F=${"%.3f".format(Locale.US, matrix.frobeniusNorm)} • Epochs=${matrix.epochsTrained} • Updates=${matrix.totalUpdates} • Loss=${"%.4f".format(Locale.US, matrix.lastLoss)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Hebbian Memory Nodes (${hebbianNodes.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = AmberSecondary
                        )
                    }

                    items(hebbianNodes, key = { it.nodeId }) { node ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CarbonSurface,
                            border = BorderStroke(1.dp, AmberSecondary.copy(alpha = 0.35f)),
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
                                    Text(
                                        text = node.conceptLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusPill(node.domain.uppercase(Locale.US), CyanTertiary)
                                }
                                Text(
                                    text = "Synapse=${"%.3f".format(Locale.US, node.synapticWeight)} • Firings=${node.firingCount} • Energy=${"%.3f".format(Locale.US, node.activationEnergy)} • Reward=${"%.2f".format(Locale.US, node.cumulativeReward)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = EmeraldHealthy
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                NeuralMemoryD3Dashboard(
                    memories = memories,
                    triples = triples,
                    hebbianNodes = hebbianNodes,
                    weightMatrices = weightMatrices,
                    activationState = activationState,
                    ngramTransitions = ngramTransitions,
                    lexiconSnapshot = lexiconSnapshot
                )
            }
        }
        }
    }
}

@Composable
private fun EmptyStateCard(title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, GraphiteBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.Psychology, contentDescription = null, tint = CoralPrimary)
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
