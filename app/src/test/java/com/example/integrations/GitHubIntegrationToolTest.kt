package com.example.integrations

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CognitiveExpert
import com.example.ai.SarahModelInstaller
import com.example.ai.SarahNeuralEngine
import com.example.ai.SarahNeuralEngineV1
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubIntegrationToolTest {

    private lateinit var context: Context
    private lateinit var db: SarahDatabase
    private lateinit var installer: SarahModelInstaller
    private lateinit var engine: SarahNeuralEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SarahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
        engine = SarahNeuralEngineV1(
            installer = installer,
            neuralRepository = NeuralStateRepository(db.neuralStateDao())
        )
        runBlocking {
            engine.ensureInitialized(forceWarmup = true)
        }
    }

    @After
    fun tearDown() {
        db.close()
        installer.modelDir.deleteRecursively()
    }

    @Test
    fun browseRepositoryTree_fetchesMetadataEntriesAndTeachesSarahNeuralEngine() = runBlocking {
        var seenAuthHeader: String? = null
        val client = mockHttpClient { request ->
            seenAuthHeader = request.header("Authorization")
            val json = when (request.url.encodedPath) {
                "/repos/sarah/neural-core" -> """
                    {
                      "id": 101,
                      "name": "neural-core",
                      "full_name": "sarah/neural-core",
                      "description": "Local Kotlin neural engine with Hebbian plasticity",
                      "language": "Kotlin",
                      "stargazers_count": 420,
                      "default_branch": "main",
                      "private": false,
                      "html_url": "https://github.com/sarah/neural-core"
                    }
                """.trimIndent()
                "/repos/sarah/neural-core/contents/" -> """
                    [
                      {"name": "README.md", "path": "README.md", "type": "file", "size": 1240},
                      {"name": "src", "path": "src", "type": "dir", "size": 0},
                      {"name": "build.gradle.kts", "path": "build.gradle.kts", "type": "file", "size": 890}
                    ]
                """.trimIndent()
                else -> "{}"
            }
            jsonResponse(request, 200, json)
        }

        val tool = GitHubIntegrationTool(GitHubService(baseUrl = "https://mock.github.local/", okHttpClient = client))
        val triplesBefore = engine.getKnowledgeTriples().size
        val res = tool.browseRepositoryTree(
            owner = "sarah",
            repo = "neural-core",
            path = "",
            token = "ghp_test_secret",
            neuralEngine = engine
        )

        assertTrue(res.isSuccess)
        val snapshot = res.getOrThrow()
        assertEquals("Bearer ghp_test_secret", seenAuthHeader)
        assertEquals("Kotlin", snapshot.repoMetadata?.language)
        assertEquals(3, snapshot.entries.size)
        // Directories sorted first
        assertEquals("src", snapshot.entries.first().name)
        assertTrue(snapshot.triplesLearned >= 1)
        assertTrue(engine.getKnowledgeTriples().size >= triplesBefore + snapshot.triplesLearned)
    }

    @Test
    fun retrieveAndAnalyzeFile_extractsSymbolsSiblingContextAndRefinesEngine() = runBlocking {
        val sampleKotlin = """
            package com.sarah.core

            import kotlinx.coroutines.flow.StateFlow
            import androidx.room.Dao

            // SynapticRouter uses hash embeddings for fast local classification.
            class SynapticRouter {
                suspend fun routeQuery(prompt: String): String {
                    // TODO: tune temperature scaling
                    return prompt
                }
            }
        """.trimIndent()
        val encoded = Base64.encodeToString(sampleKotlin.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        val client = mockHttpClient { request ->
            val json = when (request.url.encodedPath) {
                "/repos/sarah/neural-core/contents/src/SynapticRouter.kt" -> """
                    {
                      "name": "SynapticRouter.kt",
                      "path": "src/SynapticRouter.kt",
                      "type": "file",
                      "size": ${sampleKotlin.length},
                      "encoding": "base64",
                      "content": "$encoded",
                      "html_url": "https://github.com/sarah/neural-core/blob/main/src/SynapticRouter.kt"
                    }
                """.trimIndent()
                "/repos/sarah/neural-core/contents/src" -> """
                    [
                      {"name": "SynapticRouter.kt", "path": "src/SynapticRouter.kt", "type": "file", "size": 320},
                      {"name": "WeightMatrix.kt", "path": "src/WeightMatrix.kt", "type": "file", "size": 510},
                      {"name": "Tokenizer.kt", "path": "src/Tokenizer.kt", "type": "file", "size": 410}
                    ]
                """.trimIndent()
                else -> "[]"
            }
            jsonResponse(request, 200, json)
        }

        val tool = GitHubIntegrationTool(GitHubService(baseUrl = "https://mock.github.local/", okHttpClient = client))
        val hebbBefore = engine.getHebbianTelemetry().stepsTotal
        val updatesBefore = engine.getMetrics().totalUpdates

        val res = tool.retrieveAndAnalyzeFile(
            owner = "sarah",
            repo = "neural-core",
            path = "src/SynapticRouter.kt",
            neuralEngine = engine,
            triggerTraining = true
        )
        assertTrue(res.isSuccess)
        val analysis = res.getOrThrow()

        assertEquals("Kotlin", analysis.symbols.language)
        assertEquals("com.sarah.core", analysis.symbols.packageOrModule)
        assertTrue(analysis.symbols.types.contains("SynapticRouter"))
        assertTrue(analysis.symbols.functions.contains("routeQuery"))
        assertTrue(analysis.symbols.imports.contains("kotlinx.coroutines.flow.StateFlow"))
        assertEquals(1, analysis.symbols.todoCount)
        assertTrue(analysis.symbols.complexityHints.contains("Coroutines/Async"))
        assertTrue(analysis.symbols.complexityHints.contains("Reactive Flow"))
        assertTrue(analysis.symbols.complexityHints.contains("SQLite/Persistence"))
        assertTrue(analysis.contextNotes.contains("WeightMatrix.kt"))
        assertTrue(analysis.contextNotes.contains("Tokenizer.kt"))
        assertTrue(analysis.triplesLearned >= 1)
        assertTrue(analysis.hebbianStepsAfter > hebbBefore)
        assertTrue(engine.getMetrics().totalUpdates > updatesBefore)
        assertFalse(analysis.lossAfter.isNaN())
        assertTrue(analysis.summaryReport.contains("SynapticRouter"))
    }

    @Test
    fun analyzeRepositoryContext_browsesRootAndAnalyzesMatchingSourceFile() = runBlocking {
        val routerKt = """
            package demo.app
            class CodeInspector {
                fun inspectModule(): Int = 42
            }
        """.trimIndent()
        val encoded = Base64.encodeToString(routerKt.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        val client = mockHttpClient { request ->
            val json = when (request.url.encodedPath) {
                "/repos/sarah/demo" -> """
                    {"id": 7, "name": "demo", "full_name": "sarah/demo", "language": "Kotlin", "default_branch": "main"}
                """.trimIndent()
                "/repos/sarah/demo/contents/" -> """
                    [
                      {"name": "README.md", "path": "README.md", "type": "file", "size": 250},
                      {"name": "CodeInspector.kt", "path": "CodeInspector.kt", "type": "file", "size": ${routerKt.length}}
                    ]
                """.trimIndent()
                "/repos/sarah/demo/contents/CodeInspector.kt" -> """
                    {"name": "CodeInspector.kt", "path": "CodeInspector.kt", "type": "file", "size": ${routerKt.length}, "encoding": "base64", "content": "$encoded"}
                """.trimIndent()
                else -> "[]"
            }
            jsonResponse(request, 200, json)
        }

        val tool = GitHubIntegrationTool(GitHubService(baseUrl = "https://mock.github.local/", okHttpClient = client))
        val res = tool.analyzeRepositoryContext(
            owner = "sarah",
            repo = "demo",
            queryContext = "analyze inspector code",
            neuralEngine = engine
        )

        assertTrue(res.isSuccess)
        val analysis = res.getOrThrow()
        assertEquals("CodeInspector.kt", analysis.path)
        assertTrue(analysis.symbols.types.contains("CodeInspector"))
        assertTrue(analysis.triplesLearned >= 1)
        assertTrue(analysis.contextNotes.contains("README.md"))
        assertEquals(CognitiveExpert.CODING_GITHUB, analysis.inference.expert)
    }

    @Test
    fun browseAndRead_httpError_returnsFailureGracefully() = runBlocking {
        val client = mockHttpClient { request ->
            jsonResponse(request, 404, """{"message": "Not Found"}""")
        }
        val tool = GitHubIntegrationTool(GitHubService(baseUrl = "https://mock.github.local/", okHttpClient = client))

        val browseRes = tool.browseRepositoryTree("sarah", "missing-repo", neuralEngine = engine)
        val fileRes = tool.retrieveAndAnalyzeFile("sarah", "missing-repo", "Main.kt", neuralEngine = engine)

        assertTrue(browseRes.isFailure)
        assertTrue(fileRes.isFailure)
    }

    private fun mockHttpClient(handler: (okhttp3.Request) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
    }

    private fun jsonResponse(request: okhttp3.Request, code: Int, body: String): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .header("Content-Type", "application/json")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }
}
