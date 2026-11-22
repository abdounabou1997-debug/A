package com.example.integrations

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.SarahCognitiveOrchestrator
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahNeuralEngine
import com.example.core.security.SarahPreferences
import com.example.data.cloud.SarahCloudRepository
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubMonitorServiceTest {

    private lateinit var context: Context
    private lateinit var db: SarahDatabase
    private lateinit var prefs: SarahPreferences
    private lateinit var installer: SarahModelInstaller
    private val userId = "u_gh_monitor_test"

    @Before
    fun setUp(): Unit = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("com.aistudio.sarahai.kqzxvm")
                    .setProjectId("demo-no-project")
                    .setApiKey("fake-api-key")
                    .build()
            )
        }
        db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = SarahPreferences(context)
        prefs.setLocalOnlyMode(false)
        prefs.setCapabilityToggle(allowGithub = true)
        prefs.setGithubMonitorConfig(enabled = false, intervalSec = 300)
        prefs.settingsFlow.first().watchedGithubRepos.forEach { repo ->
            prefs.removeWatchedGithubRepo(repo)
        }
        installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
    }

    @After
    fun tearDown(): Unit = runBlocking {
        prefs.setLocalOnlyMode(false)
        prefs.setCapabilityToggle(allowGithub = true)
        prefs.setGithubMonitorConfig(enabled = false, intervalSec = 300)
        prefs.settingsFlow.first().watchedGithubRepos.forEach { repo ->
            prefs.removeWatchedGithubRepo(repo)
        }
        db.close()
        installer.modelDir.deleteRecursively()
    }

    private fun buildOrchestrator(
        handler: (path: String, query: String?) -> Pair<Int, String>
    ): SarahCognitiveOrchestrator {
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
        val ghService = GitHubService(baseUrl = "https://api.github.local/", okHttpClient = client)
        val neuralRepo = NeuralStateRepository(db.neuralStateDao())
        val neuralEngine = SarahNeuralEngine(installer = installer, neuralRepository = neuralRepo)
        return SarahCognitiveOrchestrator(
            context = context,
            db = db,
            cloud = SarahCloudRepository(context),
            prefs = prefs,
            installer = installer,
            neuralRepository = neuralRepo,
            neuralEngine = neuralEngine,
            gitHubService = ghService
        )
    }

    @Test
    fun monitorCommands_addPollDeltaDetectionAndRemove_executeEndToEndInTerminal() = runBlocking {
        val generation = AtomicInteger(1)
        val orchestrator = buildOrchestrator { path, _ ->
            val gen = generation.get()
            when (path) {
                "/repos/acme/sarah/issues" -> 200 to if (gen == 1) {
                    """
                    [
                      {
                        "id": 101,
                        "number": 42,
                        "title": "Fix waveform phase reset during rotation",
                        "state": "open",
                        "user": { "login": "alice" },
                        "labels": [ { "name": "bug", "color": "d73a4a" } ],
                        "comments": 3,
                        "created_at": "2026-11-18T10:00:00Z",
                        "updated_at": "2026-11-20T08:00:00Z",
                        "html_url": "https://github.com/acme/sarah/issues/42"
                      },
                      {
                        "id": 102,
                        "number": 41,
                        "title": "Document terminal sandbox flags",
                        "state": "closed",
                        "user": { "login": "bob" },
                        "labels": [ { "name": "docs", "color": "0075ca" } ],
                        "comments": 1,
                        "created_at": "2026-11-17T09:00:00Z",
                        "updated_at": "2026-11-19T12:00:00Z",
                        "html_url": "https://github.com/acme/sarah/issues/41"
                      }
                    ]
                    """.trimIndent()
                } else {
                    """
                    [
                      {
                        "id": 103,
                        "number": 45,
                        "title": "Stream GitHub monitor alerts into terminal",
                        "state": "open",
                        "user": { "login": "carol" },
                        "labels": [ { "name": "enhancement", "color": "a2eeef" } ],
                        "comments": 5,
                        "created_at": "2026-11-21T06:00:00Z",
                        "updated_at": "2026-11-21T07:05:00Z",
                        "html_url": "https://github.com/acme/sarah/issues/45"
                      },
                      {
                        "id": 101,
                        "number": 42,
                        "title": "Fix waveform phase reset during rotation",
                        "state": "open",
                        "user": { "login": "alice" },
                        "labels": [ { "name": "bug", "color": "d73a4a" } ],
                        "comments": 3,
                        "created_at": "2026-11-18T10:00:00Z",
                        "updated_at": "2026-11-20T08:00:00Z",
                        "html_url": "https://github.com/acme/sarah/issues/42"
                      }
                    ]
                    """.trimIndent()
                }
                "/repos/acme/sarah/pulls" -> 200 to """
                    [
                      {
                        "id": 201,
                        "number": 108,
                        "title": "Add GitHub monitor terminal bar",
                        "state": "open",
                        "draft": true,
                        "user": { "login": "alice" },
                        "head": { "ref": "feat/gh-monitor", "sha": "abc123" },
                        "base": { "ref": "main", "sha": "def456" },
                        "created_at": "2026-11-20T11:00:00Z",
                        "updated_at": "2026-11-21T06:30:00Z",
                        "merged_at": null,
                        "html_url": "https://github.com/acme/sarah/pull/108"
                      },
                      {
                        "id": 202,
                        "number": 107,
                        "title": "Upgrade mood theme transitions",
                        "state": "closed",
                        "draft": false,
                        "user": { "login": "bob" },
                        "head": { "ref": "feat/mood", "sha": "111" },
                        "base": { "ref": "main", "sha": "def456" },
                        "created_at": "2026-11-18T11:00:00Z",
                        "updated_at": "2026-11-20T18:00:00Z",
                        "merged_at": "2026-11-20T18:05:00Z",
                        "html_url": "https://github.com/acme/sarah/pull/107"
                      }
                    ]
                """.trimIndent()
                else -> 404 to "{}"
            }
        }

        orchestrator.bootstrapForUser(userId)

        // 1. Add watched repository via terminal command
        val (addOut, addCode) = orchestrator.executeTerminalCommand(userId, "github monitor add acme/sarah")
        assertEquals(0, addCode)
        assertTrue(addOut.contains("acme/sarah"))
        assertTrue(addOut.contains("ISSUES (1 open, 1 closed)"))
        assertTrue(addOut.contains("#42 [OPEN] Fix waveform phase reset"))
        assertTrue(addOut.contains("PULL REQUESTS (1 open, 1 draft, 1 merged, 0 closed)"))
        assertTrue(addOut.contains("#108 [DRAFT] Add GitHub monitor terminal bar (feat/gh-monitor→main)"))

        // 2. Poll again with unchanged data -> NO NEW CHANGES
        val (samePollOut, samePollCode) = orchestrator.executeTerminalCommand(userId, "monitor poll")
        assertEquals(0, samePollCode)
        assertTrue(samePollOut.contains("NO NEW CHANGES SINCE LAST POLL"))

        // 3. Simulate upstream activity update on issue #45 & emit directly to terminal DAO
        generation.set(2)
        val batch = orchestrator.gitHubMonitorService.pollAllWatchedRepositories(
            userId = userId,
            emitToTerminalOnSuccess = true,
            onlyEmitWhenChanged = true
        ).getOrThrow()

        assertEquals(1, batch.changedRepoCount)
        assertTrue(batch.combinedTerminalSummary.contains("NEW ACTIVITY DETECTED"))
        assertTrue(batch.combinedTerminalSummary.contains("#45 [OPEN] Stream GitHub monitor alerts"))

        val historyAfterPoll = db.terminalDao().observeHistory(userId).first()
        assertEquals(1, historyAfterPoll.size)
        assertEquals("github monitor poll [auto]", historyAfterPoll.first().command)
        assertTrue(historyAfterPoll.first().output.contains("#45"))

        // 4. Verify status + start/stop commands update service state
        val (startOut, startCode) = orchestrator.executeTerminalCommand(userId, "monitor start 120")
        assertEquals(0, startCode)
        assertTrue(startOut.contains("interval=120s"))
        assertTrue(orchestrator.gitHubMonitorService.state.value.isMonitoring)

        val (statusOut, statusCode) = orchestrator.executeTerminalCommand(userId, "github monitor status")
        assertEquals(0, statusCode)
        assertTrue(statusOut.contains("RUNNING (every 120s)"))
        assertTrue(statusOut.contains("acme/sarah"))

        val (stopOut, stopCode) = orchestrator.executeTerminalCommand(userId, "monitor stop")
        assertEquals(0, stopCode)
        assertTrue(stopOut.contains("Stopped"))
        assertFalse(orchestrator.gitHubMonitorService.state.value.isMonitoring)

        // 5. Remove repo from watchlist
        val (rmOut, rmCode) = orchestrator.executeTerminalCommand(userId, "github monitor remove acme/sarah")
        assertEquals(0, rmCode)
        assertTrue(rmOut.contains("Remaining: (none)"))
        assertTrue(orchestrator.gitHubMonitorService.state.value.watchedRepos.isEmpty())
    }

    @Test
    fun monitorService_respectsLocalOnlyAndDisabledGithubSecurityPolicy() = runBlocking {
        val orchestrator = buildOrchestrator { _, _ -> 200 to "[]" }
        orchestrator.bootstrapForUser(userId)

        prefs.setLocalOnlyMode(true)
        val (localOut, localCode) = orchestrator.executeTerminalCommand(userId, "monitor poll")
        assertEquals(2, localCode)
        assertTrue(localOut.contains("DENIED"))

        prefs.setLocalOnlyMode(false)
        prefs.setCapabilityToggle(allowGithub = false)
        val (policyOut, policyCode) = orchestrator.executeTerminalCommand(userId, "github digest acme/sarah")
        assertEquals(2, policyCode)
        assertTrue(policyOut.contains("DENIED"))
    }
}
