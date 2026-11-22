package com.example.integrations

data class WebResearchResult(
    val title: String,
    val sourceUrl: String,
    val summaryText: String,
    val wordCount: Int,
    val fetchMs: Long
)

/**
 * Compatibility facade preserving [WebResearchService] callers while delegating HTTP fetching,
 * HTML parsing, and extractive summarization to [WebResearchTool].
 */
class WebResearchService(
    private val tool: WebResearchTool = WebResearchTool()
) {
    suspend fun fetchUrl(url: String): Result<WebResearchResult> =
        tool.fetchUrl(url).map { it.toResearchResult() }

    suspend fun searchLiveKnowledge(query: String): Result<WebResearchResult> =
        tool.searchLiveKnowledge(query).map { it.toResearchResult() }
}
