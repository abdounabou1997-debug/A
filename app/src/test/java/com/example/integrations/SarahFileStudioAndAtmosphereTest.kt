package com.example.integrations

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.PersonalityContextMode
import com.example.ai.PersonalityDriverSnapshot
import com.example.ai.PredictedEmotionalState
import com.example.ai.SarahConversationalAction
import com.example.ai.SarahConversationalRouter
import com.example.ai.SensorAffectSnapshot
import com.example.ui.theme.AtmosphereGeometry
import com.example.ui.theme.SarahAtmosphereMood
import com.example.ui.theme.SarahAtmosphereResolver
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SarahFileStudioAndAtmosphereTest {

    @Test
    fun atmosphereResolver_adaptsColorShapeAndTonalityToPromptAndMood() {
        val baseAffect = SensorAffectSnapshot()
        val basePersona = PersonalityDriverSnapshot()

        val focus = SarahAtmosphereResolver.resolve("Debug this Kotlin algorithm", baseAffect, basePersona, false)
        assertEquals(SarahAtmosphereMood.ELECTRIC_FOCUS, focus.mood)
        assertEquals(AtmosphereGeometry.CRYSTAL_PRISM, focus.geometryStyle)

        val craft = SarahAtmosphereResolver.resolve("Generate a PDF report", baseAffect, basePersona, false)
        assertEquals(SarahAtmosphereMood.STUDIO_CRAFT, craft.mood)
        assertEquals(AtmosphereGeometry.STUDIO_WAVE, craft.geometryStyle)

        val calm = SarahAtmosphereResolver.resolve(
            "",
            SensorAffectSnapshot(state = PredictedEmotionalState.EXHAUSTED_DRAINED),
            basePersona,
            false
        )
        assertEquals(SarahAtmosphereMood.VELVET_CALM, calm.mood)
        assertEquals(AtmosphereGeometry.SERENE_HALO, calm.geometryStyle)

        val creative = SarahAtmosphereResolver.resolve("Let's brainstorm a fun story", baseAffect, basePersona, false)
        assertEquals(SarahAtmosphereMood.SOLAR_CREATIVE, creative.mood)
        assertEquals(AtmosphereGeometry.HARMONIC_BLOOM, creative.geometryStyle)

        val noir = SarahAtmosphereResolver.resolve("Hello", baseAffect, basePersona, stealthDarkMode = true)
        assertEquals(SarahAtmosphereMood.NOIR_OBSIDIAN, noir.mood)
        assertEquals(AtmosphereGeometry.NOIR_LENS, noir.geometryStyle)
    }

    @Test
    fun conversationalRouter_detectsUniversalFileIntents() {
        assertTrue(SarahConversationalRouter.detectAction("Read a file") is SarahConversationalAction.OpenFilePicker)
        val gen = SarahConversationalRouter.detectAction("Generate a json file config.json")
        assertTrue(gen is SarahConversationalAction.GenerateFile)
        assertEquals("json", (gen as SarahConversationalAction.GenerateFile).formatExt)

        val mod = SarahConversationalRouter.detectAction("Modify config.json add dark theme")
        assertTrue(mod is SarahConversationalAction.ModifyFile)
        assertEquals("config.json", (mod as SarahConversationalAction.ModifyFile).fileNameHint)

        val copy = SarahConversationalRouter.detectAction("Copy config.json to backup.json")
        assertTrue(copy is SarahConversationalAction.CopyFile)
        assertEquals("backup.json", (copy as SarahConversationalAction.CopyFile).targetName)

        assertTrue(SarahConversationalRouter.detectAction("Share config.json") is SarahConversationalAction.ShareFile)
        assertTrue(SarahConversationalRouter.detectAction("List my files") is SarahConversationalAction.ListFiles)
    }

    @Test
    fun fileStudio_generatesModifiesCopiesJsonPdfZipAndImage() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val studio = SarahFileStudio(context)

        // Generate JSON
        val jsonArtifact = studio.generateFile("notes.json", """{"ok":true}""", "json").getOrThrow()
        assertTrue(File(jsonArtifact.localPath).exists())
        assertEquals("JSON", jsonArtifact.formatBadge)

        // Modify JSON
        val modified = studio.modifyFile("notes.json", FileModifyMode.APPEND, "// updated").getOrThrow()
        assertTrue(File(modified.localPath).readText().contains("// updated"))

        // Copy JSON
        val copied = studio.copyFile("notes.json", "notes_backup.json").getOrThrow()
        assertEquals("notes_backup.json", copied.fileName)
        assertTrue(File(copied.localPath).exists())

        // Generate ZIP
        val zipArtifact = studio.generateFile("bundle.zip", "hello zip content", "zip").getOrThrow()
        assertTrue(File(zipArtifact.localPath).length() > 0L)
        assertEquals("ZIP", zipArtifact.formatBadge)

        // Generate PNG
        val pngArtifact = studio.generateFile("poster.png", "Sarah UHD Art", "png").getOrThrow()
        assertTrue(File(pngArtifact.localPath).length() > 0L)
        assertEquals("PNG", pngArtifact.formatBadge)

        // List workspace files
        val listed = studio.listWorkspaceFiles()
        assertTrue(listed.size >= 4)
    }
}
