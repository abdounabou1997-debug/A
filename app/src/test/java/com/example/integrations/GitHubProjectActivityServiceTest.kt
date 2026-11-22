package com.example.integrations

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubProjectActivityServiceTest {

    private fun createServiceWithStubResponses(
        handler: (path: String, query: String?) -> Pair<Int, String>
    ): GitHubProjectActivityService {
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
        return GitHubProjectActivityService(
            GitHubService(baseUrl = "https://api.github.local/", okHttpClient = client)
        )
    }

    @Test
    fun searchRepositories_parsesResultsAndFormatsSummary() = runBlocking {
        val service = createServiceWithStubResponses { path, _ ->
            assertEquals("/search/repositories", path)
            200 to """
                {
                  "total_count": 2,
                  "items": [
                    {
                      "id": 101,
                      "name": "sarah-neural",
                      "full_name": "acme/sarah-neural",
                      "description": "On-device Kotlin neural engine",
                      "language": "Kotlin",
                      "stargazers_count": 420,
                      "default_branch": "main",
                      "private": false,
                      "html_url": "https://github.com/acme/sarah-neural"
                    },
                    {
                      "id": 102,
                      "name": "compose-waveforms",
                      "full_name": "acme/compose-waveforms",
                      "description": "Canvas audio visualizers",
                      "language": "Kotlin",
                      "stargazers_count": 185,
                      "default_branch": "main",
                      "private": false,
                      "html_url": "https://github.com/acme/compose-waveforms"
                    }
                  ]
                }
            """.trimIndent()
        }

        val report = service.searchRepositories("kotlin neural").getOrThrow()
        assertEquals(2, report.repositories.size)
        assertEquals("acme/sarah-neural", report.repositories.first().fullName)
        assertTrue(report.summaryText.contains("acme/sarah-neural"))
        assertTrue(report.summaryText.contains("★420"))
    }

    @Test
    fun listRepositoryIssues_filtersOutPullRequestsAndCountsTopLabels() = runBlocking {
        val service = createServiceWithStubResponses { path, _ ->
            assertEquals("/repos/acme/sarah-neural/issues", path)
            200 to """
                [
                  {
                    "id": 1,
                    "number": 42,
                    "title": "Fix Hebbian decay under low battery",
                    "state": "open",
                    "user": { "login": "alice" },
                    "labels": [ { "name": "bug", "color": "d73a4a" }, { "name": "neural", "color": "0075ca" } ],
                    "comments": 4,
                    "created_at": "2026-11-10T12:00:00Z",
                    "updated_at": "2026-11-18T10:00:00Z",
                    "html_url": "https://github.com/acme/sarah-neural/issues/42"
                  },
                  {
                    "id": 2,
                    "number": 43,
                    "title": "Add sandboxed terminal command chips",
                    "state": "open",
                    "user": { "login": "bob" },
                    "labels": [ { "name": "bug", "color": "d73a4a" } ],
                    "comments": 2,
                    "created_at": "2026-11-12T12:00:00Z",
                    "updated_at": "2026-11-18T11:00:00Z",
                    "html_url": "https://github.com/acme/sarah-neural/issues/43"
                  },
                  {
                    "id": 3,
                    "number": 44,
                    "title": "PR item that GitHub /issues returns",
                    "state": "open",
                    "user": { "login": "carol" },
                    "labels": [],
                    "comments": 1,
                    "pull_request": { "url": "https://api.github.com/repos/acme/sarah-neural/pulls/44" }
                  }
                ]
            """.trimIndent()
        }

        val report = service.listRepositoryIssues("acme", "sarah-neural", state = "open").getOrThrow()
        assertEquals(2, report.issues.size)
        assertEquals(2, report.openCount)
        assertEquals(0, report.closedCount)
        assertEquals("bug" to 2, report.topLabels.first())
        assertTrue(report.summaryText.contains("#42"))
        assertTrue(!report.summaryText.contains("#44"))
    }

    @Test
    fun summarizePullRequestActivity_aggregatesVelocityContributorsAndBranches() = runBlocking {
        val service = createServiceWithStubResponses { path, _ ->
            assertEquals("/repos/acme/sarah-neural/pulls", path)
            200 to """
                [
                  {
                    "id": 201,
                    "number": 88,
                    "title": "Implement GitHub activity service",
                    "state": "open",
                    "draft": false,
                    "user": { "login": "alice" },
                    "head": { "ref": "feat/github-activity", "sha": "aaa" },
                    "base": { "ref": "main", "sha": "bbb" },
                    "merged_at": null
                  },
                  {
                    "id": 202,
                    "number": 87,
                    "title": "WIP: Camera object graph linking",
                    "state": "open",
                    "draft": true,
                    "user": { "login": "bob" },
                    "head": { "ref": "wip/camera-kg", "sha": "ccc" },
                    "base": { "ref": "main", "sha": "ddd" },
                    "merged_at": null
                  },
                  {
                    "id": 203,
                    "number": 86,
                    "title": "Add real-time voice waveform canvas",
                    "state": "closed",
                    "draft": false,
                    "user": { "login": "alice" },
                    "head": { "ref": "feat/waveform", "sha": "eee" },
                    "base": { "ref": "main", "sha": "fff" },
                    "merged_at": "2026-11-17T18:30:00Z"
                  },
                  {
                    "id": 204,
                    "number": 85,
                    "title": "Experimental deprecated spike",
                    "state": "closed",
                    "draft": false,
                    "user": { "login": "carol" },
                    "head": { "ref": "spike/old", "sha": "111" },
                    "base": { "ref": "develop", "sha": "222" },
                    "merged_at": null
                  }
                ]
            """.trimIndent()
        }

        val summary = service.summarizePullRequestActivity("acme", "sarah-neural", state = "all").getOrThrow()
        assertEquals(4, summary.totalCount)
        assertEquals(2, summary.openCount)
        assertEquals(1, summary.draftCount)
        assertEquals(1, summary.mergedCount)
        assertEquals(1, summary.closedUnmergedCount)
        assertEquals("alice", summary.topContributors.first().login)
        assertEquals(2, summary.topContributors.first().pullRequestCount)
        assertEquals(1, summary.topContributors.first().mergedCount)
        assertEquals("main", summary.targetBranches.first())
        assertTrue(summary.headline.contains("2 open (1 draft), 1 merged, 1 closed"))
        assertTrue(summary.narrativeSummary.contains("#86 [MERGED]"))
        assertTrue(summary.narrativeSummary.contains("#87 [DRAFT]"))
    }
}
