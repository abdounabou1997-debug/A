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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.NeuralSnapshotManager
import com.example.ai.NeuralSnapshotSummary
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NeuralSnapshotCard(
    snapshots: List<NeuralSnapshotSummary>,
    isCreatingSnapshot: Boolean,
    onSaveLocalSnapshot: (label: String) -> Unit,
    onExportSnapshotToUri: (uri: Uri, label: String) -> Unit,
    onDeleteSnapshot: (fileName: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var snapshotLabel by remember { mutableStateOf("") }

    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            onExportSnapshotToUri(uri, snapshotLabel)
            snapshotLabel = ""
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, CoralPrimary.copy(alpha = 0.45f)),
        tonalElevation = 2.dp,
        modifier = modifier.testTag("neural_snapshot_card")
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
                        imageVector = Icons.Rounded.Backup,
                        contentDescription = stringResource(R.string.admin_snapshot_title),
                        tint = CoralPrimary
                    )
                    Text(
                        text = stringResource(R.string.admin_snapshot_title),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                StatusPill(
                    label = if (isCreatingSnapshot) "SAVING..." else "${snapshots.size} SAVED",
                    color = if (isCreatingSnapshot) AmberSecondary else EmeraldHealthy
                )
            }

            Text(
                text = "Save a SHA-256 verified JSON snapshot of Sarah-Neural v1 weights, Hebbian nodes, Knowledge Graph, N-grams, and memories for local backup or Git version control.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = snapshotLabel,
                onValueChange = { snapshotLabel = it.take(48) },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.admin_snapshot_label_hint)) },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CoralPrimary,
                    unfocusedBorderColor = GraphiteBorder,
                    focusedContainerColor = ObsidianBg,
                    unfocusedContainerColor = ObsidianBg
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("snapshot_label_input")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onSaveLocalSnapshot(snapshotLabel)
                        snapshotLabel = ""
                    },
                    enabled = !isCreatingSnapshot,
                    colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("snapshot_save_local_button")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.admin_snapshot_save_local))
                }

                WarmActionChip(
                    label = stringResource(R.string.admin_snapshot_export_file),
                    accentColor = CyanTertiary,
                    onClick = {
                        if (!isCreatingSnapshot) {
                            val suggested = NeuralSnapshotManager.suggestedFileName(snapshotLabel)
                            exportDocumentLauncher.launch(suggested)
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.FileDownload,
                            contentDescription = null,
                            tint = CyanTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("snapshot_export_saf_button")
                )
            }

            if (snapshots.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SlateSurface.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, GraphiteBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No local snapshots saved yet. Create a checkpoint above or export directly to your device storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    snapshots.take(5).forEach { snap ->
                        SnapshotHistoryRow(
                            snapshot = snap,
                            onDelete = { onDeleteSnapshot(snap.fileName) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SnapshotHistoryRow(
    snapshot: NeuralSnapshotSummary,
    onDelete: () -> Unit
) {
    val dateLabel = remember(snapshot.createdAtMs) {
        SimpleDateFormat("MMM dd • HH:mm", Locale.US).format(Date(snapshot.createdAtMs))
    }
    val sizeLabel = remember(snapshot.sizeBytes) {
        if (snapshot.sizeBytes >= 1024L) {
            "${"%.1f".format(Locale.US, snapshot.sizeBytes / 1024.0)} KB"
        } else {
            "${snapshot.sizeBytes} B"
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateSurface.copy(alpha = 0.8f),
        border = BorderStroke(1.dp, GraphiteBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("snapshot_item_${snapshot.fileName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = snapshot.label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "• $sizeLabel",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = AmberSecondary
                    )
                }
                Text(
                    text = "${snapshot.fileName} ($dateLabel)",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${snapshot.matrixCount}M • ${snapshot.hebbianNodeCount}H • ${snapshot.kgTripleCount}KG • ${snapshot.memoryCount}Mem • sha256:${snapshot.sha256Short}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = CyanTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("snapshot_delete_${snapshot.fileName}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete snapshot ${snapshot.label}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
