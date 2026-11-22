package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.integrations.SarahFileArtifact
import com.example.integrations.SarahFileStudio
import com.example.ui.theme.SarahAtmosphere

/**
 * Clean, minimal interactive file card rendered directly inside Sarah's conversation
 * whenever Sarah reads, generates, modifies, or copies any file.
 */
@Composable
fun SarahFileArtifactCard(
    artifact: SarahFileArtifact,
    atmosphere: SarahAtmosphere,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onExport: () -> Unit,
    onQuickEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(atmosphere.cardCornerDp.dp),
        color = atmosphere.surfaceElevated.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.34f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("file_artifact_card_${artifact.fileName}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = atmosphere.accentPrimary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.35f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = atmosphere.accentPrimary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artifact.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${artifact.formatBadge} • ${SarahFileStudio.formatBytes(artifact.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = atmosphere.accentSecondary
                    )
                }
            }

            if (artifact.previewText.isNotBlank()) {
                Text(
                    text = artifact.previewText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onQuickEdit,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("file_edit_${artifact.fileName}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Modify file",
                        tint = atmosphere.accentSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("file_copy_${artifact.fileName}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy file content",
                        tint = atmosphere.accentTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onExport,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("file_export_${artifact.fileName}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Save file to device",
                        tint = atmosphere.accentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("file_share_${artifact.fileName}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share file",
                        tint = atmosphere.accentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
