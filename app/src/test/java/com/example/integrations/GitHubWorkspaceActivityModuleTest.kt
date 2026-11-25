package com.example.integrations

import com.example.ai.v2.NetworkGate
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubWorkspaceActivityModuleTest {

    @After
    fun tearDown() {
        NetworkGate.shared.resetForTests()
    }

    private fun createModule(
        handler: (path: String, query: String?) -> Pair<Int, String>
    ): GitHubWorkspaceActivityModule {
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val (code, body) = handler(req.url.encodedPath, req.url.encodedQuery)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "ERR")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        return GitHubWorkspaceActivityModule(
            GitHubService(baseUrl = "https://api.github.local/", okHttpClient = client)
        )
    }

    @Test
    fun fetchWorkspaceActivityFeed_authenticatedUser_aggregatesEventsCommitsAndCiStatuses() = runBlocking {
        val module = createModule { path, _ ->
            when (path) {
                "/user" -> 200 to """{"login":"mira","name":"Mira Dev","public_repos":4,"followers":12}"""
                "/user/repos" -> 200 to """
                    [
                      {
                        "id": 10,
                        "name": "sarah-core",
                        "full_name": "mira/sarah-core",
                        "description": "Neural workspace core",
                        "language": "Kotlin",
                        "stargazers_count": 88,
                        "default_branch": "main",
                        "private": false,
                        "html_url": "https://github.com/mira/sarah-core"
                      }
                    ]
                """.trimIndent()
                "/users/mira/events" -> 200 to """
                    [
                      {
                        "id": "ev-101",
                        "type": "PushEvent",
                        "actor": {"login": "mira"},
                        "repo": {"id": 10, "name": "mira/sarah-core"},
                        "payload": {
                          "ref": "refs/heads/main",
                          "size": 2,
                          "commits": [{"sha": "abc1234", "message": "Add workspace status strip"}]
                        },
                        "created_at": "2026-11-24T15:30:00Z"
                      },
                      {
                        "id": "ev-102",
                        "type": "ReleaseEvent",
                        "actor": {"login": "mira"},
                        "repo": {"id": 10, "name": "mira/sarah-core"},
                        "payload": {
                          "action": "published",
                          "release": {"tag_name": "v2.4.0", "name": "Sarah v2.4.0"}
                        },
                        "created_at": "2026-11-24T14:00:00Z"
                      }
                    ]
                """.trimIndent()
                "/repos/mira/sarah-core/events" -> 200 to "[]"
                "/repos/mira/sarah-core/commits" -> 200 to """
                    [
                      {
                        "sha": "abc123456789",
                        "commit": {
                          "message": "Add workspace status strip\nWith tests",
                          "author": {"name": "Mira", "date": "2026-11-24T15:30:00Z"}
                        },
                        "author": {"login": "mira"},
                        "html_url": "https://github.com/mira/sarah-core/commit/abc123456789"
                      }
                    ]
                """.trimIndent()
                "/repos/mira/sarah-core/actions/runs" -> 200 to """
                    {
                      "total_count": 1,
                      "workflow_runs": [
                        {
                          "id": 9001,
                          "name": "Android CI",
                          "head_branch": "main",
                          "head_sha": "abc123456789",
                          "status": "completed",
                          "conclusion": "success",
                          "updated_at": "2026-11-24T15:32:00Z",
                          "html_url": "https://github.com/mira/sarah-core/actions/runs/9001"
                        }
                      ]
                    }
                """.trimIndent()
                "/repos/mira/sarah-core/commits/main/status" -> 200 to """{"state":"success","total_count":1,"sha":"abc123456789","statuses":[]}"""
                "/repos/mira/sarah-core/issues" -> 200 to """
                    [{"id":5,"number":12,"title":"Polish CRT scanline contrast","state":"open","user":{"login":"mira"},"labels":[],"comments":1,"created_at":"2026-11-23T10:00:00Z","updated_at":"2026-11-24T11:00:00Z"}]
                """.trimIndent()
                "/repos/mira/sarah-core/pulls" -> 200 to """
                    [{"id":8,"number":19,"title":"Stream live repo status","state":"open","draft":false,"user":{"login":"mira"},"head":{"ref":"feat/activity"},"base":{"ref":"main"},"created_at":"2026-11-24T12:00:00Z","updated_at":"2026-11-24T15:10:00Z"}]
                """.trimIndent()
                else -> 404 to "{}"
            }
        }

        val snapshot = module.fetchWorkspaceActivityFeed(token = "ghp_test_token").getOrThrow()

        assertEquals("mira", snapshot.authenticatedLogin)
        assertEquals(1, snapshot.repoStatuses.size)
        val status = snapshot.repoStatuses.first()
        assertEquals("mira/sarah-core", status.repoFullName)
        assertEquals(GitHubCiHealth.PASSING, status.ciHealth)
        assertEquals("abc1234", status.latestCommitSha)
        assertEquals(1, status.openIssuesCount)
        assertEquals(1, status.openPrsCount)

        assertTrue(snapshot.activities.any { it.badge == "CI PASS" && it.title == "Android CI" })
        assertTrue(snapshot.activities.any { it.badge == "PUSH" })
        assertTrue(snapshot.activities.any { it.badge == "RELEASE" && it.title == "Sarah v2.4.0" })
        assertTrue(snapshot.activities.any { it.badge == "PR OPEN" && it.title.contains("#19") })
        assertTrue(snapshot.activities.any { it.badge == "ISSUE" && it.title.contains("#12") })
    }

    @Test
    fun fetchWorkspaceActivityFeed_focusRepo_fallsBackToCombinedCommitStatusWhenActionsDisabled() = runBlocking {
        val repo = GitHubRepoDto(
            id = 42L,
            name = "retrofit",
            fullName = "square/retrofit",
            defaultBranch = "trunk",
            stars = 42000,
            language = "Java"
        )
        val module = createModule { path, _ ->
            when (path) {
                "/repos/square/retrofit/events" -> 200 to "[]"
                "/repos/square/retrofit/commits" -> 200 to """
                    [{"sha":"def987654","commit":{"message":"Fix converter nullability","author":{"name":"Jake","date":"2026-11-24T09:00:00Z"}}}]
                """.trimIndent()
                "/repos/square/retrofit/actions/runs" -> 404 to """{"message":"Not Found"}"""
                "/repos/square/retrofit/commits/trunk/status" -> 200 to """
                    {"state":"failure","total_count":2,"sha":"def987654","statuses":[{"context":"ci/build","state":"failure","description":"Unit check failed"}]}
                """.trimIndent()
                "/repos/square/retrofit/issues" -> 200 to "[]"
                "/repos/square/retrofit/pulls" -> 200 to "[]"
                else -> 404 to "{}"
            }
        }

        val snapshot = module.fetchWorkspaceActivityFeed(focusRepo = repo).getOrThrow()

        assertEquals("square/retrofit", snapshot.scopeLabel)
        assertEquals(1, snapshot.repoStatuses.size)
        assertEquals(GitHubCiHealth.FAILING, snapshot.repoStatuses.first().ciHealth)
        assertTrue(snapshot.repoStatuses.first().ciSummary.contains("2 check(s) failing"))
        assertTrue(snapshot.activities.any { it.category == GitHubActivityCategory.COMMITS && it.title == "Fix converter nullability" })
    }

    @Test
    fun fetchWorkspaceActivityFeed_blocksRequestsWhenLocalOnlyPrivacyActive() = runBlocking {
        NetworkGate.shared.setLocalOnly(true)
        var requestsAttempted = 0
        val module = createModule { _, _ ->
            requestsAttempted += 1
            200 to "{}"
        }

        val result = module.fetchWorkspaceActivityFeed(token = "ghp_secret")
        assertTrue(result.isFailure)
        assertEquals(0, requestsAttempted)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Local-Only Privacy Mode"))
    }
}
