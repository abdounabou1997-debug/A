package com.example.integrations

import com.example.ai.CognitiveExpert
import com.example.ai.ModelWorkspaceMetrics
import com.example.ai.SarahNeuralEngine
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.ln

data class ParsedWebDocument(
    val title: String,
    val sourceUrl: String,
    val metaDescription: String,
    val headings: List<String>,
    val summaryBullets: List<String>,
    val summaryText: String,
    val rawTextExcerpt: String,
    val wordCount: Int,
    val fetchMs: Long,
    val links: List<String> = emptyList()
) {
    fun toResearchResult(): WebResearchResult = WebResearchResult(
        title = title,
        sourceUrl = sourceUrl,
        summaryText = summaryText,
        wordCount = wordCount,
        fetchMs = fetchMs
    )
}

data class WebRefinementReport(
    val document: ParsedWebDocument,
    val researchResult: WebResearchResult,
    val triplesLearned: Int,
    val hebbianStepsAfter: Long,
    val lossBefore: Float,
    val lossAfter: Float,
    val metricsAfter: ModelWorkspaceMetrics?
)

/**
 * HTTP + Browser DOM web research pipeline that fetches live web documents or search abstracts,
 * strips HTML/script noise, generates TF-IDF + positional extractive summaries, and feeds the
 * summarized knowledge into [SarahNeuralEngine] for Knowledge Graph, Hebbian, and MLP refinement.
 */
