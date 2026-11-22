package com.example.ai

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.SarahDatabase
import com.example.data.local.SkillNodeEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MLPTrainingLoopTest {

    @Test
    fun executeLocalOptimizationPass_optimizesWeightsFromLocalMemoriesAndWritesAuditNotice() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = SarahDatabase.getInstance(context)
        val userId = "test_user_mlp_service"

        db.memoryDao().upsertMemory(
            MemoryChunkEntity(
                userId = userId,
                content = "Kotlin Android Room database stores neural weight matrices locally",
                source = "storage",
                tagsCsv = "room,android",
                vectorCsv = "0.1,0.2"
            )
        )
        db.memoryDao().upsertMemory(
            MemoryChunkEntity(
                userId = userId,
                content = "Inspect GitHub repository commits and Kotlin pull requests",
                source = "github",
                tagsCsv = "github,kotlin",
                vectorCsv = "0.2,0.3"
            )
        )
        db.skillDao().upsertSkill(
            SkillNodeEntity(
                id = "skill_test_1",
                userId = userId,
                name = "Local Optimizer",
                domain = "Coding",
                proficiency = 0.80,
                promptTemplate = "Optimize Kotlin weights"
            )
        )
        db.neuralStateDao().upsertHebbianNode(
            HebbianMemoryNodeEntity(
                nodeId = "hebb_test_node",
                conceptLabel = "Offline Neural Replay",
                domain = "Memory",
                source = "test",
                vector64Csv = "0.1,0.1",
                activationEnergy = 0.9f,
                synapticWeight = 0.75f
            )
        )

        val report = MLPTrainingLoop.executeLocalOptimizationPass(
            context = context,
            userId = userId,
            epochs = 3
        )

        assertTrue(report.samplesTrained >= 3)
        assertTrue(report.epochsTotal > 1L)
        assertTrue(report.hebbianUpdatesTotal > 0L)
        assertEquals(MLPTrainingLoop.LoopPhase.COMPLETED, MLPTrainingLoop.statusFlow.value.phase)
        assertEquals(report.samplesTrained, MLPTrainingLoop.statusFlow.value.samplesTrained)

        val audits = db.opsDao().observeAuditLogs(userId).first()
        assertTrue(audits.any { it.action == "MLP_SERVICE_OPTIMIZE" && it.status == "SUCCESS" })

        val notices = db.opsDao().observeLearningNotices(userId).first()
        assertTrue(notices.any { it.title == "Background MLPTrainingLoop Complete" })
    }

    @Test
    fun backgroundServiceLifecycle_bindsAndHandlesStartIntentCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, MLPTrainingLoop::class.java).apply {
            putExtra(MLPTrainingLoop.EXTRA_USER_ID, "service_lifecycle_user")
            putExtra(MLPTrainingLoop.EXTRA_EPOCHS, 2)
            putExtra(MLPTrainingLoop.EXTRA_FOREGROUND, false)
        }
        val controller = Robolectric.buildService(MLPTrainingLoop::class.java, intent)
        val service = controller.create().bind().get()
        val binder = service.onBind(intent) as MLPTrainingLoop.LocalBinder
        assertEquals(service, binder.getService())

        val startMode = service.onStartCommand(intent, 0, 1)
        assertEquals(android.app.Service.START_NOT_STICKY, startMode)
        controller.destroy()
    }
}
