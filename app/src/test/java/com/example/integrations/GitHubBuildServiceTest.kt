package com.example.integrations

import com.example.ai.v2.NetworkGate
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubBuildServiceTest {

    @Before
    fun openTheGate() {
        NetworkGate.shared.setLocalOnly(false)
    }

    private class Seen {
        var method: String? = null
        var path: String? = null
        var auth: String? = null
        var body: String? = null
    }

    private fun service(seen: Seen, code: Int, json: String): GitHubService {
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            seen.method = request.method
            seen.path = request.url.encodedPath
            seen.auth = request.header("Authorization")
            seen.body = request.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(json.toResponseBody("application/json".toMediaType()))
                .build()
        }).build()
        return GitHubService(baseUrl = "https://mock.github.local/", okHttpClient = client)
    }

    @Test
    fun dispatchWorkflow_postsTheRefWithBearerToken_andSucceedsOn204() = runBlocking {
        val seen = Seen()
        val result = service(seen, 204, "").dispatchWorkflow("octo", "app", "android.yml", "main", "ghp_secret")
        assertTrue("dispatch should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals("POST", seen.method)
        assertEquals("/repos/octo/app/actions/workflows/android.yml/dispatches", seen.path)
        assertEquals("Bearer ghp_secret", seen.auth)
        assertEquals("{\"ref\":\"main\"}", seen.body)
    }

    @Test
    fun dispatchWorkflow_explainsA422() = runBlocking {
        val seen = Seen()
        val result = service(seen, 422, "{\"message\":\"Workflow does not have 'workflow_dispatch' trigger\"}")
            .dispatchWorkflow("octo", "app", "ci.yml", "main", "t")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("workflow_dispatch"))
    }

    @Test
    fun dispatchWorkflow_explainsA403AsAMissingPermission() = runBlocking {
        val seen = Seen()
        val result = service(seen, 403, "{\"message\":\"Resource not accessible by personal access token\"}")
            .dispatchWorkflow("octo", "app", "ci.yml", "main", "t")
        assertTrue(result.exceptionOrNull()!!.message!!.contains("Actions: Read and write"))
    }

    @Test
    fun listRunArtifacts_parsesNamesSizesAndExpiry() = runBlocking {
        val seen = Seen()
        val json = """
            {"total_count":2,"artifacts":[
              {"id":11,"name":"sarah-ai-debug-apk","size_in_bytes":80400000,"expired":false},
              {"id":12,"name":"sarah-ai-test-reports","size_in_bytes":100000,"expired":true}
            ]}
        """.trimIndent()
        val result = service(seen, 200, json).listRunArtifacts("octo", "app", 4242L, "t")
        val artifacts = result.getOrThrow()
        assertEquals("/repos/octo/app/actions/runs/4242/artifacts", seen.path)
        assertEquals(listOf("sarah-ai-debug-apk", "sarah-ai-test-reports"), artifacts.map { it.name })
        assertEquals(80_400_000L, artifacts[0].sizeInBytes)
        assertTrue(artifacts[1].expired)
    }
}
