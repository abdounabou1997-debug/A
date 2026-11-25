package com.example.core.security

import android.app.Application
import android.net.Uri
import android.webkit.WebResourceRequest
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CognitiveExpert
import com.example.ai.KnowledgeTriple
import com.example.ai.v2.CognitiveClarityMode
import com.example.ai.v2.GeminiTurnEvent
import com.example.ai.v2.InferenceLane
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import com.example.ai.v2.SarahGeminiHybridBrain
import com.example.data.local.MemoryChunkEntity
import com.example.ui.components.OfflineAssetWebViewSupport
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Task1PrivacyAndDeletionTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        NetworkGate.shared.resetForTests()
    }

    @After
    fun tearDown() {
        NetworkGate.shared.resetForTests()
    }

    @Test
    fun cloudRedactor_stripsSecretsFromPromptHistoryMemoriesAndKg() {
        val rawText = "Push using ghp_1234567890ABCDEFGHijklmnop and github_pat_ABCDEFGHIJKLMNOPQRSTUV " +
            "and AIzaSyDummyGoogleKey1234567890 and sk-proj1234567890ABCDEFGH " +
            "with Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig and password=SuperSecretPassword123"
        val redacted = CloudRedactor.redactSecrets(rawText)

        assertFalse(redacted.contains("ghp_1234567890"))
        assertFalse(redacted.contains("github_pat_"))
        assertFalse(redacted.contains("AIzaSyDummyGoogleKey"))
        assertFalse(redacted.contains("sk-proj1234567890"))
        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(redacted.contains("SuperSecretPassword123"))
        assertTrue(redacted.contains("[REDACTED_GITHUB_TOKEN]"))
        assertTrue(redacted.contains("[REDACTED_API_KEY]"))
        assertTrue(redacted.contains("[REDACTED_SECRET_KEY]"))
    }

    @Test
    fun cloudRedactor_minimizationHonorsNoneAndTop3TokenCap() {
        val memories = (1..6).map { idx ->
            MemoryChunkEntity(
                id = "mem_$idx",
                userId = "u1",
                content = "Memory $idx detail " + "alpha ".repeat(45) + "sk-secretKeyValue9876543210",
                source = "chat",
                tagsCsv = "test",
                vectorCsv = "0.1"
            ) to (0.95f - idx * 0.05f)
        }
        val facts = (1..5).map { idx ->
            KnowledgeTriple(
                subject = "User$idx",
                predicate = "uses_token",
                obj = "ghp_secretTokenValue1234567890_$idx"
            )
        }

        val noneCtx = CloudRedactor.minimizeForCloud(CloudMemoryLevel.NONE, memories, facts)
        assertTrue(noneCtx.recalledMemories.isEmpty())
        assertTrue(noneCtx.kgFacts.isEmpty())
        assertEquals(0, noneCtx.approxTokens)

        val top3Ctx = CloudRedactor.minimizeForCloud(CloudMemoryLevel.TOP_3, memories, facts)
        assertTrue(top3Ctx.recalledMemories.size <= 3)
        assertTrue(top3Ctx.kgFacts.size <= 3)
        assertTrue("Expected <= 200 tokens, got ${top3Ctx.approxTokens}", top3Ctx.approxTokens <= 200)
        assertTrue(top3Ctx.recalledMemories.none { it.first.content.contains("sk-secretKeyValue") })
        assertTrue(top3Ctx.kgFacts.none { it.obj.contains("ghp_secretTokenValue") })
    }

    @Test
    fun geminiHybridBrain_preparePayloadRedactsAndLocalOnlyBlocksEgress() = runBlocking {
        val brain = SarahGeminiHybridBrain(NetworkGate.shared)
        val mem = MemoryChunkEntity(
            id = "m1",
            userId = "u1",
            content = "User saved PAT ghp_VerySecretToken123456789",
            source = "chat",
            tagsCsv = "secret",
            vectorCsv = "0.2"
        )
        val (sysNone, queryRedacted) = brain.prepareCloudPromptPayload(
            query = "Check sk-SecretKey1234567890ABCDEF",
            expert = CognitiveExpert.SYSTEM_TERMINAL,
            sassLevel = 1,
            clarityMode = CognitiveClarityMode.MAX_DEADPAN,
            recalledMemories = listOf(mem to 0.9f),
            kgFacts = listOf(KnowledgeTriple("User", "has_key", "AIzaSySecretKey123456789012")),
            toolContext = "token=MySecretTokenValue999",
            recentHistory = listOf(true to "Use ghp_HistoryToken1234567890"),
            memoryLevel = CloudMemoryLevel.NONE
        )

        assertFalse(queryRedacted.contains("sk-SecretKey1234567890"))
        assertFalse(sysNone.contains("VerySecretToken"))
        assertFalse(sysNone.contains("AIzaSySecretKey"))
        assertFalse(sysNone.contains("MySecretTokenValue999"))
        assertFalse(sysNone.contains("HistoryToken1234567890"))
        assertFalse(sysNone.contains("Recalled Room episodic memories"))

        NetworkGate.shared.setLocalOnly(true)
        val events = brain.streamHybridTurn(
            query = "hello",
            expert = CognitiveExpert.CODING_GITHUB,
            lane = InferenceLane.LANE_2_DEEP,
            sassLevel = 1,
            clarityMode = CognitiveClarityMode.MAX_DEADPAN,
            recalledMemories = emptyList(),
            kgFacts = emptyList(),
            toolContext = null,
            memoryLevel = CloudMemoryLevel.NONE
        ).toList()

        assertEquals(1, events.size)
        assertTrue(events.first() is GeminiTurnEvent.Failed)
        assertEquals(0L, NetworkGate.shared.snapshot.value.totalBytesSentToday)
    }

    @Test
    fun networkGate_okHttpInterceptorBlocksLocalOnlyAndRecordsBytesWhenHybrid() {
        val gate = NetworkGate()
        val client = OkHttpClient.Builder()
            .addInterceptor(gate.okHttpInterceptor(NetworkFeature.WEB))
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("ok".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        gate.setLocalOnly(true)
        var blockedCaught = false
        try {
            client.newCall(Request.Builder().url("https://example.com/probe").build()).execute()
        } catch (e: NetworkGate.LocalOnlyBlockedException) {
            blockedCaught = true
        }
        assertTrue(blockedCaught)
        assertEquals(0L, gate.snapshot.value.bytesFor(NetworkFeature.WEB))
        assertEquals(0L, gate.snapshot.value.totalBytesSentToday)
        assertEquals(1, gate.snapshot.value.blockedRequestsCount)

        gate.setLocalOnly(false)
        client.newCall(Request.Builder().url("https://example.com/probe").build()).execute().close()
        assertTrue(gate.snapshot.value.bytesFor(NetworkFeature.WEB) > 0L)
    }

    @Test
    fun accountDeletionCoordinator_abortsIfReauthFails_andWipesEverythingOnSuccess() = runBlocking {
        val calls = mutableListOf<String>()
        val tempModelDir = File(app.filesDir, "sarah_test_delete_model").apply {
            mkdirs()
            File(this, "weights.bin").writeText("weights")
        }

        val abortedCoordinator = AccountDeletionCoordinator(
            reauthenticate = {
                calls.add("reauth")
                Result.failure(IllegalStateException("User cancelled Google prompt"))
            },
            getCurrentUserId = { "uid_123" },
            deleteCloudData = { calls.add("cloud_delete"); 1 },
            deleteAuthUser = { calls.add("auth_delete") },
            clearCredentialAndSignOut = { calls.add("sign_out") },
            clearLocalDatabase = { calls.add("db_clear") },
            clearLocalPreferences = { calls.add("prefs_clear") },
            deleteVaultKey = { calls.add("keystore_delete"); true },
            localModelDirectories = { listOf(tempModelDir) }
        )

        val abortedResult = abortedCoordinator.executeDeletion()
        assertTrue(abortedResult.isFailure)
        assertEquals(listOf("reauth"), calls)
        assertTrue(tempModelDir.exists())

        calls.clear()
        NetworkGate.shared.recordBytesSent(NetworkFeature.GEMINI, 512L)

        val fullCoordinator = AccountDeletionCoordinator(
            reauthenticate = {
                calls.add("reauth")
                Result.success(Unit)
            },
            getCurrentUserId = { "uid_123" },
            deleteCloudData = { uid ->
                calls.add("cloud_delete:$uid")
                9
            },
            deleteAuthUser = { calls.add("auth_delete") },
            clearCredentialAndSignOut = { calls.add("sign_out") },
            clearLocalDatabase = { calls.add("db_clear") },
            clearLocalPreferences = { calls.add("prefs_clear") },
            deleteVaultKey = {
                calls.add("keystore_delete")
                true
            },
            localModelDirectories = { listOf(tempModelDir) }
        )

        val success = fullCoordinator.executeDeletion()
        assertTrue(success.isSuccess)
        val summary = success.getOrThrow()
        assertEquals(9, summary.cloudDocsDeleted)
        assertEquals(1, summary.localDirectoriesDeleted)
        assertTrue(summary.keystoreCleared)
        assertFalse(tempModelDir.exists())
        assertEquals(0L, NetworkGate.shared.snapshot.value.totalBytesSentToday)
        assertEquals(
            listOf("reauth", "cloud_delete:uid_123", "auth_delete", "sign_out", "db_clear", "prefs_clear", "keystore_delete"),
            calls
        )
    }

    @Test
    fun offlineAssetWebView_blocksExternalUrlsAndServesBundledD3Offline() {
        val client = OfflineAssetWebViewSupport.createOfflineClient(app) {}

        val externalResponse = client.shouldInterceptRequest(
            null,
            fakeWebRequest("https://cdn.jsdelivr.net/npm/d3@7/dist/d3.min.js")
        )
        assertEquals(403, externalResponse.statusCode)
        assertEquals(0, externalResponse.data.readBytes().size)

        val fileSchemeResponse = client.shouldInterceptRequest(
            null,
            fakeWebRequest("file:///android_asset/sarah_d3_dashboard.html")
        )
        assertEquals(403, fileSchemeResponse.statusCode)

        val localD3Response = client.shouldInterceptRequest(
            null,
            fakeWebRequest("https://appassets.androidplatform.net/assets/d3.v7.min.js")
        )
        assertEquals(200, localD3Response.statusCode)
        val d3Body = localD3Response.data.readBytes().toString(StandardCharsets.UTF_8)
        assertTrue("Bundled D3 script should be non-empty", d3Body.length > 10_000)

        val dashboardResponse = client.shouldInterceptRequest(
            null,
            fakeWebRequest("https://appassets.androidplatform.net/assets/sarah_d3_dashboard.html")
        )
        assertEquals(200, dashboardResponse.statusCode)
        val htmlBody = dashboardResponse.data.readBytes().toString(StandardCharsets.UTF_8)
        assertTrue(htmlBody.contains("https://appassets.androidplatform.net/assets/d3.v7.min.js"))
        assertFalse(htmlBody.contains("cdn.jsdelivr.net"))

        NetworkGate.shared.setLocalOnly(false)
        assertNull(
            OfflineAssetWebViewSupport.checkResearchBrowserRequest(
                Uri.parse("https://example.org/research"),
                NetworkGate.shared
            )
        )
        NetworkGate.shared.setLocalOnly(true)
        val blockedBrowserResp = OfflineAssetWebViewSupport.checkResearchBrowserRequest(
            Uri.parse("https://example.org/research"),
            NetworkGate.shared
        )
        assertNotNull(blockedBrowserResp)
        assertEquals(403, blockedBrowserResp!!.statusCode)
    }

    private fun fakeWebRequest(url: String): WebResourceRequest = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(url)
        override fun isForMainFrame(): Boolean = true
        override fun isRedirect(): Boolean = false
        override fun hasGesture(): Boolean = false
        override fun getMethod(): String = "GET"
        override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
    }
}
