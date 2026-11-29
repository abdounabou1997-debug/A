package com.example.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CognitiveExpert
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahNeuralEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeuralStateRoomTest {

    private lateinit var context: Context
    private lateinit var db: SarahDatabase
    private lateinit var repo: NeuralStateRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = NeuralStateRepository(db.neuralStateDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun roomPersistsLearnedWeightMatricesActivationStatesAndHebbianNodes_acrossEngineRestart() = runBlocking {
        val installer = SarahModelInstaller(context)
        installer.modelDir.deleteRecursively()

        val engine = SarahNeuralEngine(
            installer = installer,
            neuralRepository = repo
        )
        engine.ensureInitialized(forceWarmup = true)

        // Train and fire Hebbian plasticity + inference activation state
        val query = "inspect github kotlin repository pull request"
        val inf = engine.analyzeQuery(query)
        assertEquals(CognitiveExpert.CODING_GITHUB, inf.expert)

        engine.reinforceInteraction(query, CognitiveExpert.CODING_GITHUB, positive = true)
        engine.reinforceInteraction(query, CognitiveExpert.CODING_GITHUB, positive = true)
        val hebbAfterCycle = engine.runHebbianCycle(
            text = "kotlin room sqlite matrix persistence and hebbian synapses",
            expert = CognitiveExpert.MEMORY_RECALL,
            reward = 0.95f
        )
        engine.learnFromText(
            "Room database stores neural weight matrices persistently across restarts.",
            source = "test"
        )
        val hebbFinal = engine.getHebbianTelemetry()
        assertTrue(hebbFinal.stepsTotal > hebbAfterCycle.stepsTotal)

        val matricesBeforeRestart = repo.observeWeightMatrices().first()
        assertEquals(3, matricesBeforeRestart.size)
        val matrixIds = matricesBeforeRestart.map { it.matrixId }.toSet()
        assertTrue(matrixIds.contains(NeuralStateRepository.MATRIX_EMBEDDINGS))
        assertTrue(matrixIds.contains(NeuralStateRepository.MATRIX_MLP_CORE))
        assertTrue(matrixIds.contains(NeuralStateRepository.MATRIX_HEBBIAN))

        val savedMlp = repo.loadMlpWeights()
        assertNotNull(savedMlp)
        val savedHebbian = repo.loadHebbianMatrices()
        assertNotNull(savedHebbian)
        assertEquals(hebbFinal.stepsTotal, savedHebbian!!.hebbianSteps)

        val savedActivation = repo.observeActivationState().first()
        assertNotNull(savedActivation)
        assertTrue(savedActivation!!.hiddenReLuCsv.split(",").size == 64)
        assertTrue(savedActivation.eligibilityTraceCsv.split(",").size == 64)
        assertTrue(savedActivation.synapticEnergy > 0f)

        val nodesBeforeRestart = repo.observeHebbianNodes().first()
        assertTrue(nodesBeforeRestart.size >= CognitiveExpert.entries.size + 1)
        val firedNode = nodesBeforeRestart.firstOrNull {
            it.conceptLabel.contains("inspect github kotlin", ignoreCase = true)
        }
        assertNotNull(firedNode)
        assertTrue(firedNode!!.firingCount >= 2L)
        assertTrue(firedNode.cumulativeReward > 1.0f)

        val expectedMetrics = engine.getMetrics()

        // Simulate complete app restart: wipe in-memory engine AND delete disk .bin backups so
        // the restarted engine MUST restore learned weights and activation trace purely from Room!
        installer.mlpFile.delete()
        installer.hebbianFile.delete()
        installer.embeddingsFile.delete()
        installer.configFile.delete()

        val restartedEngine = SarahNeuralEngine(
            installer = SarahModelInstaller(context),
            neuralRepository = NeuralStateRepository(db.neuralStateDao())
        )
        val restoredMetrics = restartedEngine.ensureInitialized()
        val restoredHebbian = restartedEngine.getHebbianTelemetry()
        val restoredActivation = restartedEngine.getPersistedActivationState()
        val restoredNodes = restartedEngine.getHebbianMemoryNodes()

        assertEquals(expectedMetrics.epochsTrained, restoredMetrics.epochsTrained)
        assertEquals(expectedMetrics.totalUpdates, restoredMetrics.totalUpdates)
        assertEquals(hebbFinal.stepsTotal, restoredHebbian.stepsTotal)
        assertEquals(hebbFinal.latentFrobeniusNorm, restoredHebbian.latentFrobeniusNorm, 1e-4f)
        assertNotNull(restoredActivation)
        assertEquals(savedActivation.lastQuery, restoredActivation!!.lastQuery)
        assertEquals(savedActivation.synapticEnergy, restoredActivation.synapticEnergy, 1e-4f)
        assertEquals(nodesBeforeRestart.size, restoredNodes.size)
    }

    @Test
    fun migration1To2_createsNeuralTablesWithoutLosingExistingData() {
        val dbName = "migration_test_sarah.db"
        context.deleteDatabase(dbName)

        // Create a version-1 SQLite database manually with the original v1 schema
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `memory_chunks` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `content` TEXT NOT NULL, `source` TEXT NOT NULL, `tagsCsv` TEXT NOT NULL, `vectorCsv` TEXT NOT NULL, `importance` REAL NOT NULL, `syncedToCloud` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `skill_nodes` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `name` TEXT NOT NULL, `domain` TEXT NOT NULL, `proficiency` REAL NOT NULL, `usageCount` INTEGER NOT NULL, `promptTemplate` TEXT NOT NULL, `version` INTEGER NOT NULL, `syncedToCloud` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `skill_evolutions` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `title` TEXT NOT NULL, `moduleName` TEXT NOT NULL, `rationale` TEXT NOT NULL, `proposedDiff` TEXT NOT NULL, `status` TEXT NOT NULL, `syncedToCloud` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `terminal_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` TEXT NOT NULL, `command` TEXT NOT NULL, `output` TEXT NOT NULL, `exitCode` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `audit_logs` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `action` TEXT NOT NULL, `pipeline` TEXT NOT NULL, `detail` TEXT NOT NULL, `status` TEXT NOT NULL, `latencyMs` INTEGER NOT NULL, `integrityHash` TEXT NOT NULL, `syncedToCloud` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `incident_alerts` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `severity` TEXT NOT NULL, `component` TEXT NOT NULL, `message` TEXT NOT NULL, `recoveryAction` TEXT NOT NULL, `status` TEXT NOT NULL, `syncedToCloud` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `learning_notices` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `title` TEXT NOT NULL, `summary` TEXT NOT NULL, `metricDelta` TEXT NOT NULL, `isRead` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "INSERT INTO memory_chunks VALUES ('m1','u1','Pre-migration memory','chat','tag','0.1,0.2',0.9,0,1000)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()

        val migratedDb = Room.databaseBuilder(context, SarahDatabase::class.java, dbName)
            .addMigrations(
                SarahDatabase.MIGRATION_1_2,
                SarahDatabase.MIGRATION_2_3,
                SarahDatabase.MIGRATION_3_4,
                SarahDatabase.MIGRATION_4_5,
                SarahDatabase.MIGRATION_5_6
            )
            .allowMainThreadQueries()
            .build()

        runBlocking {
            val memories = migratedDb.memoryDao().getMemoriesSnapshot("u1")
            assertEquals(1, memories.size)
            assertEquals("Pre-migration memory", memories.first().content)

            val migratedRepo = NeuralStateRepository(migratedDb.neuralStateDao())
            migratedRepo.saveActivationState(
                NeuralActivationStateEntity(
                    lastQuery = "post migration check",
                    activeExpertLabel = "Coding & GitHub",
                    confidence = 0.91f,
                    synapticEnergy = 1.42f
                )
            )
            val restored = migratedRepo.loadActivationState()
            assertNotNull(restored)
            assertEquals("post migration check", restored!!.lastQuery)
        }

        migratedDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun migration2To3_addsSyncAndChecksumColumns_preservingExistingMatricesAndHebbianNodes() {
        val dbName = "migration_v2_v3_sarah.db"
        context.deleteDatabase(dbName)

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `memory_chunks` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `content` TEXT NOT NULL, `source` TEXT NOT NULL, `tagsCsv` TEXT NOT NULL, `vectorCsv` TEXT NOT NULL, `importance` REAL NOT NULL, `syncedToCloud` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `skill_nodes` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `name` TEXT NOT NULL, `domain` TEXT NOT NULL, `proficiency` REAL NOT NULL, `usageCount` INTEGER NOT NULL, `promptTemplate` TEXT NOT NULL, `version` INTEGER NOT NULL, `syncedToCloud` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `skill_evolutions` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `title` TEXT NOT NULL, `moduleName` TEXT NOT NULL, `rationale` TEXT NOT NULL, `proposedDiff` TEXT NOT NULL, `status` TEXT NOT NULL, `syncedToCloud` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `terminal_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` TEXT NOT NULL, `command` TEXT NOT NULL, `output` TEXT NOT NULL, `exitCode` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `audit_logs` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `action` TEXT NOT NULL, `pipeline` TEXT NOT NULL, `detail` TEXT NOT NULL, `status` TEXT NOT NULL, `latencyMs` INTEGER NOT NULL, `integrityHash` TEXT NOT NULL, `syncedToCloud` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `incident_alerts` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `severity` TEXT NOT NULL, `component` TEXT NOT NULL, `message` TEXT NOT NULL, `recoveryAction` TEXT NOT NULL, `status` TEXT NOT NULL, `syncedToCloud` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `learning_notices` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `title` TEXT NOT NULL, `summary` TEXT NOT NULL, `metricDelta` TEXT NOT NULL, `isRead` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    SarahDatabase.MIGRATION_1_2.migrate(db)
                    db.execSQL(
                        "INSERT INTO neural_weight_matrices VALUES ('mlp_core','Sarah-Neural-v1',384,4194312,1,X'0000803F',X'00000000',1.0,12,80,0.18,0.92,5000)"
                    )
                    db.execSQL(
                        "INSERT INTO hebbian_memory_nodes VALUES ('node_v2','Kotlin Room','Coding','inference','0.5,0.5',1.1,0.85,4,1.6,1000,5000)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()

        val migratedDb = Room.databaseBuilder(context, SarahDatabase::class.java, dbName)
            .addMigrations(
                SarahDatabase.MIGRATION_1_2,
                SarahDatabase.MIGRATION_2_3,
                SarahDatabase.MIGRATION_3_4,
                SarahDatabase.MIGRATION_4_5,
                SarahDatabase.MIGRATION_5_6
            )
            .allowMainThreadQueries()
            .build()

        runBlocking {
            val matrices = migratedDb.neuralStateDao().getAllWeightMatrices()
            assertEquals(1, matrices.size)
            assertEquals("mlp_core", matrices.first().matrixId)
            assertEquals(1L, matrices.first().revision)
            assertEquals(0L, matrices.first().checksumCrc32)
            assertEquals(false, matrices.first().syncedToCloud)

            val nodes = migratedDb.neuralStateDao().getHebbianNodesSnapshot()
            assertEquals(1, nodes.size)
            assertEquals("node_v2", nodes.first().nodeId)
            assertEquals(false, nodes.first().syncedToCloud)
        }

        migratedDb.close()
        context.deleteDatabase(dbName)
    }
}