class WebResearchTool(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val wikipediaBaseUrl: String = "https://en.wikipedia.org",
    private val duckDuckGoBaseUrl: String = "https://api.duckduckgo.com"
) {

    suspend fun fetchUrl(url: String, queryHint: String? = null): Result<ParsedWebDocument> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(NetworkGate.shared.checkAllowed(NetworkFeature.WEB)) {
                    "Web Research blocked: Local-Only Privacy Mode is active (0 bytes sent)."
                }
                val start = System.currentTimeMillis()
                val normalizedUrl = normalizeWebUrl(url)
                val request = Request.Builder()
                    .url(normalizedUrl)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/json,text/plain;q=0.9,*/*;q=0.5")
                    .build()
                NetworkGate.shared.recordBytesSent(NetworkFeature.WEB, normalizedUrl.length.toLong() + 180L)

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("HTTP ${response.code}: ${response.message}")
                    }
                    val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                    val rawBody = response.body?.string().orEmpty().take(MAX_RAW_BODY_CHARS)
                    val resolvedUrl = response.request.url.toString()
                    val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)

                    if (contentType.contains("application/json") ||
                        contentType.contains("text/plain") ||
                        (!rawBody.contains("<html", ignoreCase = true) && !rawBody.contains("<p", ignoreCase = true) && !rawBody.contains("<body", ignoreCase = true))
                    ) {
                        parsePlainOrJsonDocument(rawBody, contentType, resolvedUrl, queryHint, elapsed)
                    } else {
                        parseHtmlDocument(rawBody, resolvedUrl, queryHint, elapsed)
                    }
                }
            }
        }

    suspend fun searchLiveKnowledge(query: String): Result<ParsedWebDocument> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(NetworkGate.shared.checkAllowed(NetworkFeature.WEB)) {
                    "Web Research blocked: Local-Only Privacy Mode is active (0 bytes sent)."
                }
                val start = System.currentTimeMillis()
                val cleanQuery = query.trim()
                require(cleanQuery.isNotBlank()) { "Search query must not be blank." }
                val encoded = URLEncoder.encode(cleanQuery, "UTF-8")

                val wikiSearchUrl =
                    "${wikipediaBaseUrl.trimEnd('/')}/w/api.php?action=opensearch&search=$encoded&limit=3&format=json"
                val searchReq = Request.Builder()
                    .url(wikiSearchUrl)
                    .header("User-Agent", USER_AGENT)
                    .build()
                NetworkGate.shared.recordBytesSent(NetworkFeature.WEB, wikiSearchUrl.length.toLong() + 160L)

                val bodyChunks = mutableListOf<String>()
                val relatedHeadings = mutableListOf<String>()
                var topTitle = "Web Research: $cleanQuery"
                var topUrl = "${wikipediaBaseUrl.trimEnd('/')}/wiki/Special:Search?search=$encoded"

                runCatching {
                    httpClient.newCall(searchReq).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val body = resp.body?.string().orEmpty()
                        val arr = JSONArray(body)
                        val titles = arr.optJSONArray(1)
                        val descriptions = arr.optJSONArray(2)
                        val urls = arr.optJSONArray(3)
                        if (titles != null && titles.length() > 0 && urls != null && urls.length() > 0) {
                            topTitle = titles.optString(0).ifBlank { topTitle }
                            topUrl = urls.optString(0, topUrl)
                            for (i in 0 until titles.length()) {
                                val t = titles.optString(i)
                                if (t.isNotBlank()) relatedHeadings.add(t)
                                val d = descriptions?.optString(i).orEmpty()
                                if (d.isNotBlank()) bodyChunks.add(d)
                            }
                            val summarySlug = URLEncoder.encode(topTitle.replace(" ", "_"), "UTF-8")
                            val sumUrl = "${wikipediaBaseUrl.trimEnd('/')}/api/rest_v1/page/summary/$summarySlug"
                            val sumReq = Request.Builder()
                                .url(sumUrl)
                                .header("User-Agent", USER_AGENT)
                                .build()
                            runCatching {
                                httpClient.newCall(sumReq).execute().use { sumResp ->
                                    if (sumResp.isSuccessful) {
                                        val json = JSONObject(sumResp.body?.string().orEmpty())
                                        val extract = json.optString("extract")
                                        val description = json.optString("description")
                                        if (description.isNotBlank()) bodyChunks.add(0, "$topTitle: $description.")
                                        if (extract.isNotBlank()) bodyChunks.add(0, extract)
                                    }
                                }
                            }
                        }
                    }
                }

                if (bodyChunks.isEmpty()) {
                    val ddgUrl = "${duckDuckGoBaseUrl.trimEnd('/')}/?q=$encoded&format=json&no_html=1&skip_disambig=1"
                    val ddgReq = Request.Builder()
                        .url(ddgUrl)
                        .header("User-Agent", USER_AGENT)
                        .build()
                    runCatching {
                        httpClient.newCall(ddgReq).execute().use { ddgResp ->
                            if (!ddgResp.isSuccessful) return@use
                            val json = JSONObject(ddgResp.body?.string().orEmpty())
                            val heading = json.optString("Heading")
                            val abstractText = json.optString("AbstractText")
                            val abstractUrl = json.optString("AbstractURL")
                            if (heading.isNotBlank()) topTitle = heading
                            if (abstractText.isNotBlank()) bodyChunks.add(abstractText)
                            if (abstractUrl.isNotBlank()) topUrl = abstractUrl
                            val topics = json.optJSONArray("RelatedTopics")
                            if (topics != null) {
                                for (i in 0 until minOf(4, topics.length())) {
                                    val obj = topics.optJSONObject(i) ?: continue
                                    val txt = obj.optString("Text")
                                    if (txt.isNotBlank()) bodyChunks.add(txt)
                                }
                            }
                        }
                    }
                }

                val combined = bodyChunks.joinToString("\n\n").trim().ifBlank {
                    "No direct encyclopedic abstract returned for \"$cleanQuery\". Provide an HTTPS URL or open the Browser tool to ingest a specific page."
                }
                val bullets = summarizeExtractive(combined, queryHint = cleanQuery, maxSentences = 5)
                val summaryText = buildStructuredSummary(
                    title = topTitle,
                    metaDescription = "",
                    bullets = bullets,
                    headings = relatedHeadings,
                    fallbackBody = combined
                )
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)

                ParsedWebDocument(
                    title = topTitle,
                    sourceUrl = topUrl,
                    metaDescription = "",
                    headings = relatedHeadings,
                    summaryBullets = bullets,
                    summaryText = summaryText,
                    rawTextExcerpt = combined.take(6000),
                    wordCount = summaryText.split(Regex("\\s+")).count { it.isNotBlank() },
                    fetchMs = elapsed
                )
            }
        }

    /**
     * Fetches and parses a URL or live topic query, then refines [neuralEngine] using the
     * summarized output (Knowledge Graph triples, Hebbian plasticity, and MLP routing weights).
     */
    suspend fun fetchAndRefine(
        urlOrQuery: String,
        neuralEngine: SarahNeuralEngine,
        triggerTraining: Boolean = true
    ): Result<WebRefinementReport> {
        val clean = urlOrQuery.trim()
        if (clean.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter a URL or research topic."))
        }
        val isUrl = looksLikeUrl(clean)
        val fetchRes = if (isUrl) {
            fetchUrl(clean)
        } else {
            searchLiveKnowledge(clean)
        }
        return fetchRes.map { doc ->
            refineEngineWithDocument(
                document = doc,
                neuralEngine = neuralEngine,
                triggerTraining = triggerTraining
            )
        }
    }

    /**
     * Parses visible text captured from the in-app WebView browser interface and feeds the
     * summarized output directly into [neuralEngine] for on-device model refinement.
     */
    suspend fun refineFromBrowserSnapshot(
        url: String,
        title: String,
        extractedDomText: String,
        neuralEngine: SarahNeuralEngine,
        triggerTraining: Boolean = true
    ): Result<WebRefinementReport> = runCatching {
        val start = System.currentTimeMillis()
        val cleanDom = extractedDomText
            .replace(Regex("[ \\t]+"), " ")
            .lines()
            .map { it.trim() }
            .filter { it.length > 2 }
            .joinToString("\n")
            .take(MAX_CLEAN_TEXT_CHARS)
        require(cleanDom.isNotBlank()) { "Browser page has no readable text to parse." }

        val cleanTitle = title.trim().ifBlank { normalizeWebUrl(url) }.take(160)
        val bullets = summarizeExtractive(cleanDom, maxSentences = 5)
        val summaryText = buildStructuredSummary(
            title = cleanTitle,
            metaDescription = "",
            bullets = bullets,
            headings = emptyList(),
            fallbackBody = cleanDom
        )
        val doc = ParsedWebDocument(
            title = cleanTitle,
            sourceUrl = normalizeWebUrl(url),
            metaDescription = "",
            headings = emptyList(),
            summaryBullets = bullets,
            summaryText = summaryText,
            rawTextExcerpt = cleanDom.take(6000),
            wordCount = summaryText.split(Regex("\\s+")).count { it.isNotBlank() },
            fetchMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
        refineEngineWithDocument(
            document = doc,
            neuralEngine = neuralEngine,
            triggerTraining = triggerTraining
        )
    }

    /**
     * Feeds a [ParsedWebDocument]'s summarized output into [neuralEngine] via:
     * 1. Symbolic Knowledge Graph & Markov trigram ingestion (`learnFromText`)
     * 2. Oja + BCM + 3-factor Hebbian plasticity (`triggerHebbianLearning`)
     * 3. Supervised MLP routing weight refinement (`updateWeights`)
     */
    suspend fun refineEngineWithDocument(
        document: ParsedWebDocument,
        neuralEngine: SarahNeuralEngine,
        triggerTraining: Boolean = true
    ): WebRefinementReport {
        neuralEngine.ensureInitialized()
        val metricsBefore = runCatching { neuralEngine.getMetrics() }.getOrNull()
        val lossBefore = metricsBefore?.lastTrainingLoss ?: 0f

        val safeSubject = sanitizeTripleSubject(document.title)
        val rawTopicDetail = document.headings
            .firstOrNull { !it.equals(document.title, ignoreCase = true) }
            ?: document.headings.firstOrNull()
            ?: document.metaDescription.ifBlank {
                document.summaryBullets.firstOrNull().orEmpty()
            }.ifBlank { document.rawTextExcerpt }
        val cleanTopicDetail = rawTopicDetail
            .replace(Regex("[.!?\\n\\r]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .let { truncateAtWordBoundary(it, 82) }

        val refinementCorpus = buildString {
            if (safeSubject.length >= 2 && cleanTopicDetail.length >= 4) {
                appendLine("$safeSubject supports $cleanTopicDetail.")
            }
            if (document.metaDescription.isNotBlank()) {
                appendLine(document.metaDescription)
            }
            document.summaryBullets.forEach { bullet ->
                val cleanBullet = bullet.removePrefix("•").removePrefix("-").trim()
                if (cleanBullet.isNotBlank()) {
                    appendLine(cleanBullet)
                }
            }
            if (document.rawTextExcerpt.isNotBlank()) {
                appendLine(document.rawTextExcerpt.take(2400))
            }
        }.trim().take(6000)

        val triplesLearned = neuralEngine.learnFromText(refinementCorpus, source = "web")

        val hebbianPrompt = "web research ${document.title} ${document.summaryBullets.firstOrNull().orEmpty()}"
            .take(400)
        val hebbianTelemetry = neuralEngine.triggerHebbianLearning(
            text = hebbianPrompt,
            expert = CognitiveExpert.WEB_RESEARCH,
            reward = 0.88f
        )

        var lossAfter = lossBefore
        if (triggerTraining) {
            lossAfter = neuralEngine.updateWeights(
                input = hebbianPrompt,
                targetExpert = CognitiveExpert.WEB_RESEARCH,
                positive = true
            )
            // Reinforce top summary sentences so future recall aligns with fetched domain terms
            document.summaryBullets.take(2).forEach { bullet ->
                if (bullet.length >= 16) {
                    lossAfter = neuralEngine.updateWeights(
                        input = "research fetch web $bullet".take(240),
                        targetExpert = CognitiveExpert.WEB_RESEARCH,
                        positive = true
                    )
                }
            }
        }

        val metricsAfter = runCatching { neuralEngine.getMetrics() }.getOrNull()
        return WebRefinementReport(
            document = document,
            researchResult = document.toResearchResult(),
            triplesLearned = triplesLearned,
            hebbianStepsAfter = hebbianTelemetry.stepsTotal,
            lossBefore = lossBefore,
            lossAfter = lossAfter,
            metricsAfter = metricsAfter
        )
    }

    internal fun parseHtmlDocument(
        rawHtml: String,
        sourceUrl: String,
        queryHint: String? = null,
        fetchMs: Long = 1L
    ): ParsedWebDocument {
        val title = extractHtmlTitle(rawHtml).ifBlank { sourceUrl }
        val metaDescription = extractMetaDescription(rawHtml)
        val headings = extractHeadings(rawHtml)
        val links = extractLinks(rawHtml)

        // Prefer <main> or <article> region if substantive; fallback to full cleaned body
        val primaryRegion = extractPrimaryRegionHtml(rawHtml)
        val bodyText = stripHtmlToCleanText(primaryRegion).ifBlank { stripHtmlToCleanText(rawHtml) }
            .take(MAX_CLEAN_TEXT_CHARS)

        val enrichmentText = listOf(metaDescription, bodyText)
            .filter { it.isNotBlank() }
            .joinToString("\n")
        val bullets = summarizeExtractive(enrichmentText, queryHint = queryHint, maxSentences = 5)
        val summaryText = buildStructuredSummary(
            title = title,
            metaDescription = metaDescription,
            bullets = bullets,
            headings = headings,
            fallbackBody = bodyText
        )

        return ParsedWebDocument(
            title = title,
            sourceUrl = sourceUrl,
            metaDescription = metaDescription,
            headings = headings,
            summaryBullets = bullets,
            summaryText = summaryText,
            rawTextExcerpt = bodyText.take(6000),
            wordCount = summaryText.split(Regex("\\s+")).count { it.isNotBlank() },
            fetchMs = fetchMs,
            links = links
        )
    }

    internal fun parsePlainOrJsonDocument(
        rawBody: String,
        contentType: String,
        sourceUrl: String,
        queryHint: String? = null,
        fetchMs: Long = 1L
    ): ParsedWebDocument {
        val normalized = if (contentType.contains("json") || rawBody.trimStart().startsWith("{")) {
            extractTextFromJson(rawBody)
        } else {
            rawBody
        }.take(MAX_CLEAN_TEXT_CHARS)

        val title = sourceUrl.substringAfterLast('/').ifBlank { sourceUrl }.take(120)
        val bullets = summarizeExtractive(normalized, queryHint = queryHint, maxSentences = 5)
        val summaryText = buildStructuredSummary(
            title = title,
            metaDescription = "",
            bullets = bullets,
            headings = emptyList(),
            fallbackBody = normalized
        )
        return ParsedWebDocument(
            title = title,
            sourceUrl = sourceUrl,
            metaDescription = "",
            headings = emptyList(),
            summaryBullets = bullets,
            summaryText = summaryText,
            rawTextExcerpt = normalized.take(6000),
            wordCount = summaryText.split(Regex("\\s+")).count { it.isNotBlank() },
            fetchMs = fetchMs
        )
    }

    internal fun summarizeExtractive(
        text: String,
        queryHint: String? = null,
        maxSentences: Int = 5
    ): List<String> {
        val rawSentences = text
            .replace("\r\n", "\n")
            .split(Regex("(?<=[.!?])\\s+|\\n+"))
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { s ->
                s.length >= 24 && s.length <= 420 && s.count { ch -> ch.isLetter() } >= 12
            }
            .distinct()

        if (rawSentences.isEmpty()) {
            return text.lines()
                .map { it.trim() }
                .filter { it.length >= 8 }
                .distinct()
                .take(maxSentences)
        }
        if (rawSentences.size <= maxSentences) {
            return rawSentences
        }

        val tokenFreq = mutableMapOf<String, Int>()
        val queryTokens = queryHint?.lowercase(Locale.US)
            ?.split(Regex("[^a-z0-9]+"))
            ?.filter { it.length >= 3 }
            ?.toSet()
            .orEmpty()

        rawSentences.forEach { sentence ->
            tokenizeMeaningful(sentence).forEach { tok ->
                tokenFreq[tok] = (tokenFreq[tok] ?: 0) + 1
            }
        }
        val docSize = rawSentences.size.toDouble().coerceAtLeast(1.0)
        val scored = rawSentences.mapIndexed { idx, sentence ->
            val words = tokenizeMeaningful(sentence)
            if (words.isEmpty()) {
                IndexedSentence(idx, sentence, 0.0)
            } else {
                var tfScore = 0.0
                for (w in words) {
                    val freq = tokenFreq[w] ?: 1
                    tfScore += ln(1.0 + freq.toDouble())
                }
                val normalizedTf = tfScore / (words.size.toDouble().coerceAtLeast(4.0))
                val positionBonus = 1.0 + (0.35 * (1.0 - idx.toDouble() / docSize))
                val queryOverlap = if (queryTokens.isEmpty()) 0.0 else {
                    val hits = words.count { it in queryTokens }
                    hits * 0.45
                }
                val lengthSweetSpot = if (words.size in 8..32) 1.15 else 0.95
                IndexedSentence(idx, sentence, (normalizedTf * positionBonus * lengthSweetSpot) + queryOverlap)
            }
        }

        return scored
            .sortedByDescending { it.score }
            .take(maxSentences)
            .sortedBy { it.originalIndex }
            .map { it.sentence }
    }

    private data class IndexedSentence(
        val originalIndex: Int,
        val sentence: String,
        val score: Double
    )

    private fun tokenizeMeaningful(sentence: String): List<String> {
        return sentence.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in STOP_WORDS }
    }

    private fun buildStructuredSummary(
        title: String,
        metaDescription: String,
        bullets: List<String>,
        headings: List<String>,
        fallbackBody: String
    ): String = buildString {
        if (metaDescription.isNotBlank()) {
            appendLine(metaDescription)
            appendLine()
        }
        if (bullets.isNotEmpty()) {
            bullets.forEach { b -> appendLine("• $b") }
        } else {
            appendLine(fallbackBody.take(1600))
        }
        if (headings.isNotEmpty()) {
            appendLine()
            append("Key topics: ${headings.take(6).joinToString(" • ")}")
        }
        if (isBlank()) {
            append(title)
        }
    }.trim().take(6000)

    private fun extractPrimaryRegionHtml(html: String): String {
        val articleMatch = Regex("<(article|main)\\b[^>]*>(.*?)</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)
        val region = articleMatch?.groupValues?.get(2)
        if (!region.isNullOrBlank() && region.length >= 180) {
            return region
        }
        val bodyMatch = Regex("<body\\b[^>]*>(.*?)</body>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)
        return bodyMatch?.groupValues?.get(1) ?: html
    }

    private fun extractHtmlTitle(html: String): String {
        val match = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)
        return decodeHtmlEntities(match?.groupValues?.get(1).orEmpty())
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(160)
    }

    private fun extractMetaDescription(html: String): String {
        val patternA = Regex(
            "<meta[^>]+name=[\"']description[\"'][^>]+content=[\"'](.*?)[\"'][^>]*>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val patternB = Regex(
            "<meta[^>]+content=[\"'](.*?)[\"'][^>]+name=[\"']description[\"'][^>]*>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val raw = (patternA.find(html) ?: patternB.find(html))?.groupValues?.get(1).orEmpty()
        return decodeHtmlEntities(raw).replace(Regex("\\s+"), " ").trim().take(400)
    }

    private fun extractHeadings(html: String): List<String> {
        return Regex("<h[1-3][^>]*>(.*?)</h[1-3]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(html)
            .map { m ->
                decodeHtmlEntities(m.groupValues[1].replace(Regex("<[^>]+>"), " "))
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
            .filter { it.length in 3..120 }
            .distinct()
            .take(10)
            .toList()
    }

    private fun extractLinks(html: String): List<String> {
        return Regex("href=[\"'](https?://[^\"'\\s>]+)[\"']", RegexOption.IGNORE_CASE)
            .findAll(html)
            .map { it.groupValues[1] }
            .distinct()
            .take(12)
            .toList()
    }

    private fun stripHtmlToCleanText(html: String): String {
        var text = html
        listOf("script", "style", "noscript", "svg", "nav", "footer", "aside").forEach { tag ->
            text = text.replace(
                Regex("<$tag\\b[^>]*>.*?</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
                " "
            )
        }
        text = text.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), " ")
        text = text.replace(Regex("</?(p|div|section|article|h1|h2|h3|h4|li|tr|br|blockquote)[^>]*>", RegexOption.IGNORE_CASE), "\n")
        text = text.replace(Regex("<[^>]+>"), " ")
        text = decodeHtmlEntities(text)
        return text.lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length > 2 }
            .joinToString("\n")
    }

    private fun extractTextFromJson(rawJson: String): String {
        val trimmed = rawJson.trim()
        return runCatching {
            val sb = StringBuilder()
            fun collectStrings(v: Any?) {
                when (v) {
                    is JSONObject -> {
                        val keys = v.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            collectStrings(v.opt(k))
                        }
                    }
                    is JSONArray -> {
                        for (i in 0 until v.length()) {
                            collectStrings(v.opt(i))
                        }
                    }
                    is String -> if (v.length >= 6 && !v.startsWith("http")) sb.appendLine(v)
                }
            }
            if (trimmed.startsWith("[")) collectStrings(JSONArray(trimmed))
            else collectStrings(JSONObject(trimmed))
            sb.toString().trim().ifBlank { rawJson }
        }.getOrDefault(rawJson)
    }

    private fun decodeHtmlEntities(input: String): String {
        var out = input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&rsquo;", "'")
            .replace("&lsquo;", "'")
            .replace("&rdquo;", "\"")
            .replace("&ldquo;", "\"")
        out = Regex("&#(\\d+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }
        out = Regex("&#x([0-9a-fA-F]+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
        return out
    }

    private fun sanitizeTripleSubject(rawTitle: String): String {
        val cleaned = rawTitle
            .replace(Regex("[^A-Za-z0-9_\\- ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val bounded = truncateAtWordBoundary(cleaned, 26)
        return if (bounded.length >= 2) bounded else "Web research"
    }

    private fun truncateAtWordBoundary(input: String, maxLen: Int): String {
        val trimmed = input.trim()
        if (trimmed.length <= maxLen) return trimmed
        val cut = trimmed.substring(0, maxLen)
        val lastSpace = cut.lastIndexOf(' ')
        return if (lastSpace >= 4) cut.substring(0, lastSpace).trim() else cut.trim()
    }

    companion object {
        private const val USER_AGENT = "SarahAI-WebResearchTool/1.0 (Android)"
        private const val MAX_RAW_BODY_CHARS = 250_000
        private const val MAX_CLEAN_TEXT_CHARS = 18_000

        private val STOP_WORDS = setOf(
            "the", "and", "for", "that", "with", "this", "from", "are", "was", "were",
            "have", "has", "had", "not", "but", "what", "when", "where", "which", "who",
            "will", "would", "could", "should", "into", "about", "than", "then", "also",
            "their", "there", "these", "those", "been", "being", "more", "most", "such"
        )

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor(NetworkGate.shared.okHttpInterceptor(NetworkFeature.WEB))
            .build()

        fun looksLikeUrl(input: String): Boolean {
            val clean = input.trim()
            if (clean.contains(" ")) return false
            return clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("https://", ignoreCase = true) ||
                Regex("^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$").matches(clean)
        }

        fun normalizeWebUrl(url: String): String {
            val clean = url.trim()
            return if (clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("https://", ignoreCase = true)
            ) {
                clean
            } else {
                "https://$clean"
            }
        }
    }
}
