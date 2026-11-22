package com.example.integrations

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.ai.SarahNeuralEngine
import com.example.core.security.SarahCryptoManager
import com.example.core.security.SarahPreferences
import com.example.data.local.AuditLogEntity
import com.example.data.local.SarahDatabase
import com.example.data.local.TerminalHistoryEntity
import com.example.worker.GitHubMonitorWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class GitHubMonitorPhase(val badge: String) {
    IDLE("IDLE"),
    MONITORING("ACTIVE"),
    POLLING("POLLING"),
    BLOCKED("BLOCKED"),
    ERROR("ERROR")
}

@Immutable
data class GitHubMonitoredRepoDigest(
    val fullName: String,
    val openIssuesCount: Int,
    val closedIssuesCount: Int,
    val recentIssues: List<GitHubIssueDto>,
    val openPrsCount: Int,
    val mergedPrsCount: Int,
    val draftPrsCount: Int,
    val closedUnmergedPrsCount: Int,
    val recentPullRequests: List<GitHubPullRequestDto>,
    val topContributors: List<GitHubContributorActivity>,
    val topLabels: List<Pair<String, Int>>,
    val targetBranches: List<String>,
    val cursorSignature: String,
    val hasNewActivity: Boolean,
    val newActivityNote: String,
    val triplesLearned: Int,
    val fetchedAtMs: Long,
    val latencyMs: Long,
    val error: String? = null,
    val terminalSummary: String
)

data class GitHubMonitorPollBatch(
    val polledRepos: List<String>,
    val digests: List<GitHubMonitoredRepoDigest>,
    val changedRepoCount: Int,
    val combinedTerminalSummary: String,
    val errors: List<String>,
    val latencyMs: Long
)

data class GitHubMonitorSnapshot(
    val phase: GitHubMonitorPhase = GitHubMonitorPhase.IDLE,
    val isMonitoring: Boolean = false,
    val isPolling: Boolean = false,
    val intervalSeconds: Int = 300,
    val watchedRepos: List<String> = emptyList(),
    val digests: Map<String, GitHubMonitoredRepoDigest> = emptyMap(),
    val lastPollAtMs: Long = 0L,
    val totalPollsCompleted: Long = 0L,
    val lastSummaryHeadline: String = "No repositories monitored yet. Add owner/repo or run `github monitor add <owner/repo>`.",
    val lastError: String? = null
)

/**
 * Automated service that monitors GitHub repositories via [GitHubProjectActivityService],
 * detects new issue & pull request deltas across polls, feeds key facts into [SarahNeuralEngine],
 * and delivers structured digests directly inside the Sarah Terminal interface.
 */
