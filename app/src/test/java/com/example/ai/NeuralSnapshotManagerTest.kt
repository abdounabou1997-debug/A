package com.example.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuralSnapshotManagerTest {

    private lateinit var context: Context
    private lateinit var db: SarahDatabase
    private lateinit var installer: SarahModelInstaller
    private lateinit var neuralRepository: NeuralStateRepository
    private lateinit var engine: SarahNeuralEngine
    private lateinit var snapshotManager: NeuralSnapshotManager
    private val userId = "u_snapshot_test"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
        neuralRepository = NeuralStateRepository(db.neuralStateDao())
        engine = SarahNeuralEngine(
            installer = installer,
            neuralRepository = neuralRepository,
            neuralLogStream = NeuralLogStream(maxEntries = 32)
        )
        snapshotManager = NeuralSnapshotManager(
            context = context,
            db = db,
            neuralRepository = neuralRepository,
            neuralEngine = engine,
            installer = installer
        )
        snapshotManager.snapshotsDir.deleteRecursively()
    }

    @After
    fun tearDown() {
        db.close()
        installer.modelDir.deleteRecursively()
        snapshotManager.snapshotsDir.deleteRecursively()
    }

    @Test
    fun saveListExportAndDeleteSnapshot_preservesFullNeuralMemoryState() = runBlocking {
        engine.ensureInitialized()
        engine.learnFromText("Sarah uses local snapshots for version control.", "chat")
        engine.processInput("analyze kotlin coroutines architecture")
        db.memoryDao().upsertMemory(
            MemoryChunkEntity(
                id = "mem_snap_1",
                userId = userId,
                content = "Snapshot backup verification memory",
                source = "chat",
                tagsCsv = "backup",
                vectorCsv = "0.1,0.2,0.3",
                importance = 0.9
            )
        )

        val saved = snapshotManager.saveLocalSnapshot(userId, label = "v1.0-pre-prune")
        assertEquals("v1.0-pre-prune", saved.label)
        assertTrue(saved.fileName.startsWith("sarah-neural-v1-0-pre-prune-"))
        assertTrue(saved.fileName.endsWith(".json"))
        assertTrue(saved.sizeBytes > 256L)
        assertEquals(12, saved.sha256Short.length)
        assertTrue(saved.matrixCount >= 3)
        assertTrue(saved.hebbianNodeCount >= 1)
        assertEquals(1, saved.memoryCount)
        assertTrue(saved.kgTripleCount >= 1)

        val savedFile = File(saved.absolutePath)
        assertTrue(savedFile.exists())
        val parsed = JSONObject(savedFile.readText(Charsets.UTF_8))
        assertEquals(NeuralSnapshotManager.SCHEMA_ID, parsed.getString("schema"))
        assertEquals(NeuralSnapshotManager.FORMAT_VERSION, parsed.getInt("formatVersion"))
        assertEquals("v1.0-pre-prune", parsed.getString("label"))
        assertTrue(parsed.getString("sha256").length == 64)
        val payload = parsed.getJSONObject("payload")
        assertTrue(payload.getJSONArray("weightMatrices").length() >= 3)
        assertTrue(payload.getJSONArray("hebbianNodes").length() >= 1)
        assertEquals(1, payload.getJSONArray("episodicMemories").length())
        assertTrue(payload.has("activationState"))

        // Verify listing returns saved snapshot
        val listed = snapshotManager.listLocalSnapshots()
        assertEquals(1, listed.size)
        assertEquals(saved.fileName, listed.first().fileName)

        // Verify stream export writes valid JSON
        val (jsonText, _) = snapshotManager.buildSnapshotJson(userId, label = "git-export")
        val out = ByteArrayOutputStream()
        snapshotManager.exportJsonToStream(jsonText, out)
        val exportedObj = JSONObject(out.toString("UTF-8"))
        assertEquals("git-export", exportedObj.getString("label"))

        // Verify deletion removes local file
        assertTrue(snapshotManager.deleteLocalSnapshot(saved.fileName))
        assertFalse(savedFile.exists())
        assertTrue(snapshotManager.listLocalSnapshots().isEmpty())
    }
}
