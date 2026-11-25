package com.example.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahNeuralEngine
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import com.example.core.security.SarahPreferences
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import com.example.integrations.GitHubMonitorService
import com.example.integrations.GitHubProjectActivityService
import com.example.integrations.GitHubService
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager worker that periodically polls watched GitHub repositories
 * and streams new Issue & Pull Request summaries directly into the Sarah Terminal history.
 */
class GitHubMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = SarahPreferences(applicationContext)
        val settings = prefs.settingsFlow.first()
        NetworkGate.shared.setLocalOnly(settings.localOnlyMode)
        if (!settings.githubMonitorEnabled ||
            settings.localOnlyMode ||
            !settings.allowGithubAccess ||
            settings.watchedGithubRepos.isEmpty() ||
            !NetworkGate.shared.checkAllowed(NetworkFeature.GITHUB)
        ) {
            return Result.success()
        }

        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: "local_sarah_user"
        val db = SarahDatabase.getInstance(applicationContext)
        val installer = SarahModelInstaller(applicationContext)
        val neuralRepo = NeuralStateRepository(db.neuralStateDao())
        val neuralEngine = SarahNeuralEngine(installer, neuralRepository = neuralRepo)
        neuralEngine.ensureInitialized()

        val gitHubService = GitHubService()
        val activityService = GitHubProjectActivityService(gitHubService)
        val monitorService = GitHubMonitorService(
            context = applicationContext,
            db = db,
            prefs = prefs,
            activityService = activityService,
            neuralEngine = neuralEngine
        )

        val pollResult = monitorService.pollAllWatchedRepositories(
            userId = uid,
            emitToTerminalOnSuccess = true,
            onlyEmitWhenChanged = true
        )

        return if (pollResult.isSuccess) Result.success() else Result.retry()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "sarah_github_repo_monitor"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<GitHubMonitorWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
