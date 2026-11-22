package com.example.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.security.SarahCryptoManager
import com.example.core.security.SarahPreferences
import com.example.data.local.AuditLogEntity
import com.example.data.local.LearningNoticeEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Android Background Service executing local MLP + Hebbian weight optimization epochs
 * on Sarah-Neural v1 using offline Room memories, Hebbian concept nodes, and skill nodes.
 */
class MLPTrainingLoop : Service() {

    enum class LoopPhase {
        IDLE,
        RUNNING,
        COMPLETED,
        FAILED
    }

    data class LoopStatus(
        val phase: LoopPhase = LoopPhase.IDLE,
        val userId: String = "",
        val epochsCompleted: Long = 0L,
        val samplesTrained: Int = 0,
        val lossBefore: Float = 0f,
        val lossAfter: Float = 0f,
        val accuracyAfter: Float = 0f,
        val hebbianSteps: Long = 0L,
        val durationMs: Long = 0L,
        val statusMessage: String = "Standby — ready to optimize weights on local data",
        val updatedAtMs: Long = System.currentTimeMillis()
    )

    inner class LocalBinder : Binder() {
        fun getService(): MLPTrainingLoop = this@MLPTrainingLoop
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeJob: Job? = null

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val userId = intent?.getStringExtra(EXTRA_USER_ID).orEmpty().ifBlank { "local_operator" }
        val epochs = intent?.getIntExtra(EXTRA_EPOCHS, DEFAULT_EPOCHS)?.coerceIn(1, 20) ?: DEFAULT_EPOCHS
        val runAsForeground = intent?.getBooleanExtra(EXTRA_FOREGROUND, false) ?: false

        if (runAsForeground) {
            promoteToForegroundSafe("Optimizing Sarah-Neural weights on local data...")
        }

        _statusFlow.value = _statusFlow.value.copy(
            phase = LoopPhase.RUNNING,
            userId = userId,
            statusMessage = "Running local MLP + Hebbian pass ($epochs epochs)...",
            updatedAtMs = System.currentTimeMillis()
        )

        activeJob?.cancel()
        activeJob = serviceScope.launch {
            try {
                executeLocalOptimizationPass(
                    context = applicationContext,
                    userId = userId,
                    epochs = epochs
                )
            } catch (err: Exception) {
                _statusFlow.value = _statusFlow.value.copy(
                    phase = LoopPhase.FAILED,
                    statusMessage = "Optimization failed: ${err.localizedMessage ?: "Unknown error"}",
                    updatedAtMs = System.currentTimeMillis()
                )
            } finally {
                if (runAsForeground) {
                    stopForegroundCompat()
                }
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        activeJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun promoteToForegroundSafe(contentText: String) {
        runCatching {
            val notification = buildServiceNotification(contentText)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun stopForegroundCompat() {
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    private fun buildServiceNotification(body: String): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Sarah Neural Background Optimization",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "On-device MLP weight optimization using local encrypted & Room data."
            }
            nm.createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Sarah-Neural v1 Background Optimizer")
            .setContentText(body)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        const val EXTRA_USER_ID = "extra_user_id"
        const val EXTRA_EPOCHS = "extra_epochs"
        const val EXTRA_FOREGROUND = "extra_foreground"
        private const val DEFAULT_EPOCHS = 4
        private const val CHANNEL_ID = "sarah_mlp_service"
        private const val NOTIFICATION_ID = 4107

        private val _statusFlow = MutableStateFlow(LoopStatus())
        val statusFlow: StateFlow<LoopStatus> = _statusFlow.asStateFlow()

        fun start(
            context: Context,
            userId: String,
            epochs: Int = DEFAULT_EPOCHS,
            asForeground: Boolean = false
        ) {
            val intent = Intent(context.applicationContext, MLPTrainingLoop::class.java).apply {
                putExtra(EXTRA_USER_ID, userId)
                putExtra(EXTRA_EPOCHS, epochs)
                putExtra(EXTRA_FOREGROUND, asForeground)
            }
            if (asForeground) {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } else {
                context.applicationContext.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.applicationContext.stopService(Intent(context.applicationContext, MLPTrainingLoop::class.java))
        }

        suspend fun executeLocalOptimizationPass(
            context: Context,
            userId: String,
            epochs: Int = DEFAULT_EPOCHS
        ): ReplayTrainingReport {
            val db = SarahDatabase.getInstance(context)
            val neuralRepo = NeuralStateRepository(db.neuralStateDao())
            val installer = SarahModelInstaller(context)
            val engine = SarahNeuralEngine(installer = installer, neuralRepository = neuralRepo)
            engine.ensureInitialized()

            // Gather strictly device-local datasets: Room episodic memories, Hebbian nodes, and skills
            val localMemories = db.memoryDao().getMemoriesSnapshot(userId)
            val hebbianNodes = db.neuralStateDao().getHebbianNodesSnapshot()
            val skillNodes = db.skillDao().getSkillsSnapshot(userId)

            val auxiliarySamples = mutableListOf<Pair<String, CognitiveExpert>>()
            hebbianNodes.take(30).forEach { node ->
                val expert = mapDomainToExpert(node.domain)
                auxiliarySamples.add("${node.conceptLabel} ${node.domain}" to expert)
            }
            skillNodes.take(20).forEach { skill ->
                val expert = mapDomainToExpert(skill.domain)
                auxiliarySamples.add("${skill.name} ${skill.promptTemplate}" to expert)
            }

            val report = engine.updateWeightsBatch(
                memories = localMemories,
                extraSamples = auxiliarySamples,
                epochs = epochs
            )

            val hebbTelemetry = engine.triggerHebbianLearning(
                text = "background mlp service optimization across ${localMemories.size} memories and ${hebbianNodes.size} nodes",
                expert = CognitiveExpert.MEMORY_RECALL,
                reward = 0.85f
            )

            val prefs = SarahPreferences(context)
            val settings = prefs.settingsFlow.first()
            val summary = "MLPTrainingLoop trained ${report.samplesTrained} local samples in ${report.durationMs}ms " +
                "(loss ${"%.4f".format(Locale.US, report.avgLossBefore)} → ${"%.4f".format(Locale.US, report.avgLossAfter)}, " +
                "acc=${(report.accuracyAfter * 100).toInt()}%, Hebbian=${hebbTelemetry.stepsTotal})."

            val now = System.currentTimeMillis()
            val hash = SarahCryptoManager.computeChainedAuditHash(
                prevHash = settings.lastAuditHash,
                action = "MLP_SERVICE_OPTIMIZE",
                pipeline = "LOCAL",
                detail = summary,
                timestampMs = now
            )
            prefs.updateLastAuditHash(hash)
            db.opsDao().insertAuditLog(
                AuditLogEntity(
                    userId = userId,
                    action = "MLP_SERVICE_OPTIMIZE",
                    pipeline = "LOCAL",
                    detail = summary,
                    status = "SUCCESS",
                    latencyMs = report.durationMs,
                    integrityHash = hash,
                    syncedToCloud = false,
                    createdAtMs = now
                )
            )
            db.opsDao().insertNotice(
                LearningNoticeEntity(
                    userId = userId,
                    title = "Background MLPTrainingLoop Complete",
                    summary = summary,
                    metricDelta = "Loss ${"%.4f".format(Locale.US, report.avgLossAfter)}"
                )
            )

            _statusFlow.value = LoopStatus(
                phase = LoopPhase.COMPLETED,
                userId = userId,
                epochsCompleted = report.epochsTotal,
                samplesTrained = report.samplesTrained,
                lossBefore = report.avgLossBefore,
                lossAfter = report.avgLossAfter,
                accuracyAfter = report.accuracyAfter,
                hebbianSteps = hebbTelemetry.stepsTotal,
                durationMs = report.durationMs,
                statusMessage = summary,
                updatedAtMs = now
            )
            return report
        }

        private fun mapDomainToExpert(domain: String): CognitiveExpert {
            return CognitiveExpert.entries.firstOrNull {
                it.domain.equals(domain, ignoreCase = true)
            } ?: CognitiveExpert.MEMORY_RECALL
        }
    }
}
