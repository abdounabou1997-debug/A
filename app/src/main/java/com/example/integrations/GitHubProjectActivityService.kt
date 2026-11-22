package com.example.integrations

import com.example.ai.CognitiveExpert
import com.example.ai.SarahNeuralEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class GitHubRepoSearchReport(
    val query: String,
    val repositories: List<GitHubRepoDto>,
    val summaryText: String,
    val latencyMs: Long
)

data class GitHubIssuesReport(
    val owner: String,
    val repo: String,
    val stateFilter: String,
    val issues: List<GitHubIssueDto>,
    val openCount: Int,
    val closedCount: Int,
    val topLabels: List<Pair<String, Int>>,
    val summaryText: String,
    val triplesLearned: Int,
    val latencyMs: Long
)

data class GitHubContributorActivity(
    val login: String,
    val pullRequestCount: Int,
    val mergedCount: Int
)

data class GitHubPullRequestActivitySummary(
    val owner: String,
    val repo: String,
    val stateFilter: String,
    val totalCount: Int,
    val openCount: Int,
    val mergedCount: Int,
    val closedUnmergedCount: Int,
    val draftCount: Int,
    val topContributors: List<GitHubContributorActivity>,
    val targetBranches: List<String>,
    val pullRequests: List<GitHubPullRequestDto>,
    val headline: String,
    val narrativeSummary: String,
    val triplesLearned: Int,
    val latencyMs: Long
)

/**
 * Service module integrating with the GitHub REST API v3 so Sarah can:
 * 1. Search repositories across GitHub (public or authenticated).
 * 2. List and triage repository issues with label analytics.
 * 3. Summarize pull request activity (open, merged, draft, closed, contributors, and branch flow).
 */
