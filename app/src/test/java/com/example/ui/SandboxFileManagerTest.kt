package com.example.ui

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.SarahSettingsState
import com.example.integrations.SarahFileArtifact
import com.example.integrations.SarahFileStudio
import com.example.ui.components.SandboxFileManagerDialog
import com.example.ui.screens.SarahHubScreen
import com.example.ui.theme.SarahAtmospherePresets
import com.example.ui.theme.SarahTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SandboxFileManagerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun fileStudio_renamePreviewAndDeleteWorkStrictlyInsideSandbox() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val studio = SarahFileStudio(context)

        val generated = studio.generateFile("draft_spec.md", "# Draft Spec\nLine 1", "md").getOrThrow()
        assertTrue(File(generated.localPath).exists())

        val preview = studio.readFullDocumentPreview(generated)
        assertTrue(preview.contains("Draft Spec"))

        val renamed = studio.renameFile(generated, "final_spec").getOrThrow()
        assertEquals("final_spec.md", renamed.fileName)
        assertFalse(File(generated.localPath).exists())
        assertTrue(File(renamed.localPath).exists())

        // Deleting a path outside the sandbox must be refused
        val outsideArtifact = SarahFileArtifact(
            fileName = "outside.txt",
            mimeType = "text/plain",
            sizeBytes = 10L,
            localPath = File(context.cacheDir, "outside.txt").absolutePath
        )
        assertTrue(studio.deleteFile(outsideArtifact).isFailure)

        // Deleting inside the sandbox succeeds cleanly
        studio.deleteFile(renamed).getOrThrow()
        assertFalse(File(renamed.localPath).exists())
    }

    @Test
    fun sandboxFileManagerDialog_supportsCreateSearchPreviewEditRenameAndDelete() {
        val initialDoc = SarahFileArtifact(
            id = "doc-1",
            fileName = "notes.md",
            mimeType = "text/markdown",
            sizeBytes = 128L,
            localPath = "/tmp/sarah_files/notes.md",
            previewText = "Initial project notes"
        )
        val pdfDoc = SarahFileArtifact(
            id = "doc-2",
            fileName = "report.pdf",
            mimeType = "application/pdf",
            sizeBytes = 2048L,
            localPath = "/tmp/sarah_files/report.pdf",
            previewText = "PDF document • 1 page"
        )

        val filesState = mutableStateListOf(initialDoc, pdfDoc)
        var createdName = ""
        var createdExt = ""
        var createdBody = ""
        var savedBody = ""
        var renamedTo = ""
        var duplicatedFile = ""
        var copiedFile = ""
        var exportedFile = ""
        var sharedFile = ""
        var deletedFile = ""

        val atmosphere = SarahAtmospherePresets.WarmHearth

        composeRule.setContent {
            SarahTheme {
                SandboxFileManagerDialog(
                    files = filesState,
                    atmosphere = atmosphere,
                    onReadPreviewContent = { doc ->
                        if (doc.fileName == "notes.md") "# Project Notes\nAlpha content" else doc.previewText
                    },
                    onImportDeviceFile = {},
                    onCreateDocument = { name, body, ext ->
                        createdName = name
                        createdBody = body
                        createdExt = ext
                        filesState.add(
                            SarahFileArtifact(
                                id = "doc-new",
                                fileName = "$name.$ext",
                                mimeType = "text/plain",
                                sizeBytes = body.length.toLong(),
                                localPath = "/tmp/sarah_files/$name.$ext",
                                previewText = body
                            )
                        )
                    },
                    onSaveEditedDocument = { doc, updated ->
                        savedBody = updated
                        val idx = filesState.indexOfFirst { it.localPath == doc.localPath }
                        if (idx >= 0) {
                            filesState[idx] = doc.copy(previewText = updated, updatedAtMs = doc.updatedAtMs + 1L)
                        }
                    },
                    onDuplicateFile = { duplicatedFile = it.fileName },
                    onRenameFile = { doc, newName ->
                        renamedTo = newName
                        val idx = filesState.indexOfFirst { it.localPath == doc.localPath }
                        if (idx >= 0) {
                            filesState[idx] = doc.copy(
                                fileName = newName,
                                localPath = "/tmp/sarah_files/$newName"
                            )
                        }
                    },
                    onCopyFileContent = { copiedFile = it.fileName },
                    onExportFile = { exportedFile = it.fileName },
                    onShareFile = { sharedFile = it.fileName },
                    onDeleteFile = { doc ->
                        deletedFile = doc.fileName
                        filesState.removeAll { it.localPath == doc.localPath }
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sandbox_file_manager_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("sandbox_file_item_notes.md").assertIsDisplayed()
        composeRule.onNodeWithTag("sandbox_file_item_report.pdf").assertIsDisplayed()

        // Filter to PDF only
        composeRule.onNodeWithTag("sandbox_filter_DOCS").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sandbox_file_item_report.pdf").assertIsDisplayed()
        composeRule.onNodeWithTag("sandbox_file_item_notes.md").assertDoesNotExist()

        // Reset filter to ALL & search for notes
        composeRule.onNodeWithTag("sandbox_filter_ALL").performClick()
        composeRule.onNodeWithTag("sandbox_file_search_input").performTextInput("notes")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sandbox_file_item_notes.md").assertIsDisplayed()
        composeRule.onNodeWithTag("sandbox_file_item_report.pdf").assertDoesNotExist()
        composeRule.onNodeWithTag("sandbox_file_search_input").performTextReplacement("")
        composeRule.waitForIdle()

        // Create a new document
        composeRule.onNodeWithTag("sandbox_new_file_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sandbox_create_name_input").performScrollTo().performTextReplacement("quantum_log")
        composeRule.onNodeWithTag("sandbox_create_body_input").performScrollTo().performTextReplacement("Pruning pass complete.")
        composeRule.onNodeWithTag("sandbox_create_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("quantum_log", createdName)
        assertEquals("md", createdExt)
        assertEquals("Pruning pass complete.", createdBody)
        composeRule.onNodeWithTag("sandbox_file_list")
            .performScrollToNode(hasTestTag("sandbox_file_item_quantum_log.md"))
        composeRule.onNodeWithTag("sandbox_file_item_quantum_log.md").assertIsDisplayed()

        // Open notes.md preview
        composeRule.onNodeWithTag("sandbox_file_list")
            .performScrollToNode(hasTestTag("sandbox_file_item_notes.md"))
        composeRule.onNodeWithTag("sandbox_file_item_notes.md").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sandbox_file_preview_pane").assertIsDisplayed()
        composeRule.onNodeWithText("# Project Notes\nAlpha content").assertIsDisplayed()

        // Edit & save content
        composeRule.onNodeWithTag("sandbox_edit_doc_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sandbox_edit_doc_input").performTextReplacement("# Project Notes\nBeta updated")
        composeRule.onNodeWithTag("sandbox_save_doc_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("# Project Notes\nBeta updated", savedBody)

        // Duplicate, Copy, Export, Share
        composeRule.onNodeWithTag("sandbox_duplicate_doc_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("sandbox_copy_doc_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("sandbox_export_doc_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("sandbox_share_doc_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("notes.md", duplicatedFile)
        assertEquals("notes.md", copiedFile)
        assertEquals("notes.md", exportedFile)
        assertEquals("notes.md", sharedFile)

        // Rename document
        composeRule.onNodeWithTag("sandbox_rename_doc_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sandbox_rename_input").performTextReplacement("notes_v2.md")
        composeRule.onNodeWithTag("sandbox_rename_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals("notes_v2.md", renamedTo)

        // Delete with inline confirmation
        composeRule.onNodeWithTag("sandbox_delete_doc_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sandbox_delete_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals("notes_v2.md", deletedFile)
        composeRule.onNodeWithTag("sandbox_file_list").assertIsDisplayed()
    }

    @Test
    fun sarahHubScreen_folderButtonOpensSandboxFileManagerDialog() {
        var refreshed = false
        val doc = SarahFileArtifact(
            id = "hub-doc-1",
            fileName = "workspace_readme.txt",
            mimeType = "text/plain",
            sizeBytes = 64L,
            localPath = "/tmp/sarah_files/workspace_readme.txt",
            previewText = "Local sandbox readme"
        )

        composeRule.setContent {
            SarahTheme {
                SarahHubScreen(
                    messages = emptyList(),
                    isGenerating = false,
                    streamingText = "",
                    activeTraces = emptyList(),
                    modelMetrics = null,
                    isOnline = true,
                    unreadNoticesCount = 0,
                    settings = SarahSettingsState(),
                    workspaceFiles = listOf(doc),
                    onRefreshSandboxFiles = { refreshed = true },
                    onSendMessage = { _, _, _, _ -> },
                    onFeedback = { _, _ -> },
                    onToggleVoiceAutoSpeak = {},
                    onOpenNotices = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_sandbox_file_manager_button").performClick()
        composeRule.waitForIdle()

        assertTrue(refreshed)
        composeRule.onNodeWithTag("sandbox_file_manager_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("sandbox_file_item_workspace_readme.txt").assertIsDisplayed()
    }
}
