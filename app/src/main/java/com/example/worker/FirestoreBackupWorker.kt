package com.example.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahNeuralEngine
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import com.example.core.security.SarahCryptoManager
import com.example.core.security.SarahPreferences
import com.example.data.cloud.SarahCloudRepository
import com.example.data.local.AuditLogEntity
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import com.example.data.sync.ConflictResolutionStrategy
import com.example.data.sync.DataSyncManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Automated WorkManager job that periodically backs up local Sarah-Neural memory state,
 * learned KG/Markov associations, Hebbian nodes, activation traces, and CRC-32 weight matrices
 * to Firebase Firestore when network connectivity is available.
 */
class FirestoreBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = SarahPreferences(applicationContext)
        val localOnly = prefs.settingsFlow.first().localOnlyMode
        NetworkGate.shared.setLocalOnly(localOnly)
        if (localOnly || !NetworkGate.shared.checkAllowed(NetworkFeature.FIRESTORE)) {
            return Result.success()
        }
        val user = Firebase.auth.currentUser ?: return Result.success()
        val uid = user.uid

        val db = SarahDatabase.getInstance(applicationContext)
        val installer = SarahModelInstaller(applicationContext)
        val neuralRepo = NeuralStateRepository(db.neuralStateDao())
        val engine = SarahNeuralEngine(installer, neuralRepository = neuralRepo)
        engine.ensureInitialized()

        val cloud = SarahCloudRepository(applicationContext)
        val syncManager = DataSyncManager(
            db = db,
            cloud = cloud,
            installer = installer,
            encodeVector64Csv = { txt -> engine.compressTo64Csv(engine.encode(txt)) },
            onWeightsUpdatedFromCloud = { engine.ensureInitialized() },
            exportAssociations = { engine.exportLearnedAssociations() },
            importAssociations = { triples, ngrams -> engine.importLearnedAssociations(triples, ngrams) }
        )

        val startMs = System.currentTimeMillis()
        val summary = syncManager.syncAll(uid, ConflictResolutionStrategy.FEDERATED_AVG)
        val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

        if (summary.totalSyncedCount > 0 || summary.errors.isNotEmpty()) {
            val prefs = SarahPreferences(applicationContext)
            val settings = prefs.settingsFlow.first()
            val detail = "CloudBackup (${summary.strategy.name}): total=${summary.totalSyncedCount}, " +
                "assoc=${summary.associationsPushed}/${summary.associationsPulled}, " +
                "hebbian=${summary.hebbianNodesPushed}/${summary.hebbianNodesPulled}/${summary.hebbianNodesMerged}, " +
                "err=${summary.errors.size}"
            val hash = SarahCryptoManager.computeChainedAuditHash(
                prevHash = settings.lastAuditHash,
                action = "BACKGROUND_FIRESTORE_BACKUP",
                pipeline = "OPS",
                detail = detail,
                timestampMs = startMs
            )
            prefs.updateLastAuditHash(hash)
            val entry = AuditLogEntity(
                userId = uid,
                action = "BACKGROUND_FIRESTORE_BACKUP",
                pipeline = "OPS",
                detail = detail,
                status = if (summary.errors.isEmpty()) "SUCCESS" else "WARNING",
                latencyMs = durationMs,
                integrityHash = hash,
                syncedToCloud = false,
                createdAtMs = startMs
            )
            db.opsDao().insertAuditLog(entry)
            runCatching {
                cloud.appendAuditLog(
                    logId = entry.id,
                    action = entry.action,
                    pipeline = entry.pipeline,
                    detail = entry.detail,
                    status = entry.status,
                    latencyMs = entry.latencyMs,
                    integrityHash = entry.integrityHash
                )
                db.opsDao().markAuditSynced(entry.id)
            }
        }

        return if (summary.errors.isNotEmpty() && runAttemptCount < 2) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "sarah_periodic_firestore_backup"

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<FirestoreBackupWorker>(6, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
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
            val request = OneTimeWorkRequestBuilder<FirestoreBackupWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context.applicationContext).enqueue(request)
        }
    }
}
