package com.example.integrations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubBuildsTest {

    @Test
    fun parseRepo_acceptsSlugsAndGithubUrls() {
        assertEquals(GitHubBuilds.RepoRef("octo", "app"), GitHubBuilds.parseRepo("octo/app"))
        assertEquals(GitHubBuilds.RepoRef("octo", "app"), GitHubBuilds.parseRepo(" https://github.com/octo/app.git "))
        assertEquals(GitHubBuilds.RepoRef("octo", "my.app-2"), GitHubBuilds.parseRepo("github.com/octo/my.app-2/"))
        assertEquals("octo/app", GitHubBuilds.parseRepo("octo/app")!!.slug)
    }

    @Test
    fun parseRepo_rejectsJunkAndPathTricks() {
        listOf("", "octo", "octo/app/extra", "../etc", "octo/..", "a b/c", "octo/app?x=1", "https://evil.com/octo/app")
            .forEach { assertNull("expected '$it' to be rejected", GitHubBuilds.parseRepo(it)) }
    }

    @Test
    fun workflowAndRefValidation() {
        assertTrue(GitHubBuilds.isSafeWorkflow("android.yml"))
        assertTrue(GitHubBuilds.isSafeWorkflow("build-release.yaml"))
        assertTrue(GitHubBuilds.isSafeWorkflow("123456"))
        assertFalse(GitHubBuilds.isSafeWorkflow("../android.yml"))
        assertFalse(GitHubBuilds.isSafeWorkflow("a/b.yml"))
        assertFalse(GitHubBuilds.isSafeWorkflow("run.sh"))
        assertFalse(GitHubBuilds.isSafeWorkflow(""))

        assertTrue(GitHubBuilds.isSafeRef("main"))
        assertTrue(GitHubBuilds.isSafeRef("feature/new-ui_2"))
        assertFalse(GitHubBuilds.isSafeRef("../main"))
        assertFalse(GitHubBuilds.isSafeRef("/main"))
        assertFalse(GitHubBuilds.isSafeRef("main;rm -rf"))
        assertFalse(GitHubBuilds.isSafeRef(""))
    }

    @Test
    fun dispatchFailures_areExplainedInPlainLanguage() {
        assertTrue(GitHubBuilds.explainDispatchFailure(401, null).contains("expired or revoked"))
        assertTrue(GitHubBuilds.explainDispatchFailure(403, "{\"message\":\"Resource not accessible\"}").contains("Actions: Read and write"))
        assertTrue(GitHubBuilds.explainDispatchFailure(404, null).contains("couldn't find"))
        assertTrue(GitHubBuilds.explainDispatchFailure(422, null).contains("workflow_dispatch"))
        assertTrue(GitHubBuilds.explainDispatchFailure(429, null).contains("rate-limiting"))
        assertTrue(GitHubBuilds.explainDispatchFailure(500, "{\"message\":\"Server Error\"}").contains("Server Error"))
        assertEquals("GitHub returned HTTP 502.", GitHubBuilds.explainDispatchFailure(502, null))
    }

    private fun fakeRun(name: String, status: String, conclusion: String?, sha: String = "0123456789abcdef") =
        GitHubWorkflowRunDto(
            id = 1L, name = name, headBranch = "main", headSha = sha, status = status,
            conclusion = conclusion, htmlUrl = "https://github.com/octo/app/actions/runs/1"
        )

    @Test
    fun describeRuns_reportsStatusesAndLiveArtifacts() {
        val repo = GitHubBuilds.RepoRef("octo", "app")
        val finished = fakeRun("Android CI", "completed", "success")
        val text = GitHubBuilds.describeRuns(
            repo,
            listOf(fakeRun("Android CI", "in_progress", null), finished, fakeRun("Android CI", "completed", "failure")),
            finished,
            listOf(
                GitHubArtifactDto(1, "sarah-ai-debug-apk", 80_400_000L, false),
                GitHubArtifactDto(2, "old-report", 100_000L, true)
            )
        )
        assertTrue(text.contains("[RUNNING] Android CI on main @ 0123456"))
        assertTrue(text.contains("[OK] Android CI"))
        assertTrue(text.contains("[FAILURE] Android CI"))
        assertTrue(text.contains("sarah-ai-debug-apk (80.4 MB)"))
        assertFalse(text.contains("old-report"))
        assertTrue(text.contains("https://github.com/octo/app/actions/runs/1"))
    }

    @Test
    fun describeRuns_handlesEmptyAndArtifactFreeCases() {
        val repo = GitHubBuilds.RepoRef("octo", "app")
        assertTrue(GitHubBuilds.describeRuns(repo, emptyList(), null, emptyList()).contains("no GitHub Actions runs"))
        val finished = fakeRun("CI", "completed", "success")
        assertTrue(
            GitHubBuilds.describeRuns(repo, listOf(finished), finished, emptyList()).contains("no downloadable artifacts")
        )
    }
}
