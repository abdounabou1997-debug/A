package com.example.integrations

import androidx.compose.runtime.Immutable
import com.example.ai.CognitiveExpert
import com.example.ai.SarahNeuralEngine
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.Locale

enum class GitHubActivityCategory(val label: String) {
    ALL("All"),
    COMMITS("Commits"),
    PULL_REQUESTS("PRs"),
    ISSUES("Issues"),
    CI_STATUS("Status/CI")
}

enum class GitHubCiHealth(val badge: String) {
    PASSING("PASSING"),
    FAILING("FAILING"),
    RUNNING("RUNNING"),
    UNKNOWN("NO CI")
}

@Immutable
data class GitHubActivityItem(
    val id: String,
    val category: GitHubActivityCategory,
    val repoFullName: String,
    val badge: String,
    val title: String,
    val detail: String,
    val actor: String,
    val timestampIso: String,
    val statusTag: String? = null,
    val htmlUrl: String = ""
)

@Immutable
data class RepoStatusUpdate(
    val repoFullName: String,
    val defaultBranch: String,
    val stars: Int,
    val language: String?,
    val ciHealth: GitHubCiHealth,
    val ciSummary: String,
    val latestCommitSha: String? = null,
    val latestCommitMessage: String? = null,
    val latestCommitAuthor: String? = null,
    val openIssuesCount: Int = 0,
    val openPrsCount: Int = 0,
    val updatedAtIso: String = ""
)

@Immutable
data class GitHubWorkspaceActivitySnapshot(
    val authenticatedLogin: String? = null,
    val scopeLabel: String = "Workspace",
    val repoStatuses: List<RepoStatusUpdate> = emptyList(),
    val activities: List<GitHubActivityItem> = emptyList(),
    val summaryHeadline: String = "",
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val latencyMs: Long = 0L,
    val triplesLearned: Int = 0
)

/**
 * Fetches live repository activities (user/repo events, commits, PRs, issues, releases)
 * and real-time CI/branch status updates via [GitHubService] while respecting [NetworkGate].
 */
