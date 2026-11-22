package com.example.ai

import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class MemoryGrowthPoint(
    val stepIndex: Int,
    val stepLabel: String,
    val timestampMs: Long,
    val cumulativeMemories: Int,
    val cumulativeTriples: Int,
    val cumulativeUniqueWords: Int,
    val newWordsDelta: Int,
    val learningVelocity: Float
)

data class WordDomainBreakdown(
    val domain: String,
    val wordCount: Int,
    val sharePercent: Float
)

data class MemoryGrowthTrendSnapshot(
    val timeline: List<MemoryGrowthPoint>,
    val domainBreakdown: List<WordDomainBreakdown>,
    val totalUniqueWords: Int,
    val totalMemories: Int,
    val totalTriples: Int,
    val avgWordsPerMemory: Float,
    val recentVelocityWordsPerStep: Float,
    val topAcquiredWords: List<String>
) {
    fun toD3JsonPayload(focusSeries: String = "ALL"): String {
        return JSONObject().apply {
            put("focusSeries", focusSeries)
            put("totalUniqueWords", totalUniqueWords)
            put("totalMemories", totalMemories)
            put("totalTriples", totalTriples)
            put("avgWordsPerMemory", avgWordsPerMemory.toDouble())
            put("recentVelocity", recentVelocityWordsPerStep.toDouble())
            put("timeline", JSONArray().apply {
                timeline.forEach { pt ->
                    put(
                        JSONObject().apply {
                            put("stepIndex", pt.stepIndex)
                            put("stepLabel", pt.stepLabel)
                            put("timestampMs", pt.timestampMs)
                            put("cumulativeMemories", pt.cumulativeMemories)
                            put("cumulativeTriples", pt.cumulativeTriples)
                            put("cumulativeUniqueWords", pt.cumulativeUniqueWords)
                            put("newWordsDelta", pt.newWordsDelta)
                            put("learningVelocity", pt.learningVelocity.toDouble())
                        }
                    )
                }
            })
            put("domains", JSONArray().apply {
                domainBreakdown.forEach { d ->
                    put(
                        JSONObject().apply {
                            put("domain", d.domain)
                            put("wordCount", d.wordCount)
                            put("sharePercent", d.sharePercent.toDouble())
                        }
                    )
                }
            })
            put("topWords", JSONArray(topAcquiredWords))
        }.toString()
    }
}

/**
 * Extracts chronological long-term memory growth, KnowledgeGraph triple expansion,
 * and unique English word acquisition trends for Sarah's D3.js visualization module.
 */
object MemoryGrowthTrendAnalyzer {

    private val STOP_WORDS = setOf(
        "the", "and", "for", "with", "that", "this", "from", "into", "about",
        "have", "been", "were", "their", "which", "when", "where", "what",
        "your", "you", "are", "was", "not", "but", "all", "can", "had",
        "her", "his", "she", "they", "will", "just", "more", "some", "than",
        "then", "them", "these", "those", "very", "also", "only", "over",
        "such", "here", "there", "http", "https", "www", "com"
    )

    private val WORD_REGEX = Regex("[A-Za-z][A-Za-z'-]{2,}")

    fun extractMeaningfulWords(text: String): List<String> {
        return WORD_REGEX.findAll(text.lowercase(Locale.US))
            .map { it.value.trim('\'', '-') }
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toList()
    }

