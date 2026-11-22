package com.example.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahNeuralEngine
import com.example.core.security.SarahCryptoManager
import com.example.core.security.SarahPreferences
import com.example.data.cloud.SarahCloudRepository
import com.example.data.local.AuditLogEntity
import com.example.data.local.LearningNoticeEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import com.example.data.local.SkillEvolutionEntity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.first
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

class SarahEvolutionWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val user = Firebase.auth.currentUser ?: return Result.success()
        val uid = user.uid

        val prefs = SarahPreferences(applicationContext)
        val settings = prefs.settingsFlow.first()
        if (!settings.allowBackgroundEvolution) {
            return Result.success()
        }

        val db = SarahDatabase.getInstance(applicationContext)
        val installer = SarahModelInstaller(applicationContext)
        val neuralRepo = NeuralStateRepository(db.neuralStateDao())
        val engine = SarahNeuralEngine(installer, neuralRepository = neuralRepo)
        engine.ensureInitialized()

        val memories = db.memoryDao().getMemoriesSnapshot(uid)
        val report = engine.updateWeightsBatch(memories)
        val insight = engine.generateMarkovInsight("sarah")

        val evolutionId = UUID.randomUUID().toString()
        val lossDelta = report.avgLossBefore - report.avgLossAfter
        val title = "Experience Replay Epoch #${report.epochsTotal}"
        val rationale = "Trained on ${report.samplesTrained} local memory samples in ${report.durationMs}ms. " +
            "Cross-entropy loss shifted from ${"%.3f".format(Locale.US, report.avgLossBefore)} to ${"%.3f".format(Locale.US, report.avgLossAfter)}."
        val diff = "+ Reinforced MoE router weights across ${memories.size} memories\n" +
            "+ Learned transition pattern: \"$insight\""

        val evolutionEntity = SkillEvolutionEntity(
            id = evolutionId,
            userId = uid,
            title = title,
            moduleName = "SarahNeuralMLP",
            rationale = rationale,
            proposedDiff = diff,
            status = "pending",
            syncedToCloud = false
        )
        db.skillDao().upsertEvolution(evolutionEntity)

        val notice = LearningNoticeEntity(
            userId = uid,
            title = "Sarah Learned Something New!",
            summary = "$rationale Hey, I also noticed: \"$insight\"",
            metricDelta = "Loss ${if (lossDelta >= 0f) "-" else "+"}${"%.3f".format(Locale.US, kotlin.math.abs(lossDelta))}"
        )
        db.opsDao().insertNotice(notice)

        val now = System.currentTimeMillis()
        val hash = SarahCryptoManager.computeChainedAuditHash(
            prevHash = settings.lastAuditHash,
            action = "BACKGROUND_EVOLUTION",
            pipeline = "LOCAL",
            detail = rationale,
            timestampMs = now
        )
        prefs.updateLastAuditHash(hash)
        val auditEntity = AuditLogEntity(
            userId = uid,
            action = "BACKGROUND_EVOLUTION",
            pipeline = "LOCAL",
            detail = rationale,
            status = "SUCCESS",
            latencyMs = report.durationMs,
            integrityHash = hash,
            syncedToCloud = false,
            createdAtMs = now
        )
        db.opsDao().insertAuditLog(auditEntity)

        runCatching {
            val cloud = SarahCloudRepository(applicationContext)
            cloud.createEvolution(
                evolutionId = evolutionId,
                title = title,
                moduleName = "SarahNeuralMLP",
                rationale = rationale,
                proposedDiff = diff,
                status = "pending"
            )
            db.skillDao().updateEvolutionStatus(evolutionId, "pending", synced = true)
            cloud.appendAuditLog(
                logId = auditEntity.id,
                action = auditEntity.action,
                pipeline = auditEntity.pipeline,
                detail = auditEntity.detail,
                status = auditEntity.status,
                latencyMs = auditEntity.latencyMs,
                integrityHash = auditEntity.integrityHash
            )
            db.opsDao().markAuditSynced(auditEntity.id)
        }

        postLearningNotification(title, notice.summary)
        return Result.success()
    }

    private fun postLearningNotification(title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Sarah Learning & Evolution",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications when Sarah consolidates skills or learns from background tasks."
            }
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }

        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

        if (canNotify) {
            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Sarah AI: $title")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(applicationContext).notify(
                (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
                notification
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "sarah_learning_channel"
        private const val PERIODIC_WORK_NAME = "sarah_periodic_evolution"

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SarahEvolutionWorker>(6, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun runImmediate(context: Context) {
            val request = OneTimeWorkRequestBuilder<SarahEvolutionWorker>().build()
            WorkManager.getInstance(context.applicationContext).enqueue(request)
        }
    }
}