class GitHubWorkspaceActivityModule(
    private val gitHubService: GitHubService = GitHubService()
) {

    suspend fun fetchWorkspaceActivityFeed(
        token: String? = null,
        focusRepo: GitHubRepoDto? = null,
        watchedRepoSlugs: List<String> = emptyList(),
        neuralEngine: SarahNeuralEngine? = null
    ): Result<GitHubWorkspaceActivitySnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val startMs = System.currentTimeMillis()
            if (!NetworkGate.shared.checkAllowed(NetworkFeature.GITHUB)) {
                throw IllegalStateException("GitHub activity blocked: Local-Only Privacy Mode is active (0 bytes sent).")
            }

            val cleanToken = token?.trim()?.ifBlank { null }
            val normalizedWatched = watchedRepoSlugs
                .mapNotNull(::parseSlug)
                .distinctBy { it.lowercase(Locale.US) }

            if (focusRepo != null) {
                val (owner, repo) = parseSlugPair(focusRepo.fullName)
                    ?: throw IllegalArgumentException("Invalid repository slug '${focusRepo.fullName}'.")
                val repoBundle = fetchSingleRepoBundle(
                    owner = owner,
                    repo = repo,
                    seedRepo = focusRepo,
                    token = cleanToken
                )
                val activities = dedupeAndSortActivities(repoBundle.activities)
                val triplesLearned = learnFromSnapshot(
                    repoStatuses = listOf(repoBundle.status),
                    activities = activities,
                    neuralEngine = neuralEngine
                )
                val headline = buildHeadline(
                    scope = focusRepo.fullName,
                    statuses = listOf(repoBundle.status),
                    activities = activities
                )
                return@runCatching GitHubWorkspaceActivitySnapshot(
                    authenticatedLogin = null,
                    scopeLabel = focusRepo.fullName,
                    repoStatuses = listOf(repoBundle.status),
                    activities = activities,
                    summaryHeadline = headline,
                    fetchedAtMs = System.currentTimeMillis(),
                    latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                    triplesLearned = triplesLearned
                )
            }

            if (cleanToken != null) {
                val user = gitHubService.verifyToken(cleanToken).getOrThrow()
                val (userEventsRes, userReposRes) = coroutineScope {
                    val eventsDef = async { gitHubService.listUserEvents(user.login, perPage = 25, token = cleanToken) }
                    val reposDef = async { gitHubService.listMyRepos(cleanToken) }
                    eventsDef.await() to reposDef.await()
                }
                val userEvents = userEventsRes.getOrDefault(emptyList())
                val myRepos = userReposRes.getOrDefault(emptyList())

                val candidateSlugs = buildList {
                    addAll(normalizedWatched)
                    userEvents.mapNotNull { it.repo?.name?.let(::parseSlug) }.forEach(::add)
                    myRepos.mapNotNull { it.fullName.let(::parseSlug) }.forEach(::add)
                }.distinctBy { it.lowercase(Locale.US) }.take(3)

                val repoLookup = myRepos.associateBy { it.fullName.lowercase(Locale.US) }
                val bundles = coroutineScope {
                    candidateSlugs.map { slug ->
                        async {
                            val (o, r) = parseSlugPair(slug) ?: return@async null
                            runCatching {
                                fetchSingleRepoBundle(
                                    owner = o,
                                    repo = r,
                                    seedRepo = repoLookup[slug.lowercase(Locale.US)],
                                    token = cleanToken
                                )
                            }.getOrNull()
                        }
                    }.awaitAll().filterNotNull()
                }

                val mappedEvents = userEvents.mapNotNull(::mapEventToActivityItem)
                val allActivities = dedupeAndSortActivities(mappedEvents + bundles.flatMap { it.activities })
                val statuses = bundles.map { it.status }
                val triplesLearned = learnFromSnapshot(statuses, allActivities, neuralEngine)
                val scope = "@${user.login} • ${statuses.size} repos"
                return@runCatching GitHubWorkspaceActivitySnapshot(
                    authenticatedLogin = user.login,
                    scopeLabel = scope,
                    repoStatuses = statuses,
                    activities = allActivities,
                    summaryHeadline = buildHeadline(scope, statuses, allActivities),
                    fetchedAtMs = System.currentTimeMillis(),
                    latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                    triplesLearned = triplesLearned
                )
            }

            if (normalizedWatched.isNotEmpty()) {
                val bundles = coroutineScope {
                    normalizedWatched.take(3).map { slug ->
                        async {
                            val (o, r) = parseSlugPair(slug) ?: return@async null
                            runCatching {
                                fetchSingleRepoBundle(owner = o, repo = r, seedRepo = null, token = null)
                            }.getOrNull()
                        }
                    }.awaitAll().filterNotNull()
                }
                val statuses = bundles.map { it.status }
                val activities = dedupeAndSortActivities(bundles.flatMap { it.activities })
                val triplesLearned = learnFromSnapshot(statuses, activities, neuralEngine)
                val scope = "${statuses.size} watched repos"
                return@runCatching GitHubWorkspaceActivitySnapshot(
                    authenticatedLogin = null,
                    scopeLabel = scope,
                    repoStatuses = statuses,
                    activities = activities,
                    summaryHeadline = buildHeadline(scope, statuses, activities),
                    fetchedAtMs = System.currentTimeMillis(),
                    latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                    triplesLearned = triplesLearned
                )
            }

            GitHubWorkspaceActivitySnapshot(
                authenticatedLogin = null,
                scopeLabel = "Not linked",
                repoStatuses = emptyList(),
                activities = emptyList(),
                summaryHeadline = "Add a GitHub PAT or search/open an owner/repo slug to stream live repository activity and CI status.",
                fetchedAtMs = System.currentTimeMillis(),
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                triplesLearned = 0
            )
        }
    }

    private data class RepoActivityBundle(
        val status: RepoStatusUpdate,
        val activities: List<GitHubActivityItem>
    )

    private suspend fun fetchSingleRepoBundle(
        owner: String,
        repo: String,
        seedRepo: GitHubRepoDto?,
        token: String?
    ): RepoActivityBundle = coroutineScope {
        val metaDef = async {
            seedRepo ?: gitHubService.getRepoMetadata(owner, repo, token).getOrNull()
        }
        val eventsDef = async {
            gitHubService.listRepoEvents(owner, repo, perPage = 16, token = token).getOrDefault(emptyList())
        }
        val commitsDef = async {
            gitHubService.listCommits(owner, repo, perPage = 6, token = token).getOrDefault(emptyList())
        }
        val workflowsDef = async {
            gitHubService.listWorkflowRuns(owner, repo, perPage = 5, token = token).getOrDefault(emptyList())
        }
        val issuesDef = async {
            gitHubService.listIssues(owner, repo, state = "open", perPage = 10, token = token).getOrDefault(emptyList())
        }
        val prsDef = async {
            gitHubService.listPullRequests(owner, repo, state = "open", perPage = 10, token = token).getOrDefault(emptyList())
        }

        val repoMeta = metaDef.await()
        val branch = repoMeta?.defaultBranch?.ifBlank { "main" } ?: "main"
        val combinedStatus = gitHubService.getCombinedCommitStatus(owner, repo, branch, token).getOrNull()
        val events = eventsDef.await()
        val commits = commitsDef.await()
        val workflows = workflowsDef.await()
        val issues = issuesDef.await()
        val prs = prsDef.await()

        val fullName = repoMeta?.fullName?.ifBlank { "$owner/$repo" } ?: "$owner/$repo"
        val latestCommit = commits.firstOrNull()
        val (ciHealth, ciSummary) = resolveRepoCiHealth(workflows, combinedStatus)

        val statusUpdate = RepoStatusUpdate(
            repoFullName = fullName,
            defaultBranch = branch,
            stars = repoMeta?.stars ?: 0,
            language = repoMeta?.language,
            ciHealth = ciHealth,
            ciSummary = ciSummary,
            latestCommitSha = latestCommit?.sha?.take(7),
            latestCommitMessage = latestCommit?.commit?.message?.lineSequence()?.firstOrNull()?.trim(),
            latestCommitAuthor = latestCommit?.author?.login
                ?: latestCommit?.commit?.author?.name?.takeIf { it.isNotBlank() },
            openIssuesCount = issues.size,
            openPrsCount = prs.size,
            updatedAtIso = workflows.firstOrNull()?.updatedAt
                ?: latestCommit?.commit?.author?.date
                ?: events.firstOrNull()?.createdAt
                ?: ""
        )

        val eventItems = events.mapNotNull(::mapEventToActivityItem)
        val commitItems = commits.take(5).map { commit ->
            val shortSha = commit.sha.take(7).ifBlank { "commit" }
            val headline = commit.commit?.message?.lineSequence()?.firstOrNull()?.trim().orEmpty()
                .ifBlank { "Commit $shortSha" }
            val actor = commit.author?.login?.takeIf { it.isNotBlank() }
                ?: commit.commit?.author?.name?.takeIf { it.isNotBlank() }
                ?: owner
            GitHubActivityItem(
                id = "commit_${fullName}_$shortSha",
                category = GitHubActivityCategory.COMMITS,
                repoFullName = fullName,
                badge = "COMMIT",
                title = headline,
                detail = "$shortSha on $branch",
                actor = "@$actor",
                timestampIso = commit.commit?.author?.date.orEmpty(),
                statusTag = shortSha,
                htmlUrl = commit.htmlUrl
            )
        }
        val workflowItems = workflows.take(4).map { run ->
            val resolvedConclusion = when {
                run.status.equals("in_progress", true) || run.status.equals("queued", true) -> "running"
                !run.conclusion.isNullOrBlank() -> run.conclusion.lowercase(Locale.US)
                else -> run.status.lowercase(Locale.US)
            }
            val badge = when (resolvedConclusion) {
                "success" -> "CI PASS"
                "failure", "timed_out", "action_required" -> "CI FAIL"
                "running", "in_progress", "queued" -> "CI RUN"
                else -> "CI"
            }
            GitHubActivityItem(
                id = "wf_${fullName}_${run.id}",
                category = GitHubActivityCategory.CI_STATUS,
                repoFullName = fullName,
                badge = badge,
                title = run.name.ifBlank { "Workflow #${run.id}" },
                detail = "${run.headBranch.ifBlank { branch }} • ${resolvedConclusion.uppercase(Locale.US)}",
                actor = "Actions",
                timestampIso = run.updatedAt,
                statusTag = resolvedConclusion,
                htmlUrl = run.htmlUrl
            )
        }
        val prItems = prs.take(3).map { pr ->
            val badge = if (pr.draft) "PR DRAFT" else "PR OPEN"
            val branchFlow = if (!pr.head?.ref.isNullOrBlank() && !pr.base?.ref.isNullOrBlank()) {
                "${pr.head?.ref} → ${pr.base?.ref}"
            } else {
                pr.state.uppercase(Locale.US)
            }
            GitHubActivityItem(
                id = "pr_${fullName}_${pr.number}",
                category = GitHubActivityCategory.PULL_REQUESTS,
                repoFullName = fullName,
                badge = badge,
                title = "#${pr.number} ${pr.title}",
                detail = branchFlow,
                actor = "@${pr.user?.login ?: "unknown"}",
                timestampIso = pr.updatedAt.ifBlank { pr.createdAt },
                statusTag = if (pr.draft) "draft" else pr.state,
                htmlUrl = pr.htmlUrl
            )
        }
        val issueItems = issues.take(3).map { issue ->
            val labelText = issue.labels.take(2).joinToString(", ") { it.name }
            GitHubActivityItem(
                id = "issue_${fullName}_${issue.number}",
                category = GitHubActivityCategory.ISSUES,
                repoFullName = fullName,
                badge = "ISSUE",
                title = "#${issue.number} ${issue.title}",
                detail = if (labelText.isNotBlank()) "Labels: $labelText" else "${issue.comments} comments",
                actor = "@${issue.user?.login ?: "unknown"}",
                timestampIso = issue.updatedAt.ifBlank { issue.createdAt },
                statusTag = issue.state,
                htmlUrl = issue.htmlUrl
            )
        }

        RepoActivityBundle(
            status = statusUpdate,
            activities = eventItems + workflowItems + commitItems + prItems + issueItems
        )
    }

    internal fun resolveRepoCiHealth(
        workflows: List<GitHubWorkflowRunDto>,
        combinedStatus: GitHubCombinedStatusDto?
    ): Pair<GitHubCiHealth, String> {
        val latestRun = workflows.firstOrNull()
        if (latestRun != null) {
            val statusLower = latestRun.status.lowercase(Locale.US)
            val conclusionLower = latestRun.conclusion?.lowercase(Locale.US).orEmpty()
            return when {
                statusLower == "in_progress" || statusLower == "queued" ->
                    GitHubCiHealth.RUNNING to "${latestRun.name.ifBlank { "Workflow" }} running on ${latestRun.headBranch}"
                conclusionLower == "success" ->
                    GitHubCiHealth.PASSING to "${latestRun.name.ifBlank { "Workflow" }} passing on ${latestRun.headBranch}"
                conclusionLower in setOf("failure", "timed_out", "action_required") ->
                    GitHubCiHealth.FAILING to "${latestRun.name.ifBlank { "Workflow" }} failed on ${latestRun.headBranch}"
                else ->
                    GitHubCiHealth.UNKNOWN to "${latestRun.name.ifBlank { "Workflow" }}: ${conclusionLower.ifBlank { statusLower }}"
            }
        }
        if (combinedStatus != null && combinedStatus.totalCount > 0) {
            return when (combinedStatus.state.lowercase(Locale.US)) {
                "success" -> GitHubCiHealth.PASSING to "${combinedStatus.totalCount} status check(s) passing"
                "failure", "error" -> GitHubCiHealth.FAILING to "${combinedStatus.totalCount} check(s) failing"
                "pending" -> GitHubCiHealth.RUNNING to "${combinedStatus.totalCount} check(s) pending"
                else -> GitHubCiHealth.UNKNOWN to "${combinedStatus.totalCount} status check(s)"
            }
        }
        return GitHubCiHealth.UNKNOWN to "No CI runs reported"
    }

    internal fun mapEventToActivityItem(event: GitHubEventDto): GitHubActivityItem? {
        val repoName = event.repo?.name?.takeIf { it.isNotBlank() } ?: return null
        val actor = "@${event.actor?.login?.ifBlank { "github" } ?: "github"}"
        val payload = event.payload
        val eventId = event.id.ifBlank { "${event.type}_${repoName}_${event.createdAt}" }

        return when (event.type) {
            "PushEvent" -> {
                val branch = payload?.ref?.removePrefix("refs/heads/")?.ifBlank { "main" } ?: "main"
                val commitCount = payload?.size?.takeIf { it > 0 } ?: payload?.commits?.size ?: 1
                val topCommitMsg = payload?.commits?.lastOrNull()?.message?.lineSequence()?.firstOrNull()?.trim()
                val title = topCommitMsg?.takeIf { it.isNotBlank() }
                    ?: "Pushed $commitCount commit(s) to $branch"
                GitHubActivityItem(
                    id = "ev_$eventId",
                    category = GitHubActivityCategory.COMMITS,
                    repoFullName = repoName,
                    badge = "PUSH",
                    title = title,
                    detail = "$commitCount commit(s) → $branch",
                    actor = actor,
                    timestampIso = event.createdAt,
                    statusTag = "push"
                )
            }
            "PullRequestEvent" -> {
                val pr = payload?.pullRequest
                val action = payload?.action?.lowercase(Locale.US) ?: "updated"
                val merged = pr?.mergedAt?.isNotBlank() == true || (action == "closed" && pr != null && pr.mergedAt != null)
                val badge = when {
                    merged -> "PR MERGED"
                    action == "opened" -> "PR OPENED"
                    else -> "PR ${action.uppercase(Locale.US)}"
                }
                val title = if (pr != null) "#${pr.number} ${pr.title}" else "Pull request $action"
                GitHubActivityItem(
                    id = "ev_$eventId",
                    category = GitHubActivityCategory.PULL_REQUESTS,
                    repoFullName = repoName,
                    badge = badge,
                    title = title,
                    detail = "Action: $action",
                    actor = actor,
                    timestampIso = event.createdAt,
                    statusTag = if (merged) "merged" else action,
                    htmlUrl = pr?.htmlUrl.orEmpty()
                )
            }
            "IssuesEvent" -> {
                val issue = payload?.issue
                val action = payload?.action?.lowercase(Locale.US) ?: "updated"
                GitHubActivityItem(
                    id = "ev_$eventId",
                    category = GitHubActivityCategory.ISSUES,
                    repoFullName = repoName,
                    badge = "ISSUE ${action.uppercase(Locale.US)}",
                    title = if (issue != null) "#${issue.number} ${issue.title}" else "Issue $action",
                    detail = "State: ${issue?.state ?: action}",
                    actor = actor,
                    timestampIso = event.createdAt,
                    statusTag = issue?.state ?: action,
                    htmlUrl = issue?.htmlUrl.orEmpty()
                )
            }
            "IssueCommentEvent" -> {
                val issue = payload?.issue
                GitHubActivityItem(
                    id = "ev_$eventId",
                    category = GitHubActivityCategory.ISSUES,
                    repoFullName = repoName,
                    badge = "COMMENT",
                    title = if (issue != null) "Comment on #${issue.number}: ${issue.title}" else "New issue comment",
                    detail = "Discussion update",
                    actor = actor,
                    timestampIso = event.createdAt,
                    statusTag = "comment",
                    htmlUrl = issue?.htmlUrl.orEmpty()
                )
            }
            "ReleaseEvent" -> {
                val release = payload?.release
                val tag = release?.tagName?.ifBlank { "release" } ?: "release"
                GitHubActivityItem(
                    id = "ev_$eventId",
                    category = GitHubActivityCategory.CI_STATUS,
                    repoFullName = repoName,
                    badge = "RELEASE",
                    title = release?.name?.takeIf { it.isNotBlank() } ?: "Published $tag",
                    detail = "Tag $tag",
                    actor = actor,
                    timestampIso = event.createdAt,
                    statusTag = "release",
                    htmlUrl = release?.htmlUrl.orEmpty()
                )
            }
            "CreateEvent" -> {
                val refType = payload?.refType ?: "branch"
                val ref = payload?.ref?.takeIf { it.isNotBlank() } ?: "default"
                GitHubActivityItem(
                    id = "ev_$eventId",
                    category = GitHubActivityCategory.COMMITS,
                    repoFullName = repoName,
                    badge = "CREATE",
                    title = "Created $refType '$ref'",
                    detail = "$refType initialized",
                    actor = actor,
                    timestampIso = event.createdAt,
                    statusTag = "create"
                )
            }
            else -> null
        }
    }

    private fun dedupeAndSortActivities(items: List<GitHubActivityItem>): List<GitHubActivityItem> {
        return items
            .distinctBy { "${it.repoFullName}|${it.badge}|${it.title}".lowercase(Locale.US) }
            .sortedByDescending { it.timestampIso }
            .take(30)
    }

    private suspend fun learnFromSnapshot(
        repoStatuses: List<RepoStatusUpdate>,
        activities: List<GitHubActivityItem>,
        neuralEngine: SarahNeuralEngine?
    ): Int {
        if (neuralEngine == null || (repoStatuses.isEmpty() && activities.isEmpty())) return 0
        neuralEngine.ensureInitialized()
        val corpus = buildString {
            repoStatuses.take(3).forEach { st ->
                append("${st.repoFullName} status is ${st.ciHealth.badge} with ${st.openPrsCount} open PRs. ")
            }
            activities.take(3).forEach { act ->
                append("${act.repoFullName} ${act.badge}: ${act.title}. ")
            }
        }.trim()
        if (corpus.isBlank()) return 0
        val learned = neuralEngine.learnFromText(corpus, source = "github_activity")
        neuralEngine.triggerHebbianLearning(
            text = "github activity status ${corpus.take(260)}",
            expert = CognitiveExpert.CODING_GITHUB,
            reward = 0.82f
        )
        return learned
    }

    private fun buildHeadline(
        scope: String,
        statuses: List<RepoStatusUpdate>,
        activities: List<GitHubActivityItem>
    ): String {
        val passing = statuses.count { it.ciHealth == GitHubCiHealth.PASSING }
        val failing = statuses.count { it.ciHealth == GitHubCiHealth.FAILING }
        val healthBit = when {
            failing > 0 -> "$failing failing"
            passing > 0 -> "$passing passing"
            else -> "${statuses.size} tracked"
        }
        return "$scope • ${activities.size} activities • $healthBit"
    }

    private fun parseSlug(raw: String): String? {
        val clean = raw.trim().trim('/')
        val parts = clean.split('/').filter { it.isNotBlank() }
        return if (parts.size == 2) "${parts[0]}/${parts[1]}" else null
    }

    private fun parseSlugPair(raw: String): Pair<String, String>? {
        val clean = raw.trim().trim('/')
        val parts = clean.split('/').filter { it.isNotBlank() }
        return if (parts.size == 2) parts[0] to parts[1] else null
    }

    companion object {
        fun formatShortTimestamp(iso: String): String {
            if (iso.isBlank()) return "recent"
            return if (iso.length >= 16 && iso[10] == 'T') {
                "${iso.substring(5, 10)} ${iso.substring(11, 16)}"
            } else {
                iso.take(16)
            }
        }
    }
}