    fun analyze(
        memories: List<MemoryChunkEntity>,
        triples: List<KnowledgeTriple>,
        hebbianNodes: List<HebbianMemoryNodeEntity>,
        lexiconSnapshot: LexiconLearningSnapshot = LexiconLearningSnapshot()
    ): MemoryGrowthTrendSnapshot {
        val sortedMemories = memories.sortedBy { it.createdAtMs }
        val seenWords = LinkedHashSet<String>()
        val wordFreq = HashMap<String, Int>()
        val domainWords = LinkedHashMap<String, MutableSet<String>>()

        fun recordWords(domain: String, text: String): Int {
            val words = extractMeaningfulWords(text)
            val before = seenWords.size
            val bucket = domainWords.getOrPut(domain) { LinkedHashSet() }
            for (w in words) {
                seenWords.add(w)
                bucket.add(w)
                wordFreq[w] = (wordFreq[w] ?: 0) + 1
            }
            return seenWords.size - before
        }

        // Group memories into chronological learning buckets (up to 12 points for clean D3 curves)
        val timeline = mutableListOf<MemoryGrowthPoint>()
        val timeFmt = SimpleDateFormat("MM/dd HH:mm", Locale.US)

        if (sortedMemories.isNotEmpty()) {
            val bucketSize = ((sortedMemories.size + 9) / 10).coerceAtLeast(1)
            val chunks = sortedMemories.chunked(bucketSize)
            val triplesPerChunk = if (chunks.isNotEmpty()) triples.size.toFloat() / chunks.size else 0f
            var cumMem = 0
            chunks.forEachIndexed { idx, batch ->
                var deltaWords = 0
                batch.forEach { mem ->
                    cumMem++
                    deltaWords += recordWords(normalizeDomain(mem.source), mem.content)
                }
                // Attribute proportional KG triples to this learning epoch
                val tripleStart = (idx * triplesPerChunk).toInt().coerceAtMost(triples.size)
                val tripleEnd = (((idx + 1) * triplesPerChunk).roundToInt()).coerceAtMost(triples.size)
                for (ti in tripleStart until tripleEnd) {
                    val t = triples[ti]
                    deltaWords += recordWords("KnowledgeGraph", "${t.subject} ${t.predicate} ${t.obj}")
                }
                val ts = batch.last().createdAtMs
                val label = if (chunks.size <= 4) "S${idx + 1}" else timeFmt.format(Date(ts)).take(5)
                val velocity = deltaWords.toFloat() / batch.size.coerceAtLeast(1)
                timeline.add(
                    MemoryGrowthPoint(
                        stepIndex = idx + 1,
                        stepLabel = label,
                        timestampMs = ts,
                        cumulativeMemories = cumMem,
                        cumulativeTriples = tripleEnd,
                        cumulativeUniqueWords = seenWords.size + lexiconSnapshot.totalVocabularyWords,
                        newWordsDelta = deltaWords,
                        learningVelocity = velocity
                    )
                )
            }
        } else if (triples.isNotEmpty() || hebbianNodes.isNotEmpty()) {
            val bucketSize = ((triples.size + 5) / 6).coerceAtLeast(1)
            val tripleChunks = if (triples.isNotEmpty()) triples.chunked(bucketSize) else listOf(emptyList())
            var cumTriples = 0
            val nowMs = System.currentTimeMillis()
            tripleChunks.forEachIndexed { idx, batch ->
                var deltaWords = 0
                batch.forEach { t ->
                    cumTriples++
                    deltaWords += recordWords("KnowledgeGraph", "${t.subject} ${t.predicate} ${t.obj}")
                }
                if (idx == tripleChunks.lastIndex) {
                    hebbianNodes.forEach { h ->
                        deltaWords += recordWords("Hebbian", "${h.conceptLabel} ${h.domain}")
                    }
                }
                timeline.add(
                    MemoryGrowthPoint(
                        stepIndex = idx + 1,
                        stepLabel = "E${idx + 1}",
                        timestampMs = nowMs - (tripleChunks.size - 1 - idx) * 60_000L,
                        cumulativeMemories = 0,
                        cumulativeTriples = cumTriples,
                        cumulativeUniqueWords = seenWords.size + lexiconSnapshot.totalVocabularyWords,
                        newWordsDelta = deltaWords,
                        learningVelocity = deltaWords.toFloat()
                    )
                )
            }
        } else {
            // Baseline seed point when database is brand new
            val baselineWords = lexiconSnapshot.totalVocabularyWords
            timeline.add(
                MemoryGrowthPoint(
                    stepIndex = 1,
                    stepLabel = "Init",
                    timestampMs = System.currentTimeMillis(),
                    cumulativeMemories = 0,
                    cumulativeTriples = 0,
                    cumulativeUniqueWords = baselineWords,
                    newWordsDelta = baselineWords,
                    learningVelocity = baselineWords.toFloat()
                )
            )
        }

        // Fold in Hebbian concepts & English lexicon snapshot for domain breakdown
        hebbianNodes.forEach { h ->
            recordWords("Hebbian", "${h.conceptLabel} ${h.domain}")
        }
        if (lexiconSnapshot.totalVocabularyWords > 0 || lexiconSnapshot.recentlyLearned.isNotEmpty()) {
            val lexBucket = domainWords.getOrPut("English Lexicon") { LinkedHashSet() }
            lexiconSnapshot.recentlyLearned.forEach { expr ->
                extractMeaningfulWords(expr.phrase).forEach { lexBucket.add(it) }
            }
        }

        val totalUniqueWords = seenWords.size + lexiconSnapshot.totalVocabularyWords
        val domainTotal = domainWords.values.sumOf { it.size }.coerceAtLeast(1)
        val breakdown = domainWords.entries
            .map { (domain, set) ->
                WordDomainBreakdown(
                    domain = domain,
                    wordCount = set.size,
                    sharePercent = (set.size * 100f) / domainTotal
                )
            }
            .sortedByDescending { it.wordCount }
            .take(6)

        val avgWordsPerMem = if (sortedMemories.isNotEmpty()) {
            seenWords.size.toFloat() / sortedMemories.size
        } else {
            0f
        }
        val recentVelocity = timeline.takeLast(3)
            .map { it.newWordsDelta.toFloat() }
            .average()
            .toFloat()
            .takeIf { !it.isNaN() } ?: 0f

        val topWords = wordFreq.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(10)

        return MemoryGrowthTrendSnapshot(
            timeline = timeline,
            domainBreakdown = breakdown,
            totalUniqueWords = totalUniqueWords,
            totalMemories = sortedMemories.size,
            totalTriples = triples.size,
            avgWordsPerMemory = avgWordsPerMem,
            recentVelocityWordsPerStep = recentVelocity,
            topAcquiredWords = topWords
        )
    }

    private fun normalizeDomain(source: String): String {
        val lower = source.lowercase(Locale.US)
        return when {
            lower.contains("web") || lower.contains("onion") -> "Web Research"
            lower.contains("github") || lower.contains("code") -> "GitHub & Code"
            lower.contains("camera") || lower.contains("vision") -> "Camera Vision"
            lower.contains("saf") || lower.contains("storage") -> "Local Storage"
            else -> "Chat & Memory"
        }
    }
}
