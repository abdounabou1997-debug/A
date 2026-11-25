package com.example.integrations

import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class TorProxyStatus(val label: String) {
    UNCHECKED("UNCHECKED"),
    CONNECTED("TOR SOCKS5 ONLINE"),
    OFFLINE("TOR PROXY OFFLINE")
}

data class OnionExtractedSkill(
    val name: String,
    val domain: String,
    val promptTemplate: String
)

data class OnionCrawlReport(
    val url: String,
    val title: String,
    val summary: String,
    val extractedFacts: List<String>,
    val extractedSkills: List<OnionExtractedSkill>,
    val sanitizedBytes: Int,
    val fetchMs: Long,
    val proxyUsed: String,
    val safetyChecksPassed: Boolean,
    val statusNote: String
)

data class ShadowSarahState(
    val isSummoned: Boolean = false,
    val isBrowsing: Boolean = false,
    val proxyStatus: TorProxyStatus = TorProxyStatus.UNCHECKED,
    val proxyHost: String = "127.0.0.1",
    val proxyPort: Int = 9050,
    val lastReport: OnionCrawlReport? = null,
    val history: List<OnionCrawlReport> = emptyList(),
    val totalFactsCollected: Int = 0,
    val totalSkillsAcquired: Int = 0,
    val error: String? = null
)

/**
 * Shadow Sarah (Sarah-Noir) safe & anonymous `.onion` research client.
 *
 * Routes exclusively through a local Tor/Orbot SOCKS5 proxy (default `127.0.0.1:9050`),
 * enforces strict `.onion` hostname validation, disables cookies & clearnet redirects,
 * strips all scripts/forms/iframes via Jsoup, and extracts only benign technical/educational
 * knowledge and skill descriptors.
 */
