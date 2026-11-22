package com.example.integrations

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
class WebResearchToolTest {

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
    fun fetchUrl_parsesHtmlStripsNoiseAndGeneratesExtractiveSummary() = runBlocking {
        val sampleHtml = """
            <!doctype html>
            <html>
              <head>
                <title>Hebbian &amp; Local Plasticity Notes</title>
                <meta name="description" content="Concise overview of Oja&#39;s rule and on-device memory consolidation." />
                <style>.nav { color: red; }</style>
                <script>console.log("ignore_script_token");</script>
              </head>
              <body>
                <nav>Home Login Pricing IgnoreNavLink</nav>
                <article>
                  <h1>On-Device Hebbian Plasticity</h1>
                  <p>Hebbian plasticity strengthens synaptic pathways when pre-synaptic and post-synaptic neurons co-activate during reasoning.</p>
                  <h2>BCM &amp; Oja Homeostasis</h2>
                  <p>Oja normalization prevents runaway matrix weight growth across continuous offline training sessions.</p>
                  <p>Knowledge graphs store declarative facts extracted from summarized web documents alongside vector embeddings.</p>
                  <a href="https://example.org/docs/oja-rule">Read specification</a>
                </article>
                <footer>Copyright FooterIgnore</footer>
              </body>
            </html>
        """.trimIndent()

        val client = mockHttpClient { request ->
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "text/html; charset=utf-8")
                .body(sampleHtml.toResponseBody("text/html".toMediaType()))
                .build()
        }

        val tool = WebResearchTool(httpClient = client)
        val result = tool.fetchUrl("example.org/hebbian-notes", queryHint = "Hebbian normalization")
        assertTrue(result.isSuccess)
        val doc = result.getOrThrow()

        assertEquals("Hebbian & Local Plasticity Notes", doc.title)
        assertEquals("https://example.org/hebbian-notes", doc.sourceUrl)
        assertTrue(doc.metaDescription.contains("Oja's rule"))
        assertTrue(doc.headings.contains("On-Device Hebbian Plasticity"))
        assertTrue(doc.headings.contains("BCM & Oja Homeostasis"))
        assertTrue(doc.links.contains("https://example.org/docs/oja-rule"))
        assertFalse(doc.rawTextExcerpt.contains("ignore_script_token"))
        assertFalse(doc.rawTextExcerpt.contains("IgnoreNavLink"))
        assertTrue(doc.summaryBullets.isNotEmpty())
        assertTrue(doc.summaryText.contains("Oja normalization"))
    }

    @Test
    fun fetchAndRefine_directUrl_learnsKnowledgeTriplesAndUpdatesEngineWeights() = runBlocking {
        val articleHtml = """
            <html>
              <head><title>Sparse Attention Routing</title></head>
              <body>
                <main>
                  <h1>Sparse Mixture Routing</h1>
                  <p>Sparse routing activates specialized cognitive experts for code inspection and mathematical proofs.</p>
                  <p>Local inference engine uses hash embeddings combined with supervised backpropagation.</p>
                  <p>Semantic memory indexing requires normalized vectors to support rapid cosine retrieval.</p>
                </main>
              </body>
            </html>
        """.trimIndent()

        val client = mockHttpClient { request ->
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "text/html")
                .body(articleHtml.toResponseBody("text/html".toMediaType()))
                .build()
        }

        val tool = WebResearchTool(httpClient = client)
        val hebbBefore = engine.getHebbianTelemetry().stepsTotal
        val updatesBefore = engine.getMetrics().totalUpdates
        val triplesBefore = engine.getKnowledgeTriples().size

        val reportRes = tool.fetchAndRefine(
            urlOrQuery = "https://research.local/sparse-routing",
            neuralEngine = engine,
            triggerTraining = true
        )
        assertTrue(reportRes.isSuccess)
        val report = reportRes.getOrThrow()

        assertTrue(report.triplesLearned >= 1)
        assertTrue(report.hebbianStepsAfter > hebbBefore)
        assertFalse(report.lossAfter.isNaN())
        assertFalse(report.lossAfter.isInfinite())
        assertTrue(engine.getMetrics().totalUpdates > updatesBefore)
        assertTrue(engine.getKnowledgeTriples().size >= triplesBefore + report.triplesLearned)
    }

    @Test
    fun searchLiveKnowledge_queriesSearchEndpointAndRefinesEngine() = runBlocking {
        val client = mockHttpClient { request ->
            val url = request.url.toString()
            val bodyJson = when {
                url.contains("opensearch") -> """
                    ["Kotlin Coroutines", ["Kotlin Coroutines", "Structured Concurrency"], ["Concurrency primitives in Kotlin.", "Scoped coroutine trees."], ["https://en.wikipedia.org/wiki/Kotlin_Coroutines", "https://en.wikipedia.org/wiki/Structured_concurrency"]]
                """.trimIndent()
                url.contains("/api/rest_v1/page/summary/") -> """
                    {
                      "title": "Kotlin Coroutines",
                      "description": "Asynchronous programming framework",
                      "extract": "Kotlin coroutines enable asynchronous non-blocking code using structured concurrency. Coroutine scopes manage job hierarchies automatically to prevent memory leaks."
                    }
                """.trimIndent()
                else -> "{}"
            }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "application/json")
                .body(bodyJson.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val tool = WebResearchTool(httpClient = client)
        val updatesBefore = engine.getMetrics().totalUpdates
        val reportRes = tool.fetchAndRefine("Kotlin Coroutines", engine, triggerTraining = true)

        assertTrue(reportRes.isSuccess)
        val report = reportRes.getOrThrow()
        assertEquals("Kotlin Coroutines", report.document.title)
        assertTrue(report.researchResult.summaryText.contains("structured concurrency"))
        assertTrue(report.triplesLearned >= 1)
        assertTrue(engine.getMetrics().totalUpdates > updatesBefore)
    }

    @Test
    fun refineFromBrowserSnapshot_ingestsDomTextAndRejectsBlankInput() = runBlocking {
        val tool = WebResearchTool()
        val blankRes = tool.refineFromBrowserSnapshot("https://example.org", "Empty", "   \n  ", engine)
        assertTrue(blankRes.isFailure)

        val domText = """
            Browser Rendered Guide
            Transformer architectures use attention heads to capture long-range token dependencies.
            On-device inference improves privacy because user prompts remain stored on local flash memory.
        """.trimIndent()

        val hebbBefore = engine.getHebbianTelemetry().stepsTotal
        val res = tool.refineFromBrowserSnapshot(
            url = "https://example.org/browser-guide",
            title = "Transformer Privacy Guide",
            extractedDomText = domText,
            neuralEngine = engine
        )
        assertTrue(res.isSuccess)
        val report = res.getOrThrow()
        assertEquals("Transformer Privacy Guide", report.document.title)
        assertTrue(report.hebbianStepsAfter > hebbBefore)
        assertTrue(report.triplesLearned >= 1)
    }

    @Test
    fun fetchUrl_httpError_returnsFailureResult() = runBlocking {
        val client = mockHttpClient { request ->
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(404)
                .message("Not Found")
                .body("Not Found".toResponseBody("text/plain".toMediaType()))
                .build()
        }
        val tool = WebResearchTool(httpClient = client)
        val res = tool.fetchUrl("https://example.org/missing")
        assertTrue(res.isFailure)
    }

    private fun mockHttpClient(handler: (okhttp3.Request) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
    }
}
