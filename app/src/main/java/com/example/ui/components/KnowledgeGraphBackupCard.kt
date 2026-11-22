package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Sync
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.ai.KnowledgeGraphBackupState
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.ObsidianBg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Material 3 control card for Sarah's Automatic Synchronized KnowledgeGraph JSON Backup.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KnowledgeGraphBackupCard(
    backupState: KnowledgeGraphBackupState,
    autoSyncEnabled: Boolean,
    onToggleAutoSync: (Boolean) -> Unit,
    onExportNow: () -> Unit,
    onExportToSafUri: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onExportToSafUri(uri)
        }
    }

    val statusColor = when {
        backupState.lastError != null -> CoralPrimary
        backupState.isExporting -> CyanTertiary
        autoSyncEnabled -> EmeraldHealthy
        else -> AmberSecondary
    }
    val statusLabel = when {
        backupState.lastError != null -> "EXPORT ERR"
        backupState.isExporting -> "SYNCING..."
        autoSyncEnabled -> "AUTO-SYNC ON"
        else -> "MANUAL ONLY"
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("kg_auto_backup_card")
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
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = "Automatic JSON backup sync",
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "KnowledgeGraph JSON Backup",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Auto-syncs graph state to local JSON storage",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = autoSyncEnabled,
                    onCheckedChange = onToggleAutoSync,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBg,
                        checkedTrackColor = EmeraldHealthy
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("kg_auto_backup_switch")
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(label = statusLabel, color = statusColor)
                StatusPill(label = "${backupState.nodeCount} nodes • ${backupState.edgeCount} edges", color = CyanTertiary)
                StatusPill(label = "${backupState.tripleCount} triples", color = AmberSecondary)
                if (backupState.lastExportBytes > 0L) {
                    val kb = "%.1f KB".format(Locale.US, backupState.lastExportBytes / 1024f)
                    StatusPill(label = kb, color = EmeraldHealthy)
                }
            }

            if (backupState.lastExportedAtMs > 0L) {
                val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(backupState.lastExportedAtMs))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianBg,
                    border = BorderStroke(1.dp, GraphiteBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "File: ${backupState.lastExportPath}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = CyanTertiary
                        )
                        Text(
                            text = "Synced #$timeStr (x${backupState.syncedExportCount}) • SHA-256 ${backupState.lastChecksumSha256.take(12)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            backupState.lastError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = CoralPrimary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onExportNow,
                    enabled = !backupState.isExporting,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldHealthy),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("kg_sync_now_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = ObsidianBg,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = " Sync JSON",
                        color = ObsidianBg,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                OutlinedButton(
                    onClick = {
                        createDocumentLauncher.launch("sarah_knowledge_graph_backup.json")
                    },
                    enabled = !backupState.isExporting,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("kg_save_saf_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SaveAlt,
                        contentDescription = null,
                        tint = CyanTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = " Save Copy",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
