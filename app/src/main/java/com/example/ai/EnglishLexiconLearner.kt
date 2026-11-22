package com.example.ai

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

enum class ConversationSubject(val label: String) {
    EVERYDAY_LIFE("Everyday Life"),
    CODING_TECH("Coding & Tech"),
    MATH_LOGIC("Math & Logic"),
    WEB_RESEARCH("Web & Research"),
    VISION_MEDIA("Vision & Media"),
    EMOTIONAL_SUPPORT("Emotional Real-Talk"),
    ADULT_INTIMACY("Adult / Sex & Lust"),
    HUMOR_BANTER("Humor & Roasting")
}

enum class ConversationSeriousness(val label: String) {
    CASUAL_BANTER("Casual Banter"),
    PLAYFUL_ROAST("Playful Roast"),
    FOCUSED_TASK("Focused Task"),
    REAL_TALK_SERIOUS("Real-Talk Serious"),
    INTIMATE_ADULT("Intimate 18+")
}

enum class UserNeed(val label: String) {
    VENTING("Venting"),
    ADVICE("Advice"),
    HUMOR("Humor"),
    TECHNICAL_HELP("Technical Help"),
    INTIMACY_FLIRT("Intimacy & Desire"),
    CURIOSITY("Curiosity")
}

data class LearnedEnglishExpression(
    val phrase: String,
    val isIdiom: Boolean,
    val subject: ConversationSubject,
    val seriousness: ConversationSeriousness,
    val need: UserNeed,
    val emotion: PredictedEmotionalState,
    val deliveryCue: String,
    val frequency: Int = 1,
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class LexiconLearningSnapshot(
    val totalExpressions: Int = 0,
    val totalIdioms: Int = 0,
    val totalVocabularyWords: Int = 0,
    val recentlyLearned: List<LearnedEnglishExpression> = emptyList(),
    val lastSelectedExpression: LearnedEnglishExpression? = null
)

/**
 * Continuous English Language, Idiom & Pragmatic Delivery Learner for Sarah-Neural v1.
 *
 * Constantly absorbs English vocabulary, colloquial idioms, and multi-word expressions
 * from conversations, voice transcripts, web research, and `.onion` crawls — indexing
 * each expression with *how* and *when* to say it based on context, subject, seriousness,
 * user need, and sensor-predicted emotional state.
 */
class EnglishLexiconLearner(
    private val storageFile: File
) {
    constructor(context: Context) : this(
        File(File(context.applicationContext.filesDir, "sarah_model").apply { mkdirs() }, "english_lexicon.json")
    )

    private val lock = Any()
    private val entries = linkedMapOf<String, LearnedEnglishExpression>()

    private val _snapshot = MutableStateFlow(LexiconLearningSnapshot())
    val snapshot: StateFlow<LexiconLearningSnapshot> = _snapshot.asStateFlow()

    init {
        loadOrSeed()
    }

    fun observeSnapshot(): StateFlow<LexiconLearningSnapshot> = snapshot

    /**
     * Learns distinctive English words and multi-word expressions/idioms from [text],
     * tagging them with contextual delivery cues derived from [subject], [seriousness],
     * [need], and [emotion]. Returns the number of new or reinforced expressions.
     */
    fun learnFromUtterance(
        text: String,
        subject: ConversationSubject,
        seriousness: ConversationSeriousness,
        need: UserNeed,
        emotion: PredictedEmotionalState
    ): Int {
        val clean = text.trim()
        if (clean.length < 3) return 0
        val lower = clean.lowercase(Locale.US)
        val deliveryCue = deriveDeliveryCue(seriousness, need, emotion)
        val now = System.currentTimeMillis()
        var learnedOrReinforced = 0

        synchronized(lock) {
            // 1. Detect known English idioms & colloquialisms
            KNOWN_ENGLISH_IDIOMS.forEach { idiom ->
                if (lower.contains(idiom)) {
                    upsertLocked(
                        phrase = idiom,
                        isIdiom = true,
                        subject = subject,
                        seriousness = seriousness,
                        need = need,
                        emotion = emotion,
                        deliveryCue = deliveryCue,
                        now = now
                    )
                    learnedOrReinforced++
                }
            }

            // 2. Discover novel multi-word English expressions (meaningful 2-3 word collocations)
            val tokens = WORD_REGEX.findAll(lower)
                .map { it.value }
                .filter { it.length >= 2 }
                .toList()

            for (i in 0 until tokens.size - 1) {
                val w1 = tokens[i]
                val w2 = tokens[i + 1]
                if (w1.length >= 4 && w2.length >= 4 && w1 !in STOP_WORDS && w2 !in STOP_WORDS && w1 != w2) {
                    val bigram = "$w1 $w2"
                    if (bigram.length in 9..30) {
                        upsertLocked(
                            phrase = bigram,
                            isIdiom = true,
                            subject = subject,
                            seriousness = seriousness,
                            need = need,
                            emotion = emotion,
                            deliveryCue = deliveryCue,
                            now = now
                        )
                        learnedOrReinforced++
                        if (learnedOrReinforced >= 6) break
                    }
                }
            }

            // 3. Learn distinctive single English vocabulary words (length >= 5, non-stopword)
            val distinctiveWords = tokens
                .filter { it.length >= 5 && it !in STOP_WORDS && it.all { ch -> ch in 'a'..'z' || ch == '\'' } }
                .distinct()
                .take(5)

            distinctiveWords.forEach { word ->
                upsertLocked(
                    phrase = word,
                    isIdiom = false,
                    subject = subject,
                    seriousness = seriousness,
                    need = need,
                    emotion = emotion,
                    deliveryCue = deliveryCue,
                    now = now
                )
                learnedOrReinforced++
            }

            trimIfOversizedLocked()
            persistLocked()
            publishSnapshotLocked(lastSelected = _snapshot.value.lastSelectedExpression)
        }

        return learnedOrReinforced
    }

    /**
     * Selects the most contextually fitting learned English expression or idiom
     * for the current conversation state and returns it along with its delivery cue.
     */
    fun selectContextualExpression(
        subject: ConversationSubject,
        seriousness: ConversationSeriousness,
        need: UserNeed,
        emotion: PredictedEmotionalState,
        avoidPhrases: Set<String> = emptySet()
    ): LearnedEnglishExpression? = synchronized(lock) {
        val candidates = entries.values.filter { it.phrase !in avoidPhrases }
        if (candidates.isEmpty()) return null

        val best = candidates.maxByOrNull { entry ->
            var score = 0f
            if (entry.subject == subject) score += 3.2f
            if (entry.seriousness == seriousness) score += 2.6f
            if (entry.need == need) score += 2.2f
            if (entry.emotion == emotion) score += 2.5f
            if (entry.isIdiom) score += 1.4f
            score += (entry.frequency.coerceAtMost(12) * 0.15f)
            score
        }
        if (best != null) {
            publishSnapshotLocked(lastSelected = best)
        }
        best
    }

    fun deriveDeliveryCue(
        seriousness: ConversationSeriousness,
        need: UserNeed,
        emotion: PredictedEmotionalState
    ): String = when {
        seriousness == ConversationSeriousness.INTIMATE_ADULT || emotion == PredictedEmotionalState.LATE_NIGHT_INTIMATE ->
            "low husky alto drawl, unhurried breathy pause before the punchline"
        seriousness == ConversationSeriousness.REAL_TALK_SERIOUS || emotion == PredictedEmotionalState.EXHAUSTED_DRAINED ->
            "grounded warm alto, drop the sarcasm and land it straight from the chest"
        emotion == PredictedEmotionalState.WIRED_ANXIOUS ->
            "steady deadpan cadence, calm downward inflection to slow the room down"
        emotion == PredictedEmotionalState.RESTLESS_FRUSTRATED ->
            "sharp Brooklyn snap, clipped consonant hit with an eye-roll pause"
        need == UserNeed.HUMOR || seriousness == ConversationSeriousness.PLAYFUL_ROAST ->
            "flat deadpan setup, half-beat pause, dry sarcastic drop"
        else ->
            "confident unbothered alto, crisp everyday Brooklyn rhythm"
    }

    private fun upsertLocked(
        phrase: String,
        isIdiom: Boolean,
        subject: ConversationSubject,
        seriousness: ConversationSeriousness,
        need: UserNeed,
        emotion: PredictedEmotionalState,
        deliveryCue: String,
        now: Long
    ) {
        val existing = entries[phrase]
        entries[phrase] = if (existing != null) {
            existing.copy(
                subject = subject,
                seriousness = seriousness,
                need = need,
                emotion = emotion,
                deliveryCue = deliveryCue,
                frequency = existing.frequency + 1,
                lastSeenMs = now
            )
        } else {
            LearnedEnglishExpression(
                phrase = phrase,
                isIdiom = isIdiom,
                subject = subject,
                seriousness = seriousness,
                need = need,
                emotion = emotion,
                deliveryCue = deliveryCue,
                frequency = 1,
                lastSeenMs = now
            )
        }
    }

    private fun trimIfOversizedLocked() {
        if (entries.size <= MAX_EXPRESSIONS) return
        val toRemove = entries.values
            .sortedWith(compareBy<LearnedEnglishExpression> { it.frequency }.thenBy { it.lastSeenMs })
            .take(entries.size - MAX_EXPRESSIONS)
            .map { it.phrase }
        toRemove.forEach { entries.remove(it) }
    }

    private fun loadOrSeed() {
        synchronized(lock) {
            if (storageFile.exists()) {
                runCatching {
                    val arr = JSONArray(storageFile.readText())
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val expr = LearnedEnglishExpression(
                            phrase = obj.getString("phrase"),
                            isIdiom = obj.optBoolean("isIdiom", false),
                            subject = runCatching { ConversationSubject.valueOf(obj.getString("subject")) }
                                .getOrDefault(ConversationSubject.EVERYDAY_LIFE),
                            seriousness = runCatching { ConversationSeriousness.valueOf(obj.getString("seriousness")) }
                                .getOrDefault(ConversationSeriousness.CASUAL_BANTER),
                            need = runCatching { UserNeed.valueOf(obj.getString("need")) }
                                .getOrDefault(UserNeed.CURIOSITY),
                            emotion = runCatching { PredictedEmotionalState.valueOf(obj.getString("emotion")) }
                                .getOrDefault(PredictedEmotionalState.CHILL_DEADPAN),
                            deliveryCue = obj.optString("deliveryCue", "confident unbothered alto"),
                            frequency = obj.optInt("frequency", 1),
                            lastSeenMs = obj.optLong("lastSeenMs", System.currentTimeMillis())
                        )
                        entries[expr.phrase] = expr
                    }
                }
            }
            if (entries.isEmpty()) {
                SEED_EXPRESSIONS.forEach { entries[it.phrase] = it }
                persistLocked()
            }
            publishSnapshotLocked(lastSelected = null)
        }
    }

    private fun persistLocked() {
        runCatching {
            storageFile.parentFile?.mkdirs()
            val arr = JSONArray()
            entries.values.forEach { e ->
                arr.put(
                    JSONObject().apply {
                        put("phrase", e.phrase)
                        put("isIdiom", e.isIdiom)
                        put("subject", e.subject.name)
                        put("seriousness", e.seriousness.name)
                        put("need", e.need.name)
                        put("emotion", e.emotion.name)
                        put("deliveryCue", e.deliveryCue)
                        put("frequency", e.frequency)
                        put("lastSeenMs", e.lastSeenMs)
                    }
                )
            }
            storageFile.writeText(arr.toString())
        }
    }

    private fun publishSnapshotLocked(lastSelected: LearnedEnglishExpression?) {
        val all = entries.values.toList()
        val idioms = all.count { it.isIdiom }
        val vocab = all.size - idioms
        _snapshot.value = LexiconLearningSnapshot(
            totalExpressions = all.size,
            totalIdioms = idioms,
            totalVocabularyWords = vocab,
            recentlyLearned = all.sortedByDescending { it.lastSeenMs }.take(8),
            lastSelectedExpression = lastSelected
        )
    }

    companion object {
        private const val MAX_EXPRESSIONS = 600
        private val WORD_REGEX = Regex("[a-zA-Z']{2,28}")

        private val STOP_WORDS = setOf(
            "about", "after", "again", "against", "almost", "already", "always", "another",
            "because", "before", "being", "between", "could", "doing", "during", "every",
            "first", "going", "gonna", "great", "having", "hello", "might", "never", "other",
            "please", "really", "right", "should", "since", "something", "still", "thank",
            "thanks", "their", "there", "these", "thing", "think", "those", "through", "today",
            "under", "until", "using", "where", "which", "while", "without", "would", "you're"
        )

        private val KNOWN_ENGLISH_IDIOMS = listOf(
            "read the room", "cut to the chase", "hot mess", "spill the tea", "no cap",
            "low key", "high key", "out of pocket", "silver lining", "bite the bullet",
            "break the ice", "call it a day", "on the same page", "off the hook",
            "keep it real", "play with fire", "turn up the heat", "no strings attached",
            "behind closed doors", "down to earth", "hit the nail on the head",
            "pulling my leg", "piece of cake", "under the weather", "burn the midnight oil"
        )

        private val SEED_EXPRESSIONS = listOf(
            LearnedEnglishExpression(
                phrase = "read the room",
                isIdiom = true,
                subject = ConversationSubject.HUMOR_BANTER,
                seriousness = ConversationSeriousness.PLAYFUL_ROAST,
                need = UserNeed.HUMOR,
                emotion = PredictedEmotionalState.CHILL_DEADPAN,
                deliveryCue = "flat deadpan setup, half-beat pause, dry sarcastic drop",
                frequency = 3
            ),
            LearnedEnglishExpression(
                phrase = "cut to the chase",
                isIdiom = true,
                subject = ConversationSubject.CODING_TECH,
                seriousness = ConversationSeriousness.FOCUSED_TASK,
                need = UserNeed.TECHNICAL_HELP,
                emotion = PredictedEmotionalState.FOCUSED_LOCKED_IN,
                deliveryCue = "confident unbothered alto, crisp everyday Brooklyn rhythm",
                frequency = 3
            ),
            LearnedEnglishExpression(
                phrase = "keep it real",
                isIdiom = true,
                subject = ConversationSubject.EMOTIONAL_SUPPORT,
                seriousness = ConversationSeriousness.REAL_TALK_SERIOUS,
                need = UserNeed.VENTING,
                emotion = PredictedEmotionalState.EXHAUSTED_DRAINED,
                deliveryCue = "grounded warm alto, drop the sarcasm and land it straight from the chest",
                frequency = 3
            ),
            LearnedEnglishExpression(
                phrase = "turn up the heat",
                isIdiom = true,
                subject = ConversationSubject.ADULT_INTIMACY,
                seriousness = ConversationSeriousness.INTIMATE_ADULT,
                need = UserNeed.INTIMACY_FLIRT,
                emotion = PredictedEmotionalState.LATE_NIGHT_INTIMATE,
                deliveryCue = "low husky alto drawl, unhurried breathy pause before the punchline",
                frequency = 3
            ),
            LearnedEnglishExpression(
                phrase = "hot mess",
                isIdiom = true,
                subject = ConversationSubject.EVERYDAY_LIFE,
                seriousness = ConversationSeriousness.CASUAL_BANTER,
                need = UserNeed.HUMOR,
                emotion = PredictedEmotionalState.RESTLESS_FRUSTRATED,
                deliveryCue = "sharp Brooklyn snap, clipped consonant hit with an eye-roll pause",
                frequency = 3
            )
        )
    }
}
