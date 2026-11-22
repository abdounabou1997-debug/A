package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.integrations.SarahFileArtifact
import com.example.integrations.SarahFileStudio
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalMoodTransitionState
import com.example.ui.theme.SarahAtmosphere
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SandboxFileFilter(val label: String) {
    ALL("All"),
    TEXT("Text & Code"),
    DOCS("PDF"),
    MEDIA("Images"),
    ARCHIVES("ZIP")
}

/**
 * Interactive Sandbox File Manager UI enabling Sarah to list, search, preview (text, code,
 * images, PDF first-page render, ZIP contents), create, edit, duplicate, rename, copy,
 * export via SAF, share via FileProvider, and delete local sandboxed documents.
 */
@Composable
fun SandboxFileManagerDialog(
    files: List<SarahFileArtifact>,
    atmosphere: SarahAtmosphere,
    onReadPreviewContent: (SarahFileArtifact) -> String,
    onImportDeviceFile: () -> Unit,
    onCreateDocument: (fileName: String, content: String, formatExt: String) -> Unit,
    onSaveEditedDocument: (SarahFileArtifact, String) -> Unit,
    onDuplicateFile: (SarahFileArtifact) -> Unit,
    onRenameFile: (SarahFileArtifact, String) -> Unit,
    onCopyFileContent: (SarahFileArtifact) -> Unit,
    onExportFile: (SarahFileArtifact) -> Unit,
    onShareFile: (SarahFileArtifact) -> Unit,
    onDeleteFile: (SarahFileArtifact) -> Unit,
    onDismiss: () -> Unit
) {
    val moodTransition = LocalMoodTransitionState.current
    val containerShape = moodTransition?.containerShape ?: RoundedCornerShape(atmosphere.cardCornerDp.dp)
    val cardShape = moodTransition?.containerShape ?: RoundedCornerShape(16.dp)

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(SandboxFileFilter.ALL) }
    var selectedFile by remember { mutableStateOf<SarahFileArtifact?>(null) }
    var showCreateComposer by remember { mutableStateOf(false) }

    val filesSnapshot = files.toList()
    var pendingRenameNewName by remember { mutableStateOf<String?>(null) }

    // Keep selectedFile synchronized after edits/renames/deletes
    LaunchedEffect(filesSnapshot) {
        val current = selectedFile
        if (current != null) {
            val targetName = pendingRenameNewName
            val matched = filesSnapshot.firstOrNull {
                it.id == current.id ||
                    it.localPath == current.localPath ||
                    it.fileName == current.fileName ||
                    (targetName != null && (it.fileName.equals(targetName, ignoreCase = true) ||
                        it.fileName.substringBeforeLast('.').equals(targetName.substringBeforeLast('.'), ignoreCase = true)))
            }
            selectedFile = matched
            if (matched != null) pendingRenameNewName = null
        }
    }

    val filteredFiles = remember(filesSnapshot, searchQuery, activeFilter) {
        filesSnapshot.filter { file ->
            val matchesQuery = searchQuery.isBlank() ||
                file.fileName.contains(searchQuery, ignoreCase = true) ||
                file.previewText.contains(searchQuery, ignoreCase = true)
            val ext = file.fileName.substringAfterLast('.', "").lowercase(Locale.US)
            val matchesFilter = when (activeFilter) {
                SandboxFileFilter.ALL -> true
                SandboxFileFilter.TEXT -> SarahFileStudio.isTextLike(file.mimeType, file.fileName)
                SandboxFileFilter.DOCS -> ext == "pdf" || file.mimeType == "application/pdf"
                SandboxFileFilter.MEDIA -> file.mimeType.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp")
                SandboxFileFilter.ARCHIVES -> ext == "zip" || file.mimeType.contains("zip")
            }
            matchesQuery && matchesFilter
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = containerShape,
            color = atmosphere.bgBase.copy(alpha = 0.97f),
            border = if (moodTransition != null) {
                BorderStroke(1.dp, moodTransition.borderGradientBrush(0.65f))
            } else {
                BorderStroke(1.dp, atmosphere.border)
            },
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f)
                .testTag("sandbox_file_manager_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (moodTransition != null) {
                            Modifier.background(moodTransition.surfaceGradientBrush(0.10f))
                        } else Modifier
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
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
                        if (selectedFile != null) {
                            IconButton(
                                onClick = { selectedFile = null },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("sandbox_preview_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back to file list",
                                    tint = atmosphere.accentPrimary
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = atmosphere.accentPrimary
                            )
                        }
                        Column {
                            Text(
                                text = selectedFile?.fileName ?: "Sandbox File Manager",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (selectedFile != null) {
                                    "${selectedFile!!.formatBadge} • ${SarahFileStudio.formatBytes(selectedFile!!.sizeBytes)}"
                                } else {
                                    "/sarah_files • ${files.size} local document(s)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = atmosphere.accentSecondary
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectedFile == null) {
                            IconButton(
                                onClick = { showCreateComposer = !showCreateComposer },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("sandbox_new_file_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.NoteAdd,
                                    contentDescription = "New local document",
                                    tint = atmosphere.accentPrimary
                                )
                            }
                            IconButton(
                                onClick = onImportDeviceFile,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("sandbox_import_file_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileOpen,
                                    contentDescription = "Import file into sandbox",
                                    tint = atmosphere.accentSecondary
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sandbox_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close file manager",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = selectedFile,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "sandbox_manager_content",
                    modifier = Modifier.weight(1f)
                ) { activeDoc ->
                    if (activeDoc == null) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AnimatedVisibility(visible = showCreateComposer) {
                                QuickCreateDocumentCard(
                                    atmosphere = atmosphere,
                                    onCreate = { name, ext, body ->
                                        onCreateDocument(name, body, ext)
                                        showCreateComposer = false
                                    },
                                    onCancel = { showCreateComposer = false }
                                )
                            }

                            AnimatedVisibility(visible = !showCreateComposer) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        placeholder = { Text("Search local documents…") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Search, contentDescription = null)
                                        },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.large,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("sandbox_file_search_input")
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        SandboxFileFilter.entries.forEach { filter ->
                                            FilterChip(
                                                selected = activeFilter == filter,
                                                onClick = { activeFilter = filter },
                                                label = { Text(filter.label) },
                                                modifier = Modifier.testTag("sandbox_filter_${filter.name}")
                                            )
                                        }
                                    }
                                }
                            }

                            if (filteredFiles.isEmpty()) {
                                Surface(
                                    shape = cardShape,
                                    color = atmosphere.surface.copy(alpha = 0.72f),
                                    border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FolderOpen,
                                            contentDescription = null,
                                            tint = atmosphere.accentPrimary,
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            text = if (files.isEmpty()) {
                                                "Your sandbox is empty"
                                            } else {
                                                "No documents match \"$searchQuery\""
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Create a local document or import any file from your device.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(14.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Button(
                                                onClick = { showCreateComposer = true },
                                                colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("New Doc")
                                            }
                                            OutlinedButton(
                                                onClick = onImportDeviceFile,
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Import")
                                            }
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(bottom = 8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .testTag("sandbox_file_list")
                                ) {
                                    items(filteredFiles, key = { it.localPath }) { doc ->
                                        SandboxFileRowCard(
                                            artifact = doc,
                                            atmosphere = atmosphere,
                                            onOpenPreview = { selectedFile = doc },
                                            onDuplicate = { onDuplicateFile(doc) },
                                            onShare = { onShareFile(doc) },
                                            onDelete = { onDeleteFile(doc) }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        SandboxDocumentPreviewPane(
                            artifact = activeDoc,
                            atmosphere = atmosphere,
                            initialContent = remember(activeDoc.localPath, activeDoc.updatedAtMs) {
                                onReadPreviewContent(activeDoc)
                            },
                            onSaveEdited = { updated -> onSaveEditedDocument(activeDoc, updated) },
                            onRename = { newName ->
                                pendingRenameNewName = newName
                                onRenameFile(activeDoc, newName)
                            },
                            onDuplicate = { onDuplicateFile(activeDoc) },
                            onCopy = { onCopyFileContent(activeDoc) },
                            onExport = { onExportFile(activeDoc) },
                            onShare = { onShareFile(activeDoc) },
                            onDelete = {
                                onDeleteFile(activeDoc)
                                selectedFile = null
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickCreateDocumentCard(
    atmosphere: SarahAtmosphere,
    onCreate: (name: String, ext: String, body: String) -> Unit,
    onCancel: () -> Unit
) {
    var name by remember { mutableStateOf("note_${System.currentTimeMillis() % 1000}") }
    var ext by remember { mutableStateOf("md") }
    var body by remember { mutableStateOf("# Sarah Sandbox Note\n\n") }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = atmosphere.surfaceElevated,
        border = BorderStroke(1.dp, atmosphere.accentPrimary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sandbox_quick_create_card")
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Create Local Document",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = atmosphere.accentPrimary
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("File name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sandbox_create_name_input")
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("txt", "md", "json", "csv", "pdf", "png", "zip").forEach { fmt ->
                    FilterChip(
                        selected = ext == fmt,
                        onClick = { ext = fmt },
                        label = { Text(fmt.uppercase(Locale.US)) }
                    )
                }
            }
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text("Content") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sandbox_create_body_input")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onCancel) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onCreate(name.ifBlank { "sarah_doc" }, ext, body) },
                    colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                    modifier = Modifier.testTag("sandbox_create_confirm_button")
                ) {
                    Text("Create")
                }
            }
        }
    }
}

@Composable
private fun SandboxFileRowCard(
    artifact: SarahFileArtifact,
    atmosphere: SarahAtmosphere,
    onOpenPreview: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val dateLabel = remember(artifact.updatedAtMs) {
        SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(artifact.updatedAtMs))
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = atmosphere.surface.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, atmosphere.border.copy(alpha = 0.72f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClick = onOpenPreview)
                    .padding(vertical = 4.dp)
                    .testTag("sandbox_file_item_${artifact.fileName}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = atmosphere.accentPrimary.copy(alpha = 0.14f)
                ) {
                    Icon(
                        imageVector = iconForArtifact(artifact),
                        contentDescription = artifact.formatBadge,
                        tint = atmosphere.accentPrimary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artifact.fileName,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${artifact.formatBadge} • ${SarahFileStudio.formatBytes(artifact.sizeBytes)} • $dateLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = atmosphere.accentSecondary
                    )
                    if (artifact.previewText.isNotBlank()) {
                        Text(
                            text = artifact.previewText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            IconButton(
                onClick = onShare,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sandbox_quick_share_${artifact.fileName}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = "Share ${artifact.fileName}",
                    tint = atmosphere.accentPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SandboxDocumentPreviewPane(
    artifact: SarahFileArtifact,
    atmosphere: SarahAtmosphere,
    initialContent: String,
    onSaveEdited: (String) -> Unit,
    onRename: (String) -> Unit,
    onDuplicate: () -> Unit,
    onCopy: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var isEditing by remember(artifact.localPath) { mutableStateOf(false) }
    var editedText by remember(artifact.localPath, initialContent) { mutableStateOf(initialContent) }
    var showRenameRow by remember(artifact.localPath) { mutableStateOf(false) }
    var renameInput by remember(artifact.localPath) { mutableStateOf(artifact.fileName) }
    var confirmDelete by remember(artifact.localPath) { mutableStateOf(false) }

    val ext = artifact.fileName.substringAfterLast('.', "").lowercase(Locale.US)
    val isEditable = SarahFileStudio.isTextLike(artifact.mimeType, artifact.fileName) || ext == "pdf"
    val previewBitmap: Bitmap? = remember(artifact.localPath, artifact.updatedAtMs) {
        loadDocumentPreviewBitmap(artifact)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sandbox_file_preview_pane"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Rename bar
        AnimatedVisibility(visible = showRenameRow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("New file name") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sandbox_rename_input")
                )
                Button(
                    onClick = {
                        onRename(renameInput)
                        showRenameRow = false
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("sandbox_rename_confirm_button")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Confirm rename")
                }
            }
        }

        // Delete confirmation bar
        AnimatedVisibility(visible = confirmDelete) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Delete ${artifact.fileName}?",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
                    Button(
                        onClick = onDelete,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.testTag("sandbox_delete_confirm_button")
                    ) {
                        Text("Delete")
                    }
                }
            }
        }

        // Main document preview or editor canvas
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = atmosphere.surface.copy(alpha = 0.90f),
            border = BorderStroke(1.dp, atmosphere.border),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (previewBitmap != null) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "Preview of ${artifact.fileName}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                }

                if (isEditing) {
                    OutlinedTextField(
                        value = editedText,
                        onValueChange = { editedText = it },
                        label = { Text("Edit Document") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        minLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sandbox_edit_doc_input")
                    )
                } else {
                    Text(
                        text = initialContent,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Operations Action Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isEditable) {
                if (isEditing) {
                    Button(
                        onClick = {
                            onSaveEdited(editedText)
                            isEditing = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = atmosphere.accentPrimary),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sandbox_save_doc_button")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save")
                    }
                    TextButton(
                        onClick = {
                            editedText = initialContent
                            isEditing = false
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) { Text("Cancel") }
                } else {
                    OutlinedButton(
                        onClick = { isEditing = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sandbox_edit_doc_button")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit")
                    }
                }
            }

            OutlinedButton(
                onClick = { showRenameRow = !showRenameRow },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sandbox_rename_doc_button")
            ) {
                Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Rename")
            }

            OutlinedButton(
                onClick = onDuplicate,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sandbox_duplicate_doc_button")
            ) {
                Icon(Icons.Rounded.FileCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Duplicate")
            }

            OutlinedButton(
                onClick = onCopy,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sandbox_copy_doc_button")
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy")
            }

            OutlinedButton(
                onClick = onExport,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sandbox_export_doc_button")
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export")
            }

            OutlinedButton(
                onClick = onShare,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sandbox_share_doc_button")
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share")
            }

            OutlinedButton(
                onClick = { confirmDelete = !confirmDelete },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sandbox_delete_doc_button")
            ) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun iconForArtifact(artifact: SarahFileArtifact): ImageVector {
    val ext = artifact.fileName.substringAfterLast('.', "").lowercase(Locale.US)
    return when {
        ext == "pdf" || artifact.mimeType == "application/pdf" -> Icons.Rounded.PictureAsPdf
        artifact.mimeType.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp") -> Icons.Rounded.Image
        ext == "zip" || artifact.mimeType.contains("zip") -> Icons.Rounded.Archive
        ext in setOf("kt", "java", "py", "js", "ts", "json", "xml", "html", "sql") -> Icons.Rounded.Code
        else -> Icons.Rounded.Description
    }
}

private fun loadDocumentPreviewBitmap(artifact: SarahFileArtifact): Bitmap? = runCatching {
    val file = File(artifact.localPath)
    if (!file.exists()) return@runCatching null
    val ext = artifact.fileName.substringAfterLast('.', "").lowercase(Locale.US)
    when {
        artifact.mimeType.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp") -> {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 1080 || bounds.outHeight / sample > 1080) {
                sample *= 2
            }
            BitmapFactory.Options().apply { inSampleSize = sample }
                .let { BitmapFactory.decodeFile(file.absolutePath, it) }
        }
        ext == "pdf" || artifact.mimeType == "application/pdf" -> {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return@use null
                    renderer.openPage(0).use { page ->
                        val bmp = Bitmap.createBitmap(
                            page.width.coerceIn(1, 900),
                            page.height.coerceIn(1, 1200),
                            Bitmap.Config.ARGB_8888
                        )
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }
        else -> null
    }
}.getOrNull()
