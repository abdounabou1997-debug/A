package com.example.integrations

import java.util.Locale

/**
 * Pure helpers for Sarah's "build in a Linux environment" tools. Builds run on GitHub-hosted
 * Ubuntu runners via workflow_dispatch; nothing is executed on the phone. Unit-tested.
 */
object GitHubBuilds {

    data class RepoRef(val owner: String, val repo: String) {
        val slug: String get() = "$owner/$repo"
    }

    private val REPO = Regex("""^([A-Za-z0-9_.-]{1,100})/([A-Za-z0-9_.-]{1,100})$""")
    private val WORKFLOW_FILE = Regex("""^[A-Za-z0-9_.-]{1,100}\.ya?ml$""")
    private val WORKFLOW_ID = Regex("""^\d{1,18}$""")
    private val REF = Regex("""^[A-Za-z0-9_./-]{1,200}$""")
    private val MESSAGE_FIELD = Regex(""""message"\s*:\s*"([^"]{1,300})"""")

    /** Accepts "owner/name" or a github.com URL; rejects anything else (including path tricks). */
    fun parseRepo(raw: String): RepoRef? {
        var text = raw.trim().removeSuffix("/").removeSuffix(".git")
        for (prefix in listOf("https://github.com/", "http://github.com/", "github.com/")) {
            if (text.startsWith(prefix)) text = text.removePrefix(prefix)
        }
        val m = REPO.matchEntire(text) ?: return null
        val owner = m.groupValues[1]
        val repo = m.groupValues[2]
        if (owner == "." || owner == ".." || repo == "." || repo == "..") return null
        return RepoRef(owner, repo)
    }

    fun isSafeWorkflow(raw: String): Boolean {
        val text = raw.trim()
        return WORKFLOW_FILE.matches(text) || WORKFLOW_ID.matches(text)
    }

    fun isSafeRef(raw: String): Boolean {
        val text = raw.trim()
        return REF.matches(text) && !text.contains("..") && !text.startsWith("/") && !text.endsWith("/")
    }

    fun explainDispatchFailure(code: Int, body: String?): String {
        val detail = body?.let { MESSAGE_FIELD.find(it)?.groupValues?.get(1) }
        val base = when (code) {
            401 -> "GitHub rejected the token (expired or revoked). Save a fresh one in the Workspace GitHub vault."
            403 -> "The token isn't allowed to start workflows. A fine-grained token needs Actions: Read and write " +
                "(and Workflows if the workflow file changes)."
            404 -> "GitHub couldn't find that repository or workflow, or the token can't see it."
            422 -> "The workflow can't be started: it needs a workflow_dispatch trigger and the branch must exist."
            429 -> "GitHub is rate-limiting requests. Try again in a minute."
            else -> "GitHub returned HTTP $code."
        }
        return if (detail != null && code !in setOf(401, 403, 404, 422, 429)) "$base $detail" else base
    }

    private fun marker(run: GitHubWorkflowRunDto): String = when {
        run.status != "completed" -> "RUNNING"
        run.conclusion == "success" -> "OK"
        run.conclusion == null -> "DONE"
        else -> run.conclusion.orEmpty().uppercase(Locale.US)
    }

    private fun size(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)

    /** Plain-text status report: recent runs plus the artifacts of the latest finished run. */
    fun describeRuns(
        repo: RepoRef,
        runs: List<GitHubWorkflowRunDto>,
        latestFinished: GitHubWorkflowRunDto?,
        artifacts: List<GitHubArtifactDto>
    ): String {
        if (runs.isEmpty()) {
            return "${repo.slug} has no GitHub Actions runs yet."
        }
        return buildString {
            append("Recent builds for ${repo.slug}:")
            runs.take(5).forEach { run ->
                append("\n- [${marker(run)}] ${run.name.ifBlank { "workflow" }} on ${run.headBranch} @ ${run.headSha.take(7)}")
            }
            if (latestFinished != null) {
                val live = artifacts.filterNot { it.expired }
                if (live.isEmpty()) {
                    append("\nThe latest finished run has no downloadable artifacts.")
                } else {
                    append("\nArtifacts from the latest finished run: ")
                    append(live.joinToString(", ") { "${it.name} (${size(it.sizeInBytes)})" })
                    append(".")
                }
                if (latestFinished.htmlUrl.isNotBlank()) {
                    append("\nDownload them from: ${latestFinished.htmlUrl}")
                }
            }
        }
    }
}