class GitHubProjectActivityService(
    private val gitHubService: GitHubService = GitHubService()
) {

    suspend fun searchRepositories(
        query: String,
        token: String? = null
    ): Result<GitHubRepoSearchReport> = withContext(Dispatchers.IO) {
        runCatching {
            val startMs = System.currentTimeMillis()
            val cleanQuery = query.trim()
            require(cleanQuery.isNotBlank()) { "Repository search query must not be blank." }

            val repos = gitHubService.searchRepos(cleanQuery, token).getOrThrow()
            val summary = if (repos.isEmpty()) {
                "No GitHub repositories matched `$cleanQuery`."
            } else {
                buildString {
                    appendLine("GitHub Repository Search for `$cleanQuery` (${repos.size} results):")
                    repos.take(8).forEach { r ->
                        val lang = r.language ?: "Multi"
                        val desc = r.description?.take(96)?.ifBlank { "No description" } ?: "No description"
                        appendLine("• ${r.fullName} ($lang, ★${r.stars}) — $desc")
                    }
                }.trim()
            }

            GitHubRepoSearchReport(
                query = cleanQuery,
                repositories = repos,
                summaryText = summary,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            )
        }
    }

    suspend fun listRepositoryIssues(
        owner: String,
        repo: String,
        state: String = "open",
        token: String? = null,
        neuralEngine: SarahNeuralEngine? = null
    ): Result<GitHubIssuesReport> = withContext(Dispatchers.IO) {
        runCatching {
            val startMs = System.currentTimeMillis()
            val cleanOwner = owner.trim()
            val cleanRepo = repo.trim()
            val cleanState = state.lowercase(Locale.US).takeIf { it in setOf("open", "closed", "all") } ?: "open"
            require(cleanOwner.isNotBlank() && cleanRepo.isNotBlank()) {
                "Repository owner and name are required to list issues."
            }

            val issues = gitHubService.listIssues(
                owner = cleanOwner,
                repo = cleanRepo,
                state = cleanState,
                perPage = 25,
                token = token
            ).getOrThrow()

            val openCount = issues.count { it.state.equals("open", ignoreCase = true) }
            val closedCount = issues.count { it.state.equals("closed", ignoreCase = true) }
            val topLabels = issues
                .flatMap { it.labels }
                .map { it.name.trim() }
                .filter { it.isNotBlank() }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(5)
                .map { it.key to it.value }

            val summaryText = buildString {
                appendLine("Issues for `$cleanOwner/$cleanRepo` (filter: $cleanState • ${issues.size} shown, $openCount open, $closedCount closed):")
                if (topLabels.isNotEmpty()) {
                    appendLine("Top labels: ${topLabels.joinToString(", ") { "${it.first} (${it.second})" }}")
                }
                if (issues.isEmpty()) {
                    append("No $cleanState issues found.")
                } else {
                    issues.take(8).forEach { issue ->
                        val author = issue.user?.login?.let { "@$it" } ?: "@unknown"
                        val labelsStr = if (issue.labels.isNotEmpty()) {
                            " [${issue.labels.take(2).joinToString(", ") { it.name }}]"
                        } else ""
                        appendLine("• #${issue.number} (${issue.state}) ${issue.title}$labelsStr — $author (${issue.comments} comments)")
                    }
                }
            }.trim()

            var triplesLearned = 0
            if (neuralEngine != null && issues.isNotEmpty()) {
                neuralEngine.ensureInitialized()
                val labelFocus = topLabels.take(3).joinToString(", ") { it.first }.ifBlank { "general engineering" }
                val corpus = "$cleanRepo tracks $labelFocus issues across ${issues.size} active items."
                triplesLearned = neuralEngine.learnFromText(corpus, source = "github_issues")
                neuralEngine.triggerHebbianLearning(
                    text = "github issues $cleanOwner/$cleanRepo $labelFocus ${issues.take(3).joinToString(" ") { it.title }}".take(320),
                    expert = CognitiveExpert.CODING_GITHUB,
                    reward = 0.80f
                )
            }

            GitHubIssuesReport(
                owner = cleanOwner,
                repo = cleanRepo,
                stateFilter = cleanState,
                issues = issues,
                openCount = openCount,
                closedCount = closedCount,
                topLabels = topLabels,
                summaryText = summaryText,
                triplesLearned = triplesLearned,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            )
        }
    }

    suspend fun summarizePullRequestActivity(
        owner: String,
        repo: String,
        state: String = "all",
        token: String? = null,
        neuralEngine: SarahNeuralEngine? = null
    ): Result<GitHubPullRequestActivitySummary> = withContext(Dispatchers.IO) {
        runCatching {
            val startMs = System.currentTimeMillis()
            val cleanOwner = owner.trim()
            val cleanRepo = repo.trim()
            val cleanState = state.lowercase(Locale.US).takeIf { it in setOf("open", "closed", "all") } ?: "all"
            require(cleanOwner.isNotBlank() && cleanRepo.isNotBlank()) {
                "Repository owner and name are required to summarize pull requests."
            }

            val prs = gitHubService.listPullRequests(
                owner = cleanOwner,
                repo = cleanRepo,
                state = cleanState,
                perPage = 25,
                token = token
            ).getOrThrow()

            val summary = buildPullRequestSummary(
                owner = cleanOwner,
                repo = cleanRepo,
                stateFilter = cleanState,
                prs = prs,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            )

            var triplesLearned = 0
            if (neuralEngine != null && prs.isNotEmpty()) {
                neuralEngine.ensureInitialized()
                val branchList = summary.targetBranches.take(3).joinToString(", ").ifBlank { "main" }
                val corpus = "$cleanRepo merges pull requests into $branchList with ${summary.mergedCount} merged and ${summary.openCount} open."
                triplesLearned = neuralEngine.learnFromText(corpus, source = "github_prs")
                neuralEngine.triggerHebbianLearning(
                    text = "github pull requests $cleanOwner/$cleanRepo ${prs.take(4).joinToString(" ") { it.title }}".take(320),
                    expert = CognitiveExpert.CODING_GITHUB,
                    reward = 0.84f
                )
            }

            summary.copy(triplesLearned = triplesLearned)
        }
    }

    internal fun buildPullRequestSummary(
        owner: String,
        repo: String,
        stateFilter: String,
        prs: List<GitHubPullRequestDto>,
        latencyMs: Long
    ): GitHubPullRequestActivitySummary {
        val openCount = prs.count { it.state.equals("open", ignoreCase = true) }
        val mergedCount = prs.count { !it.mergedAt.isNullOrBlank() }
        val closedUnmergedCount = prs.count { it.state.equals("closed", ignoreCase = true) && it.mergedAt.isNullOrBlank() }
        val draftCount = prs.count { it.draft && it.state.equals("open", ignoreCase = true) }

        val topContributors = prs
            .groupBy { it.user?.login?.ifBlank { "unknown" } ?: "unknown" }
            .map { (login, items) ->
                GitHubContributorActivity(
                    login = login,
                    pullRequestCount = items.size,
                    mergedCount = items.count { !it.mergedAt.isNullOrBlank() }
                )
            }
            .sortedWith(compareByDescending<GitHubContributorActivity> { it.pullRequestCount }.thenBy { it.login })
            .take(5)

        val targetBranches = prs
            .mapNotNull { it.base?.ref?.takeIf { ref -> ref.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(4)

        val headline = if (prs.isEmpty()) {
            "No recent pull request activity found for $owner/$repo."
        } else {
            "${prs.size} recent PRs in $owner/$repo: $openCount open ($draftCount draft), $mergedCount merged, $closedUnmergedCount closed."
        }

        val narrativeSummary = buildString {
            appendLine("Pull Request Activity Summary — `$owner/$repo` ($stateFilter):")
            appendLine("• Velocity: ${prs.size} total | $openCount open ($draftCount draft) | $mergedCount merged | $closedUnmergedCount closed")
            if (targetBranches.isNotEmpty()) {
                appendLine("• Active target branches: ${targetBranches.joinToString(", ")}")
            }
            if (topContributors.isNotEmpty()) {
                val contribStr = topContributors.joinToString(", ") { "@${it.login} (${it.pullRequestCount} PRs, ${it.mergedCount} merged)" }
                appendLine("• Top contributors: $contribStr")
            }
            if (prs.isEmpty()) {
                append("No pull requests returned for filter '$stateFilter'.")
            } else {
                appendLine("• Recent PRs:")
                prs.take(6).forEach { pr ->
                    val statusTag = when {
                        !pr.mergedAt.isNullOrBlank() -> "MERGED"
                        pr.draft -> "DRAFT"
                        else -> pr.state.uppercase(Locale.US)
                    }
                    val author = pr.user?.login?.let { "@$it" } ?: "@unknown"
                    val branchFlow = if (!pr.head?.ref.isNullOrBlank() && !pr.base?.ref.isNullOrBlank()) {
                        " (${pr.head?.ref} → ${pr.base?.ref})"
                    } else ""
                    appendLine("  - #${pr.number} [$statusTag] ${pr.title}$branchFlow by $author")
                }
            }
        }.trim()

        return GitHubPullRequestActivitySummary(
            owner = owner,
            repo = repo,
            stateFilter = stateFilter,
            totalCount = prs.size,
            openCount = openCount,
            mergedCount = mergedCount,
            closedUnmergedCount = closedUnmergedCount,
            draftCount = draftCount,
            topContributors = topContributors,
            targetBranches = targetBranches,
            pullRequests = prs,
            headline = headline,
            narrativeSummary = narrativeSummary,
            triplesLearned = 0,
            latencyMs = latencyMs
        )
    }
}