class GitHubMonitorService(
    private val context: Context,
    private val db: SarahDatabase,
    private val prefs: SarahPreferences,
    private val activityService: GitHubProjectActivityService,
    private val neuralEngine: SarahNeuralEngine? = null
) {
    private val _state = MutableStateFlow(GitHubMonitorSnapshot())
    val state: StateFlow<GitHubMonitorSnapshot> = _state.asStateFlow()

    private var monitorLoopJob: Job? = null

    suspend fun syncFromPreferences() {
        val settings = prefs.settingsFlow.first()
        _state.update { cur ->
            val nextPhase = when {
                settings.localOnlyMode || !settings.allowGithubAccess -> GitHubMonitorPhase.BLOCKED
                monitorLoopJob?.isActive == true -> GitHubMonitorPhase.MONITORING
                settings.githubMonitorEnabled -> GitHubMonitorPhase.MONITORING
                else -> GitHubMonitorPhase.IDLE
            }
            cur.copy(
                phase = nextPhase,
                isMonitoring = monitorLoopJob?.isActive == true || settings.githubMonitorEnabled,
                intervalSeconds = settings.githubMonitorIntervalSec,
                watchedRepos = settings.watchedGithubRepos,
                lastSummaryHeadline = if (cur.digests.isNotEmpty()) {
                    cur.lastSummaryHeadline
                } else if (settings.watchedGithubRepos.isEmpty()) {
                    "Watchlist empty • run `github monitor add owner/repo` or tap Watch"
                } else {
                    "Watching ${settings.watchedGithubRepos.size} repo(s): ${settings.watchedGithubRepos.joinToString(", ")}"
                }
            )
        }
    }

    suspend fun watchRepository(
        rawRepo: String,
        userId: String = "local",
        fetchImmediately: Boolean = true
    ): Result<GitHubMonitoredRepoDigest?> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = parseOwnerRepo(rawRepo)
                ?: throw IllegalArgumentException("Expected `<owner/repo>` format (e.g., `square/retrofit`).")
            val fullName = "${normalized.first}/${normalized.second}"
            val updatedList = prefs.addWatchedGithubRepo(fullName)
            _state.update { cur ->
                cur.copy(
                    watchedRepos = updatedList,
                    lastSummaryHeadline = "Added `$fullName` (${updatedList.size} monitored)",
                    lastError = null
                )
            }

            if (!fetchImmediately) return@runCatching null

            val settings = prefs.settingsFlow.first()
            if (settings.localOnlyMode) {
                throw IllegalStateException("Watchlist saved, but Local-Only Privacy Mode blocks GitHub network sync.")
            }
            if (!settings.allowGithubAccess) {
                throw IllegalStateException("Watchlist saved, but GitHub access is disabled in Security Policy.")
            }

            val token = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat).ifBlank { null }
            val digest = summarizeRepositoryActivity(
                owner = normalized.first,
                repo = normalized.second,
                token = token,
                recordCursor = true
            ).getOrThrow()

            recordMonitorAudit(
                userId = userId,
                action = "GITHUB_MONITOR_WATCH",
                detail = "Added $fullName • open issues=${digest.openIssuesCount}, open PRs=${digest.openPrsCount}",
                status = "SUCCESS",
                latencyMs = digest.latencyMs
            )
            digest
        }
    }

    suspend fun unwatchRepository(rawRepo: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = parseOwnerRepo(rawRepo)
            val target = normalized?.let { "${it.first}/${it.second}" } ?: rawRepo.trim()
            val updatedList = prefs.removeWatchedGithubRepo(target)
            _state.update { cur ->
                val remainingDigests = cur.digests.filterKeys { !it.equals(target, ignoreCase = true) }
                cur.copy(
                    watchedRepos = updatedList,
                    digests = remainingDigests,
                    lastSummaryHeadline = if (updatedList.isEmpty()) {
                        "Removed `$target`. Watchlist is now empty."
                    } else {
                        "Removed `$target` • ${updatedList.size} repo(s) remaining"
                    },
                    lastError = null
                )
            }
            updatedList
        }
    }

    /**
     * Concurrently fetches recent issues and pull requests for [owner]/[repo], evaluates delta status
     * against the last persisted poll cursor, and returns a terminal-ready summary digest.
     */
    suspend fun summarizeRepositoryActivity(
        owner: String,
        repo: String,
        token: String? = null,
        recordCursor: Boolean = true
    ): Result<GitHubMonitoredRepoDigest> = withContext(Dispatchers.IO) {
        runCatching {
            val startMs = System.currentTimeMillis()
            val cleanOwner = owner.trim()
            val cleanRepo = repo.trim()
            require(cleanOwner.isNotBlank() && cleanRepo.isNotBlank()) {
                "Repository owner and name must not be blank."
            }
            val fullName = "$cleanOwner/$cleanRepo"

            val (issuesRes, prRes) = coroutineScope {
                val issuesDeferred = async {
                    activityService.listRepositoryIssues(
                        owner = cleanOwner,
                        repo = cleanRepo,
                        state = "all",
                        token = token,
                        neuralEngine = neuralEngine
                    )
                }
                val prsDeferred = async {
                    activityService.summarizePullRequestActivity(
                        owner = cleanOwner,
                        repo = cleanRepo,
                        state = "all",
                        token = token,
                        neuralEngine = neuralEngine
                    )
                }
                issuesDeferred.await() to prsDeferred.await()
            }

            val issuesReport = issuesRes.getOrThrow()
            val prSummary = prRes.getOrThrow()
            val cursor = computeCursorSignature(issuesReport.issues, prSummary.pullRequests)
            val prevCursor = prefs.settingsFlow.first().githubMonitorLastCursors[fullName]
            val hasNewActivity = prevCursor == null || prevCursor != cursor
            val newActivityNote = when {
                prevCursor == null -> "NEW BASELINE CAPTURED"
                prevCursor != cursor -> "NEW ACTIVITY DETECTED"
                else -> "NO NEW CHANGES SINCE LAST POLL"
            }

            if (recordCursor) {
                prefs.updateGithubMonitorCursor(fullName, cursor)
            }

            val now = System.currentTimeMillis()
            val latencyMs = (now - startMs).coerceAtLeast(1L)
            val digest = GitHubMonitoredRepoDigest(
                fullName = fullName,
                openIssuesCount = issuesReport.openCount,
                closedIssuesCount = issuesReport.closedCount,
                recentIssues = issuesReport.issues.take(5),
                openPrsCount = prSummary.openCount,
                mergedPrsCount = prSummary.mergedCount,
                draftPrsCount = prSummary.draftCount,
                closedUnmergedPrsCount = prSummary.closedUnmergedCount,
                recentPullRequests = prSummary.pullRequests.take(5),
                topContributors = prSummary.topContributors,
                topLabels = issuesReport.topLabels,
                targetBranches = prSummary.targetBranches,
                cursorSignature = cursor,
                hasNewActivity = hasNewActivity,
                newActivityNote = newActivityNote,
                triplesLearned = issuesReport.triplesLearned + prSummary.triplesLearned,
                fetchedAtMs = now,
                latencyMs = latencyMs,
                terminalSummary = ""
            )
            val formatted = formatDigestForTerminal(digest)
            val finalDigest = digest.copy(terminalSummary = formatted)

            _state.update { cur ->
                cur.copy(
                    digests = cur.digests + (fullName to finalDigest),
                    lastSummaryHeadline = "$fullName: ${finalDigest.openIssuesCount} open issues • ${finalDigest.openPrsCount} open / ${finalDigest.mergedPrsCount} merged PRs",
                    lastError = null
                )
            }
            finalDigest
        }
    }

    /**
     * Polls all watched repositories and builds a unified Issues & Pull Requests terminal digest.
     * Optionally inserts a [TerminalHistoryEntity] record into Room so live updates appear in the Terminal.
     */
    suspend fun pollAllWatchedRepositories(
        userId: String,
        emitToTerminalOnSuccess: Boolean = false,
        onlyEmitWhenChanged: Boolean = false
    ): Result<GitHubMonitorPollBatch> = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val settings = prefs.settingsFlow.first()
        if (settings.localOnlyMode) {
            val msg = "DENIED: Local-Only Privacy Mode blocks GitHub repository monitoring."
            _state.update { it.copy(phase = GitHubMonitorPhase.BLOCKED, isPolling = false, lastError = msg) }
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (!settings.allowGithubAccess) {
            val msg = "DENIED: GitHub access is disabled in Admin Ops Security Policy."
            _state.update { it.copy(phase = GitHubMonitorPhase.BLOCKED, isPolling = false, lastError = msg) }
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val repos = settings.watchedGithubRepos
        if (repos.isEmpty()) {
            val emptyBatch = GitHubMonitorPollBatch(
                polledRepos = emptyList(),
                digests = emptyList(),
                changedRepoCount = 0,
                combinedTerminalSummary = "GitHub Monitor: Watchlist is empty. Run `github monitor add <owner/repo>` or `github monitor summary <owner/repo>`.",
                errors = emptyList(),
                latencyMs = 1L
            )
            _state.update { cur ->
                cur.copy(
                    watchedRepos = emptyList(),
                    isPolling = false,
                    lastSummaryHeadline = "Watchlist empty • add owner/repo to begin monitoring"
                )
            }
            return@withContext Result.success(emptyBatch)
        }

        _state.update {
            it.copy(
                phase = GitHubMonitorPhase.POLLING,
                isPolling = true,
                watchedRepos = repos,
                lastError = null
            )
        }

        val token = SarahCryptoManager.decryptSecret(settings.encryptedGithubPat).ifBlank { null }
        val digests = mutableListOf<GitHubMonitoredRepoDigest>()
        val errors = mutableListOf<String>()

        for (fullName in repos) {
            val parsed = parseOwnerRepo(fullName) ?: continue
            summarizeRepositoryActivity(
                owner = parsed.first,
                repo = parsed.second,
                token = token,
                recordCursor = true
            ).fold(
                onSuccess = { digests.add(it) },
                onFailure = { err ->
                    errors.add("$fullName: ${err.localizedMessage ?: "Fetch failed"}")
                }
            )
        }

        val changedCount = digests.count { it.hasNewActivity }
        val totalLatency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val combinedText = formatPollBatchForTerminal(digests, errors, totalLatency)
        val batch = GitHubMonitorPollBatch(
            polledRepos = repos,
            digests = digests,
            changedRepoCount = changedCount,
            combinedTerminalSummary = combinedText,
            errors = errors,
            latencyMs = totalLatency
        )

        val now = System.currentTimeMillis()
        _state.update { cur ->
            val mergedMap = cur.digests.toMutableMap().apply {
                digests.forEach { put(it.fullName, it) }
            }
            val headline = if (digests.isNotEmpty()) {
                val totalOpenIssues = digests.sumOf { it.openIssuesCount }
                val totalOpenPrs = digests.sumOf { it.openPrsCount }
                val totalMergedPrs = digests.sumOf { it.mergedPrsCount }
                "Polled ${digests.size} repo(s): $totalOpenIssues open issues • $totalOpenPrs open / $totalMergedPrs merged PRs"
            } else {
                errors.firstOrNull() ?: "Poll failed"
            }
            cur.copy(
                phase = when {
                    errors.isNotEmpty() && digests.isEmpty() -> GitHubMonitorPhase.ERROR
                    cur.isMonitoring -> GitHubMonitorPhase.MONITORING
                    else -> GitHubMonitorPhase.IDLE
                },
                isPolling = false,
                watchedRepos = repos,
                digests = mergedMap,
                lastPollAtMs = now,
                totalPollsCompleted = cur.totalPollsCompleted + 1L,
                lastSummaryHeadline = headline,
                lastError = errors.firstOrNull()
            )
        }

        val shouldEmit = emitToTerminalOnSuccess &&
            digests.isNotEmpty() &&
            (!onlyEmitWhenChanged || changedCount > 0)

        if (shouldEmit) {
            db.terminalDao().insertEntry(
                TerminalHistoryEntity(
                    userId = userId,
                    command = "github monitor poll [auto]",
                    output = combinedText,
                    exitCode = if (errors.isEmpty()) 0 else 2,
                    durationMs = totalLatency
                )
            )
        }

        recordMonitorAudit(
            userId = userId,
            action = "GITHUB_MONITOR_POLL",
            detail = "Polled ${repos.size} repo(s) (${digests.size} ok, $changedCount updated, ${errors.size} err)",
            status = if (errors.isEmpty()) "SUCCESS" else "WARN",
            latencyMs = totalLatency
        )

        return@withContext Result.success(batch)
    }

    /**
     * Starts an in-app coroutine monitoring loop paired with background [GitHubMonitorWorker]
     * scheduling, emitting automatic summaries to the Sarah Terminal when repository activity changes.
     */
    fun startMonitoring(
        scope: CoroutineScope,
        userId: String,
        intervalSeconds: Int = _state.value.intervalSeconds
    ) {
        val safeInterval = intervalSeconds.coerceIn(30, 86400)
        monitorLoopJob?.cancel()
        _state.update { cur ->
            cur.copy(
                phase = GitHubMonitorPhase.MONITORING,
                isMonitoring = true,
                intervalSeconds = safeInterval,
                lastError = null,
                lastSummaryHeadline = if (cur.watchedRepos.isEmpty()) {
                    "Monitor ACTIVE (${safeInterval}s) • add owner/repo to track activity"
                } else {
                    "Monitor ACTIVE (${safeInterval}s) • tracking ${cur.watchedRepos.size} repo(s)"
                }
            )
        }
        monitorLoopJob = scope.launch {
            prefs.setGithubMonitorConfig(enabled = true, intervalSec = safeInterval)
            runCatching { GitHubMonitorWorker.schedulePeriodic(context) }
            val currentRepos = prefs.settingsFlow.first().watchedGithubRepos
            _state.update { cur ->
                if (!cur.isMonitoring) cur
                else cur.copy(
                    watchedRepos = currentRepos,
                    lastSummaryHeadline = if (currentRepos.isEmpty()) {
                        "Monitor ACTIVE (${safeInterval}s) • add owner/repo to track activity"
                    } else {
                        "Monitor ACTIVE (${safeInterval}s) • tracking ${currentRepos.size} repo(s)"
                    }
                )
            }

            while (isActive) {
                delay(safeInterval * 1000L)
                if (prefs.settingsFlow.first().watchedGithubRepos.isNotEmpty()) {
                    pollAllWatchedRepositories(
                        userId = userId,
                        emitToTerminalOnSuccess = true,
                        onlyEmitWhenChanged = true
                    )
                }
            }
        }
    }

    fun stopMonitoring(scope: CoroutineScope) {
        monitorLoopJob?.cancel()
        monitorLoopJob = null
        scope.launch {
            prefs.setGithubMonitorConfig(enabled = false)
            runCatching { GitHubMonitorWorker.cancelPeriodic(context) }
        }
        _state.update {
            it.copy(
                phase = GitHubMonitorPhase.IDLE,
                isMonitoring = false,
                isPolling = false,
                lastSummaryHeadline = "Monitor STOPPED (${it.watchedRepos.size} repo(s) in watchlist)"
            )
        }
    }

    suspend fun formatStatusForTerminal(): String {
        syncFromPreferences()
        val snap = _state.value
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        val lastPollStr = if (snap.lastPollAtMs > 0L) timeFmt.format(Date(snap.lastPollAtMs)) else "Never"
        return buildString {
            appendLine("Sarah GitHub Monitor Service [${snap.phase.badge}]:")
            appendLine("• Service State : ${if (snap.isMonitoring) "RUNNING (every ${snap.intervalSeconds}s)" else "IDLE (interval ${snap.intervalSeconds}s)"}")
            appendLine("• Last Poll     : $lastPollStr | Polls completed: ${snap.totalPollsCompleted}")
            if (snap.watchedRepos.isEmpty()) {
                appendLine("• Watchlist     : (none) — run `github monitor add <owner/repo>`")
            } else {
                appendLine("• Watchlist (${snap.watchedRepos.size}):")
                snap.watchedRepos.forEach { repo ->
                    val d = snap.digests[repo]
                    if (d != null) {
                        appendLine("  - $repo : ${d.openIssuesCount} open issues | ${d.openPrsCount} open PRs, ${d.mergedPrsCount} merged PRs [${d.newActivityNote}]")
                    } else {
                        appendLine("  - $repo : pending initial poll (run `github monitor poll`)")
                    }
                }
            }
            snap.lastError?.let { append("• Last Error    : $it") }
        }.trim()
    }

    private suspend fun recordMonitorAudit(
        userId: String,
        action: String,
        detail: String,
        status: String,
        latencyMs: Long
    ) {
        runCatching {
            val timestamp = System.currentTimeMillis()
            val prevHash = prefs.settingsFlow.first().lastAuditHash
            val nextHash = SarahCryptoManager.computeChainedAuditHash(
                prevHash = prevHash,
                action = action,
                pipeline = "GITHUB_MONITOR",
                detail = detail,
                timestampMs = timestamp
            )
            db.opsDao().insertAuditLog(
                AuditLogEntity(
                    userId = userId,
                    action = action,
                    pipeline = "GITHUB_MONITOR",
                    detail = detail,
                    status = status,
                    latencyMs = latencyMs,
                    integrityHash = nextHash,
                    createdAtMs = timestamp
                )
            )
            prefs.updateLastAuditHash(nextHash)
        }
    }

    companion object {
        fun parseOwnerRepo(raw: String): Pair<String, String>? {
            val normalized = SarahPreferences.normalizeOwnerRepo(raw) ?: return null
            val parts = normalized.split("/")
            return if (parts.size == 2) parts[0] to parts[1] else null
        }

        internal fun computeCursorSignature(
            issues: List<GitHubIssueDto>,
            prs: List<GitHubPullRequestDto>
        ): String {
            val topIssue = issues.maxByOrNull { it.updatedAt }
            val topPr = prs.maxByOrNull { it.updatedAt }
            return "i:${issues.size}:${topIssue?.number ?: 0}:${topIssue?.updatedAt.orEmpty()}|p:${prs.size}:${topPr?.number ?: 0}:${topPr?.updatedAt.orEmpty()}"
        }

        fun formatDigestForTerminal(digest: GitHubMonitoredRepoDigest): String = buildString {
            appendLine("╔══ GitHub Repo Monitor • ${digest.fullName} [${digest.newActivityNote}]")
            appendLine("║ Latency: ${digest.latencyMs}ms | KG Triples: +${digest.triplesLearned}")
            appendLine("║ ISSUES (${digest.openIssuesCount} open, ${digest.closedIssuesCount} closed):")
            if (digest.topLabels.isNotEmpty()) {
                appendLine("║   Labels: ${digest.topLabels.joinToString(", ") { "${it.first}(${it.second})" }}")
            }
            if (digest.recentIssues.isEmpty()) {
                appendLine("║   • No recent issues returned.")
            } else {
                digest.recentIssues.take(4).forEach { issue ->
                    val stateTag = issue.state.uppercase(Locale.US)
                    val author = issue.user?.login?.let { "@$it" } ?: "@unknown"
                    appendLine("║   • #${issue.number} [$stateTag] ${issue.title.take(72)} — $author (${issue.comments}c)")
                }
            }
            appendLine("║ PULL REQUESTS (${digest.openPrsCount} open, ${digest.draftPrsCount} draft, ${digest.mergedPrsCount} merged, ${digest.closedUnmergedPrsCount} closed):")
            if (digest.targetBranches.isNotEmpty()) {
                appendLine("║   Branches: ${digest.targetBranches.joinToString(", ")}")
            }
            if (digest.topContributors.isNotEmpty()) {
                val contribStr = digest.topContributors.take(3).joinToString(", ") {
                    "@${it.login}(${it.pullRequestCount} PRs/${it.mergedCount}m)"
                }
                appendLine("║   Contributors: $contribStr")
            }
            if (digest.recentPullRequests.isEmpty()) {
                append("╚   • No recent pull requests returned.")
            } else {
                digest.recentPullRequests.take(4).forEachIndexed { idx, pr ->
                    val statusTag = when {
                        !pr.mergedAt.isNullOrBlank() -> "MERGED"
                        pr.draft -> "DRAFT"
                        else -> pr.state.uppercase(Locale.US)
                    }
                    val author = pr.user?.login?.let { "@$it" } ?: "@unknown"
                    val branchFlow = if (!pr.head?.ref.isNullOrBlank() && !pr.base?.ref.isNullOrBlank()) {
                        " (${pr.head?.ref}→${pr.base?.ref})"
                    } else ""
                    val prefix = if (idx == digest.recentPullRequests.take(4).lastIndex) "╚" else "║"
                    appendLine("$prefix   • #${pr.number} [$statusTag] ${pr.title.take(64)}$branchFlow — $author")
                }
            }
        }.trim()

        fun formatPollBatchForTerminal(
            digests: List<GitHubMonitoredRepoDigest>,
            errors: List<String>,
            latencyMs: Long
        ): String = buildString {
            if (digests.isEmpty() && errors.isNotEmpty()) {
                appendLine("GitHub Monitor Poll Failed (${latencyMs}ms):")
                errors.forEach { appendLine("• $it") }
                return@buildString
            }
            val totalOpenIssues = digests.sumOf { it.openIssuesCount }
            val totalOpenPrs = digests.sumOf { it.openPrsCount }
            val totalMergedPrs = digests.sumOf { it.mergedPrsCount }
            appendLine("GitHub Monitor Digest — ${digests.size} repo(s) • $totalOpenIssues open issues • $totalOpenPrs open / $totalMergedPrs merged PRs (${latencyMs}ms)")
            digests.forEach { d ->
                appendLine()
                appendLine(d.terminalSummary.ifBlank { formatDigestForTerminal(d) })
            }
            if (errors.isNotEmpty()) {
                appendLine()
                appendLine("Warnings:")
                errors.forEach { appendLine("• $it") }
            }
        }.trim()
    }
}
