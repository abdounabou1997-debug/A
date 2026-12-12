package com.example.integrations

import android.util.Base64
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GitHubUserDto(
    val login: String = "",
    val name: String? = null,
    @Json(name = "public_repos") val publicRepos: Int = 0,
    val followers: Int = 0
)

@JsonClass(generateAdapter = true)
data class GitHubRepoDto(
    val id: Long = 0L,
    val name: String = "",
    @Json(name = "full_name") val fullName: String = "",
    val description: String? = null,
    val language: String? = null,
    @Json(name = "stargazers_count") val stars: Int = 0,
    @Json(name = "default_branch") val defaultBranch: String = "main",
    val private: Boolean = false,
    @Json(name = "html_url") val htmlUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubContentDto(
    val name: String = "",
    val path: String = "",
    val type: String = "file", // "file" or "dir"
    val size: Long = 0L,
    val content: String? = null,
    val encoding: String? = null,
    @Json(name = "html_url") val htmlUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubSearchReposResponse(
    @Json(name = "total_count") val totalCount: Int = 0,
    val items: List<GitHubRepoDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubLabelDto(
    val name: String = "",
    val color: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubPullRequestMarkerDto(
    val url: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubIssueDto(
    val id: Long = 0L,
    val number: Int = 0,
    val title: String = "",
    val state: String = "open",
    val user: GitHubUserDto? = null,
    val labels: List<GitHubLabelDto> = emptyList(),
    val comments: Int = 0,
    val body: String? = null,
    @Json(name = "created_at") val createdAt: String = "",
    @Json(name = "updated_at") val updatedAt: String = "",
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "pull_request") val pullRequest: GitHubPullRequestMarkerDto? = null
)

@JsonClass(generateAdapter = true)
data class GitHubPullRequestRefDto(
    val ref: String = "",
    val sha: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubPullRequestDto(
    val id: Long = 0L,
    val number: Int = 0,
    val title: String = "",
    val state: String = "open",
    val draft: Boolean = false,
    val user: GitHubUserDto? = null,
    val head: GitHubPullRequestRefDto? = null,
    val base: GitHubPullRequestRefDto? = null,
    val body: String? = null,
    @Json(name = "created_at") val createdAt: String = "",
    @Json(name = "updated_at") val updatedAt: String = "",
    @Json(name = "merged_at") val mergedAt: String? = null,
    @Json(name = "html_url") val htmlUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubEventActorDto(
    val login: String = "",
    @Json(name = "avatar_url") val avatarUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubEventRepoDto(
    val id: Long = 0L,
    val name: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubCommitAuthorDto(
    val name: String = "",
    val email: String = "",
    val date: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubEventCommitDto(
    val sha: String = "",
    val message: String = "",
    val author: GitHubCommitAuthorDto? = null
)

@JsonClass(generateAdapter = true)
data class GitHubReleaseDto(
    @Json(name = "tag_name") val tagName: String = "",
    val name: String? = null,
    @Json(name = "html_url") val htmlUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubEventPayloadDto(
    val action: String? = null,
    val ref: String? = null,
    @Json(name = "ref_type") val refType: String? = null,
    val size: Int = 0,
    val commits: List<GitHubEventCommitDto> = emptyList(),
    val issue: GitHubIssueDto? = null,
    @Json(name = "pull_request") val pullRequest: GitHubPullRequestDto? = null,
    val release: GitHubReleaseDto? = null
)

@JsonClass(generateAdapter = true)
data class GitHubEventDto(
    val id: String = "",
    val type: String = "",
    val actor: GitHubEventActorDto? = null,
    val repo: GitHubEventRepoDto? = null,
    val payload: GitHubEventPayloadDto? = null,
    @Json(name = "created_at") val createdAt: String = "",
    val public: Boolean = true
)

@JsonClass(generateAdapter = true)
data class GitHubCommitDetailDto(
    val message: String = "",
    val author: GitHubCommitAuthorDto? = null
)

@JsonClass(generateAdapter = true)
data class GitHubCommitEntryDto(
    val sha: String = "",
    val commit: GitHubCommitDetailDto? = null,
    val author: GitHubUserDto? = null,
    @Json(name = "html_url") val htmlUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubStatusCheckDto(
    val context: String = "",
    val state: String = "",
    val description: String? = null,
    @Json(name = "target_url") val targetUrl: String? = null,
    @Json(name = "updated_at") val updatedAt: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubCombinedStatusDto(
    val state: String = "pending",
    @Json(name = "total_count") val totalCount: Int = 0,
    val sha: String = "",
    val statuses: List<GitHubStatusCheckDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubWorkflowRunDto(
    val id: Long = 0L,
    val name: String = "",
    @Json(name = "head_branch") val headBranch: String = "",
    @Json(name = "head_sha") val headSha: String = "",
    val status: String = "",
    val conclusion: String? = null,
    @Json(name = "updated_at") val updatedAt: String = "",
    @Json(name = "html_url") val htmlUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubWorkflowRunsResponse(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "workflow_runs") val workflowRuns: List<GitHubWorkflowRunDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubDispatchRequest(val ref: String)

@JsonClass(generateAdapter = true)
data class GitHubArtifactDto(
    val id: Long = 0L,
    val name: String = "",
    @Json(name = "size_in_bytes") val sizeInBytes: Long = 0L,
    val expired: Boolean = false
)

@JsonClass(generateAdapter = true)
data class GitHubArtifactsResponse(
    @Json(name = "total_count") val totalCount: Int = 0,
    val artifacts: List<GitHubArtifactDto> = emptyList()
)

interface GitHubRestApi {
    @GET("user")
    suspend fun getAuthenticatedUser(
        @Header("Authorization") authHeader: String
    ): GitHubUserDto

    @GET("user/repos")
    suspend fun listUserRepos(
        @Header("Authorization") authHeader: String,
        @Query("sort") sort: String = "updated",
        @Query("per_page") perPage: Int = 30
    ): List<GitHubRepoDto>

    @GET("users/{username}/repos")
    suspend fun listPublicRepos(
        @Path("username") username: String,
        @Query("sort") sort: String = "updated",
        @Query("per_page") perPage: Int = 20
    ): List<GitHubRepoDto>

    @GET("repos/{owner}/{repo}")
    suspend fun getRepository(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): GitHubRepoDto

    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun getRepoContentsList(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("path", encoded = true) path: String = ""
    ): List<GitHubContentDto>

    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun getRepoFile(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("path", encoded = true) path: String
    ): GitHubContentDto

    @GET("search/repositories")
    suspend fun searchRepositories(
        @Header("Authorization") authHeader: String?,
        @Query("q") query: String,
        @Query("per_page") perPage: Int = 10
    ): GitHubSearchReposResponse

    @GET("repos/{owner}/{repo}/issues")
    suspend fun listRepoIssues(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("state") state: String = "open",
        @Query("sort") sort: String = "updated",
        @Query("per_page") perPage: Int = 20
    ): List<GitHubIssueDto>

    @GET("repos/{owner}/{repo}/pulls")
    suspend fun listRepoPullRequests(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("state") state: String = "all",
        @Query("sort") sort: String = "updated",
        @Query("direction") direction: String = "desc",
        @Query("per_page") perPage: Int = 20
    ): List<GitHubPullRequestDto>

    @GET("users/{username}/events")
    suspend fun listUserEvents(
        @Header("Authorization") authHeader: String?,
        @Path("username") username: String,
        @Query("per_page") perPage: Int = 25
    ): List<GitHubEventDto>

    @GET("repos/{owner}/{repo}/events")
    suspend fun listRepoEvents(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 25
    ): List<GitHubEventDto>

    @GET("repos/{owner}/{repo}/commits")
    suspend fun listRepoCommits(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("sha") sha: String? = null,
        @Query("per_page") perPage: Int = 10
    ): List<GitHubCommitEntryDto>

    @GET("repos/{owner}/{repo}/commits/{ref}/status")
    suspend fun getCombinedStatus(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("ref") ref: String
    ): GitHubCombinedStatusDto

    @GET("repos/{owner}/{repo}/actions/runs")
    suspend fun listWorkflowRuns(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 8
    ): GitHubWorkflowRunsResponse

    @POST("repos/{owner}/{repo}/actions/workflows/{workflow}/dispatches")
    suspend fun dispatchWorkflow(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("workflow") workflow: String,
        @Body body: GitHubDispatchRequest
    ): retrofit2.Response<Unit>

    @GET("repos/{owner}/{repo}/actions/runs/{runId}/artifacts")
    suspend fun listRunArtifacts(
        @Header("Authorization") authHeader: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("runId") runId: Long
    ): GitHubArtifactsResponse
}

class GitHubService(
    baseUrl: String = "https://api.github.com/",
    okHttpClient: OkHttpClient? = null
) {
    private val okHttp = (okHttpClient?.newBuilder() ?: OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS))
        .addInterceptor(
            NetworkGate.shared.okHttpInterceptor(
                feature = NetworkFeature.GITHUB,
                extraHeaders = mapOf(
                    "Accept" to "application/vnd.github+json",
                    "User-Agent" to "SarahAI-Android-Platform/2.0"
                )
            )
        )
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val api: GitHubRestApi = Retrofit.Builder()
        .baseUrl(if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/")
        .client(okHttp)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(GitHubRestApi::class.java)

    private fun authHeader(token: String?): String? {
        val clean = token?.trim().orEmpty()
        return if (clean.isNotBlank()) "Bearer $clean" else null
    }

    suspend fun verifyToken(token: String): Result<GitHubUserDto> = withContext(Dispatchers.IO) {
        runCatching {
            val header = authHeader(token) ?: error("GitHub token is empty")
            api.getAuthenticatedUser(header)
        }
    }

    suspend fun listMyRepos(token: String): Result<List<GitHubRepoDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val header = authHeader(token) ?: error("GitHub PAT required to list private/owned repos")
            api.listUserRepos(header)
        }
    }

    suspend fun getRepoMetadata(
        owner: String,
        repo: String,
        token: String? = null
    ): Result<GitHubRepoDto> = withContext(Dispatchers.IO) {
        runCatching {
            api.getRepository(authHeader(token), owner, repo)
        }
    }

    suspend fun searchRepos(query: String, token: String? = null): Result<List<GitHubRepoDto>> =
        withContext(Dispatchers.IO) {
            runCatching {
                api.searchRepositories(authHeader(token), query).items
            }
        }

    suspend fun listDirectory(
        owner: String,
        repo: String,
        path: String = "",
        token: String? = null
    ): Result<List<GitHubContentDto>> = withContext(Dispatchers.IO) {
        runCatching {
            api.getRepoContentsList(authHeader(token), owner, repo, path)
                .sortedWith(compareBy<GitHubContentDto> { it.type != "dir" }.thenBy { it.name })
        }
    }

    suspend fun readFile(
        owner: String,
        repo: String,
        path: String,
        token: String? = null
    ): Result<Pair<GitHubContentDto, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val dto = api.getRepoFile(authHeader(token), owner, repo, path)
            val decoded = if (!dto.content.isNullOrBlank() && dto.encoding == "base64") {
                val cleanB64 = dto.content.replace("\n", "").replace("\r", "")
                String(Base64.decode(cleanB64, Base64.DEFAULT), Charsets.UTF_8)
            } else {
                dto.content.orEmpty()
            }
            dto to decoded
        }
    }

    suspend fun listIssues(
        owner: String,
        repo: String,
        state: String = "open",
        perPage: Int = 20,
        token: String? = null
    ): Result<List<GitHubIssueDto>> = withContext(Dispatchers.IO) {
        runCatching {
            api.listRepoIssues(
                authHeader = authHeader(token),
                owner = owner,
                repo = repo,
                state = state,
                perPage = perPage
            ).filter { it.pullRequest == null }
        }
    }

    suspend fun listPullRequests(
        owner: String,
        repo: String,
        state: String = "all",
        perPage: Int = 20,
        token: String? = null
    ): Result<List<GitHubPullRequestDto>> = withContext(Dispatchers.IO) {
        runCatching {
            api.listRepoPullRequests(
                authHeader = authHeader(token),
                owner = owner,
                repo = repo,
                state = state,
                perPage = perPage
            )
        }
    }

    suspend fun listUserEvents(
        username: String,
        perPage: Int = 25,
        token: String? = null
    ): Result<List<GitHubEventDto>> = withContext(Dispatchers.IO) {
        runCatching {
            api.listUserEvents(
                authHeader = authHeader(token),
                username = username.trim(),
                perPage = perPage
            )
        }
    }

    suspend fun listRepoEvents(
        owner: String,
        repo: String,
        perPage: Int = 25,
        token: String? = null
    ): Result<List<GitHubEventDto>> = withContext(Dispatchers.IO) {
        runCatching {
            api.listRepoEvents(
                authHeader = authHeader(token),
                owner = owner.trim(),
                repo = repo.trim(),
                perPage = perPage
            )
        }
    }

    suspend fun listCommits(
        owner: String,
        repo: String,
        sha: String? = null,
        perPage: Int = 10,
        token: String? = null
    ): Result<List<GitHubCommitEntryDto>> = withContext(Dispatchers.IO) {
        runCatching {
            api.listRepoCommits(
                authHeader = authHeader(token),
                owner = owner.trim(),
                repo = repo.trim(),
                sha = sha?.takeIf { it.isNotBlank() },
                perPage = perPage
            )
        }
    }

    suspend fun getCombinedCommitStatus(
        owner: String,
        repo: String,
        ref: String,
        token: String? = null
    ): Result<GitHubCombinedStatusDto> = withContext(Dispatchers.IO) {
        runCatching {
            api.getCombinedStatus(
                authHeader = authHeader(token),
                owner = owner.trim(),
                repo = repo.trim(),
                ref = ref.trim()
            )
        }
    }

    /** Starts a workflow_dispatch run on GitHub's Linux runners. Needs a token with Actions: write. */
    suspend fun dispatchWorkflow(
        owner: String,
        repo: String,
        workflow: String,
        ref: String,
        token: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val response = api.dispatchWorkflow(
                authHeader = authHeader(token),
                owner = owner.trim(),
                repo = repo.trim(),
                workflow = workflow.trim(),
                body = GitHubDispatchRequest(ref.trim())
            )
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    GitHubBuilds.explainDispatchFailure(response.code(), response.errorBody()?.string())
                )
            }
        }
    }

    suspend fun listRunArtifacts(
        owner: String,
        repo: String,
        runId: Long,
        token: String? = null
    ): Result<List<GitHubArtifactDto>> = withContext(Dispatchers.IO) {
        runCatching {
            api.listRunArtifacts(
                authHeader = authHeader(token),
                owner = owner.trim(),
                repo = repo.trim(),
                runId = runId
            ).artifacts
        }
    }

    suspend fun listWorkflowRuns(
        owner: String,
        repo: String,
        perPage: Int = 8,
        token: String? = null
    ): Result<List<GitHubWorkflowRunDto>> = withContext(Dispatchers.IO) {
        runCatching {
            api.listWorkflowRuns(
                authHeader = authHeader(token),
                owner = owner.trim(),
                repo = repo.trim(),
                perPage = perPage
            ).workflowRuns
        }
    }

    fun analyzeCodeStructure(fileName: String, sourceCode: String): String {
        val lines = sourceCode.lines()
        val nonBlank = lines.count { it.isNotBlank() }
        val classes = Regex("\\b(class|interface|object|struct|def|function)\\s+([A-Za-z0-9_]+)")
            .findAll(sourceCode).map { "${it.groupValues[1]} ${it.groupValues[2]}" }.distinct().take(12).toList()
        val functions = Regex("\\b(fun|def|fn|func)\\s+([A-Za-z0-9_]+)")
            .findAll(sourceCode).map { it.groupValues[2] }.distinct().take(16).toList()
        val todos = lines.count { it.contains("TODO", ignoreCase = true) || it.contains("FIXME", ignoreCase = true) }

        return buildString {
            appendLine("Code Telemetry for `$fileName`:")
            appendLine("• Total lines: ${lines.size} ($nonBlank non-blank)")
            if (classes.isNotEmpty()) appendLine("• Types/Modules: ${classes.joinToString(", ")}")
            if (functions.isNotEmpty()) appendLine("• Functions: ${functions.joinToString(", ")}")
            if (todos > 0) appendLine("• Pending TODO/FIXME markers: $todos")
        }
    }
}