class OnionResearchAgent(
    private val clientFactory: (host: String, port: Int) -> OkHttpClient = { host, port ->
        buildTorSocksClient(host, port)
    }
) {
    companion object {
        private val ONION_V3_HOST_REGEX = Regex("^[a-z2-7]{56}\\.onion$", RegexOption.IGNORE_CASE)
        private val ONION_ANY_HOST_REGEX = Regex("^[a-z2-7]{16,56}\\.onion$", RegexOption.IGNORE_CASE)
        private const val TOR_BROWSER_UA =
            "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0"

        private val BLOCKED_SAFETY_TERMS = listOf(
            "ransomware", "malware", "exploit kit", "carding", "stolen credit",
            "botnet", "phishing kit", "illegal drugs", "weapons market"
        )

        fun buildTorSocksClient(proxyHost: String, proxyPort: Int): OkHttpClient {
            val proxy = Proxy(
                Proxy.Type.SOCKS,
                InetSocketAddress.createUnresolved(proxyHost, proxyPort)
            )
            return OkHttpClient.Builder()
                .proxy(proxy)
                .followRedirects(false)
                .followSslRedirects(false)
                .addInterceptor(NetworkGate.shared.okHttpInterceptor(NetworkFeature.TOR_ONION))
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .build()
        }

        /**
         * Validates that a URL targets a genuine `.onion` hidden service and normalizes its scheme.
         * Returns null if the URL is invalid or points to a clearnet domain.
         */
        fun normalizeAndValidateOnionUrl(rawInput: String): String? {
            val trimmed = rawInput.trim()
            if (trimmed.isBlank()) return null
            val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "http://$trimmed"
            }
            val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
            val host = uri.host?.lowercase(Locale.US) ?: return null
            val isValidOnion = ONION_V3_HOST_REGEX.matches(host) || ONION_ANY_HOST_REGEX.matches(host)
            if (!isValidOnion) return null
            return uri.toASCIIString()
        }

        /**
         * Pure static HTML sanitizer & safe knowledge/skill extractor (Zero-JS, strips scripts/iframes/forms).
         */
        fun sanitizeAndExtract(
            url: String,
            rawHtml: String,
            fetchMs: Long,
            proxyUsed: String
        ): OnionCrawlReport {
            val titleMatch = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(rawHtml)
            val title = decodeHtmlEntities(titleMatch?.groupValues?.getOrNull(1).orEmpty())
                .replace(Regex("\\s+"), " ")
                .trim()
                .ifBlank {
                    runCatching { URI(url).host }.getOrNull() ?: "Onion Hidden Service"
                }.take(100)

            val strippedActive = rawHtml
                .replace(Regex("<(script|style|noscript|iframe|object|embed|form)[^>]*>.*?</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
                .replace(Regex("<(iframe|object|embed|input|meta)[^>]*/?>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<[^>]+>"), " ")
            val rawText = decodeHtmlEntities(strippedActive)
                .replace(Regex("\\s+"), " ")
                .trim()
            val lowered = rawText.lowercase(Locale.US)
            val flagged = BLOCKED_SAFETY_TERMS.any { lowered.contains(it) }
            if (flagged) {
                return OnionCrawlReport(
                    url = url,
                    title = title,
                    summary = "Blocked by Shadow Sarah safety filter: unsafe content detected and discarded.",
                    extractedFacts = emptyList(),
                    extractedSkills = emptyList(),
                    sanitizedBytes = 0,
                    fetchMs = fetchMs,
                    proxyUsed = proxyUsed,
                    safetyChecksPassed = false,
                    statusNote = "Content discarded by zero-trust safety filter"
                )
            }

            val sentences = rawText
                .split(Regex("(?<=[.!?])\\s+"))
                .map { it.trim() }
                .filter { it.length in 24..240 }
                .distinct()
                .take(8)

            val summary = sentences.take(2).joinToString(" ").ifBlank {
                rawText.take(220).ifBlank { "Static onion page parsed with zero scripts executed." }
            }

            val skills = extractCandidateSkills(title, rawText)
            return OnionCrawlReport(
                url = url,
                title = title,
                summary = summary,
                extractedFacts = sentences,
                extractedSkills = skills,
                sanitizedBytes = rawText.toByteArray(Charsets.UTF_8).size,
                fetchMs = fetchMs,
                proxyUsed = proxyUsed,
                safetyChecksPassed = true,
                statusNote = "Zero-JS sanitized • ${sentences.size} facts • ${skills.size} skills extracted"
            )
        }

        private fun extractCandidateSkills(title: String, cleanText: String): List<OnionExtractedSkill> {
            val lower = "$title $cleanText".lowercase(Locale.US)
            val found = mutableListOf<OnionExtractedSkill>()
            val keywordSkills = listOf(
                Triple(listOf("cryptography", "encryption", "pgp", "cipher", "zero-knowledge"), "Privacy Cryptography", "Security"),
                Triple(listOf("tor", "onion", "routing", "anonymity", "socks5"), "Onion Routing Hygiene", "Privacy"),
                Triple(listOf("linux", "kernel", "hardening", "sandbox", "firewall"), "Systems Hardening", "Security"),
                Triple(listOf("open source", "archive", "research", "library", "protocol"), "Decentralized Research", "Research"),
                Triple(listOf("neural", "machine learning", "algorithm", "compiler", "rust", "kotlin"), "Stealth Systems Engineering", "Coding")
            )
            keywordSkills.forEach { (terms, skillName, domain) ->
                if (terms.any { lower.contains(it) }) {
                    found.add(
                        OnionExtractedSkill(
                            name = skillName,
                            domain = domain,
                            promptTemplate = "Apply $skillName concepts gathered safely from '$title'."
                        )
                    )
                }
            }
            return found.take(3)
        }

        private fun decodeHtmlEntities(text: String): String = text
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
    }

    /**
     * Probes whether a local Tor/Orbot SOCKS5 proxy is actively accepting connections.
     */
    suspend fun probeTorProxy(host: String = "127.0.0.1", port: Int = 9050): TorProxyStatus =
        withContext(Dispatchers.IO) {
            if (!NetworkGate.shared.checkAllowed(NetworkFeature.TOR_ONION)) {
                return@withContext TorProxyStatus.OFFLINE
            }
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 1500)
                }
                TorProxyStatus.CONNECTED
            }.getOrDefault(TorProxyStatus.OFFLINE)
        }

    /**
     * Fetches a validated `.onion` address strictly over the local Tor SOCKS5 proxy,
     * sanitizing all active content and extracting safe knowledge & skills.
     */
    suspend fun fetchAndExtract(
        rawOnionUrl: String,
        proxyHost: String = "127.0.0.1",
        proxyPort: Int = 9050
    ): Result<OnionCrawlReport> = withContext(Dispatchers.IO) {
        if (!NetworkGate.shared.checkAllowed(NetworkFeature.TOR_ONION)) {
            return@withContext Result.failure(
                NetworkGate.LocalOnlyBlockedException("Shadow Tor blocked: Local-Only Privacy Mode is active (0 bytes sent).")
            )
        }
        val validUrl = normalizeAndValidateOnionUrl(rawOnionUrl)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Only valid .onion hidden service addresses are permitted in Shadow Mode.")
            )

        val t0 = System.currentTimeMillis()
        runCatching {
            val client = clientFactory(proxyHost, proxyPort)
            val request = Request.Builder()
                .url(validUrl)
                .header("User-Agent", TOR_BROWSER_UA)
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,text/plain;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.5")
                .header("DNT", "1")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isRedirect) {
                    error("Redirect blocked to prevent clearnet deanonymization (${response.code}).")
                }
                if (!response.isSuccessful) {
                    error("Onion hidden service returned HTTP ${response.code}.")
                }
                val body = response.body?.string().orEmpty()
                val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                sanitizeAndExtract(
                    url = validUrl,
                    rawHtml = body,
                    fetchMs = elapsed,
                    proxyUsed = "SOCKS5 $proxyHost:$proxyPort"
                )
            }
        }
    }
}
