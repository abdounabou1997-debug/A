package com.example.core.security

import com.example.ai.KnowledgeTriple
import com.example.data.local.MemoryChunkEntity

data class MinimizedCloudContext(
    val recalledMemories: List<Pair<MemoryChunkEntity, Float>>,
    val kgFacts: List<KnowledgeTriple>,
    val approxTokens: Int
)

/**
 * Redacts credentials/secrets and minimizes local memories/KG triples before any cloud AI call.
 */
object CloudRedactor {
    private val GITHUB_TOKEN_REGEX = Regex("\\b(ghp|github_pat|gho|ghu|ghs)_[A-Za-z0-9_]{8,}\\b")
    private val GOOGLE_API_KEY_REGEX = Regex("\\bAIza[0-9A-Za-z_\\-]{16,}\\b")
    private val SECRET_SK_REGEX = Regex("\\bsk-[A-Za-z0-9_\\-]{16,}\\b")
    private val AWS_KEY_REGEX = Regex("\\bAKIA[0-9A-Z]{16}\\b")
    private val BEARER_REGEX = Regex("(?i)(authorization\\s*:\\s*bearer\\s+|bearer\\s+)[A-Za-z0-9\\-._~+/]+=*")
    private val GENERIC_CREDENTIAL_REGEX = Regex(
        "(?i)\\b(password|passwd|api_key|apikey|secret|token|pat)\\s*[:=]\\s*[\"']?([A-Za-z0-9\\-._~+/]{12,})[\"']?"
    )

    fun redactSecrets(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = raw
        out = GITHUB_TOKEN_REGEX.replace(out, "[REDACTED_GITHUB_TOKEN]")
        out = GOOGLE_API_KEY_REGEX.replace(out, "[REDACTED_API_KEY]")
        out = SECRET_SK_REGEX.replace(out, "[REDACTED_SECRET_KEY]")
        out = AWS_KEY_REGEX.replace(out, "[REDACTED_AWS_KEY]")
        out = BEARER_REGEX.replace(out) { mr -> "${mr.groupValues[1]}[REDACTED_TOKEN]" }
        out = GENERIC_CREDENTIAL_REGEX.replace(out) { mr -> "${mr.groupValues[1]}=[REDACTED]" }
        return out
    }

    fun sanitizeHistory(recentHistory: List<Pair<Boolean, String>>): List<Pair<Boolean, String>> {
        return recentHistory.takeLast(4).map { (isUser, text) ->
            isUser to redactSecrets(text)
        }
    }

    /**
     * Applies [CloudMemoryLevel] minimization + secret redaction:
     * - [CloudMemoryLevel.NONE]: 0 memories, 0 KG facts
     * - [CloudMemoryLevel.TOP_3]: at most 3 memories + up to 3 KG facts, capped at <= 200 approx tokens (~800 chars)
     * - [CloudMemoryLevel.FULL]: up to 5 memories + up to 6 KG facts, secret-redacted
     */
    fun minimizeForCloud(
        level: CloudMemoryLevel,
        recalledMemories: List<Pair<MemoryChunkEntity, Float>>,
        kgFacts: List<KnowledgeTriple>,
        maxTop3Chars: Int = 800 // ~200 tokens at ~4 chars/token
    ): MinimizedCloudContext {
        if (level == CloudMemoryLevel.NONE) {
            return MinimizedCloudContext(
                recalledMemories = emptyList(),
                kgFacts = emptyList(),
                approxTokens = 0
            )
        }

        if (level == CloudMemoryLevel.TOP_3) {
            var remainingChars = maxTop3Chars.coerceAtLeast(120)
            val safeMemories = mutableListOf<Pair<MemoryChunkEntity, Float>>()
            for ((mem, score) in recalledMemories.take(3)) {
                if (remainingChars <= 24) break
                val cleaned = redactSecrets(mem.content).replace('\n', ' ').trim()
                val clipped = cleaned.take(remainingChars.coerceAtMost(240))
                if (clipped.isNotEmpty()) {
                    safeMemories.add(mem.copy(content = clipped) to score)
                    remainingChars -= clipped.length
                }
            }
            val safeFacts = mutableListOf<KnowledgeTriple>()
            for (fact in kgFacts.take(3)) {
                val subj = redactSecrets(fact.subject)
                val pred = redactSecrets(fact.predicate)
                val obj = redactSecrets(fact.obj)
                val approxFactLen = subj.length + pred.length + obj.length + 2
                if (remainingChars < approxFactLen) break
                safeFacts.add(fact.copy(subject = subj, predicate = pred, obj = obj))
                remainingChars -= approxFactLen
            }
            val usedChars = (maxTop3Chars - remainingChars).coerceAtLeast(0)
            return MinimizedCloudContext(
                recalledMemories = safeMemories,
                kgFacts = safeFacts,
                approxTokens = (usedChars + 3) / 4
            )
        }

        // CloudMemoryLevel.FULL
        val fullMemories = recalledMemories.take(5).map { (mem, score) ->
            mem.copy(content = redactSecrets(mem.content)) to score
        }
        val fullFacts = kgFacts.take(6).map { fact ->
            fact.copy(
                subject = redactSecrets(fact.subject),
                predicate = redactSecrets(fact.predicate),
                obj = redactSecrets(fact.obj)
            )
        }
        val totalChars = fullMemories.sumOf { it.first.content.take(260).length } +
            fullFacts.sumOf { it.subject.length + it.predicate.length + it.obj.length + 2 }
        return MinimizedCloudContext(
            recalledMemories = fullMemories,
            kgFacts = fullFacts,
            approxTokens = (totalChars + 3) / 4
        )
    }
}
