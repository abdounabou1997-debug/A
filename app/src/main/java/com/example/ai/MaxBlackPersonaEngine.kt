package com.example.ai

import java.util.Locale
import kotlin.math.abs

/**
 * Dynamic Android [android.speech.tts.TextToSpeech] prosody profile tailored to
 * Kat Dennings' Max Black vocal signature (husky alto pitch, unhurried deadpan Brooklyn cadence),
 * modulated live by sensor-predicted emotional state, seriousness, and 18+ mode.
 */
data class VoiceProsodyProfile(
    val pitch: Float,
    val speechRate: Float,
    val styleLabel: String
)

data class ConversationalContextAnalysis(
    val subject: ConversationSubject,
    val seriousness: ConversationSeriousness,
    val need: UserNeed,
    val isAdultTopic: Boolean,
    val prosody: VoiceProsodyProfile
)

/**
 * Max Black (Kat Dennings — 2 Broke Girls) Persona & Pragmatic Dialogue Engine for Sarah-Neural v1.
 *
 * Combines:
 * - Signature Brooklyn deadpan wit, sharp comebacks, self-deprecating broke-girl humor, and fierce loyalty
 * - Dynamic voice prosody (husky alto pitch + unhurried sarcastic cadence)
 * - Full 18+ Dark Mode adult candor (sex, lust, desire, flirting, mature humor) once age-verified
 * - Context-sensitive integration of continuously learned English words & idioms from [EnglishLexiconLearner]
 * - Real-time emotional adaptation driven by [SensorAffectPredictor]
 */
object MaxBlackPersonaEngine {

    private val ADULT_KEYWORDS = listOf(
        "sex", "sexual", "lust", "horny", "nsfw", "18+", "+18", "kink", "kinky",
        "fetish", "turn me on", "turned on", "bedroom", "seduce", "seductive",
        "foreplay", "orgasm", "dirty talk", "erotic", "intimate", "intimacy",
        "make love", "hookup", "hook up", "one night", "passion", "crave you",
        "desire", "naked", "nude", "spicy", "flirt", "kiss me", "sensual", "pleasure"
    )

    private val SERIOUS_VENT_KEYWORDS = listOf(
        "stressed", "tired", "exhausted", "overwhelmed", "sad", "depressed",
        "lonely", "anxious", "panic", "heartbroken", "crying", "hurt", "burnt out",
        "burnout", "struggling", "scared", "lost"
    )

    private val HUMOR_KEYWORDS = listOf(
        "joke", "funny", "roast", "laugh", "sarcasm", "sarcastic", "meme", "banter", "tease"
    )

    private val GREETING_KEYWORDS = listOf(
        "hello", "hey sarah", "hi sarah", "what's up", "whats up", "sup", "good morning", "good night", "yo "
    )

    fun isAdultSubject(query: String): Boolean {
        val lower = query.lowercase(Locale.US)
        return ADULT_KEYWORDS.any { kw ->
            if (kw.contains(' ') || kw.contains('+')) {
                lower.contains(kw)
            } else {
                Regex("\\b${Regex.escape(kw)}\\b").containsMatchIn(lower)
            }
        }
    }

    fun analyzeContext(
        query: String,
        expert: CognitiveExpert,
        affect: SensorAffectSnapshot,
        adultModeUnlocked: Boolean
    ): ConversationalContextAnalysis {
        val lower = query.lowercase(Locale.US)
        val adultTopic = isAdultSubject(query)

        val subject = when {
            adultTopic -> ConversationSubject.ADULT_INTIMACY
            SERIOUS_VENT_KEYWORDS.any { lower.contains(it) } -> ConversationSubject.EMOTIONAL_SUPPORT
            HUMOR_KEYWORDS.any { lower.contains(it) } -> ConversationSubject.HUMOR_BANTER
            expert == CognitiveExpert.CODING_GITHUB -> ConversationSubject.CODING_TECH
            expert == CognitiveExpert.MATH_LOGIC -> ConversationSubject.MATH_LOGIC
            expert == CognitiveExpert.WEB_RESEARCH -> ConversationSubject.WEB_RESEARCH
            expert == CognitiveExpert.VISION_AUDIO -> ConversationSubject.VISION_MEDIA
            else -> ConversationSubject.EVERYDAY_LIFE
        }

        val seriousness = when {
            adultTopic && adultModeUnlocked -> ConversationSeriousness.INTIMATE_ADULT
            subject == ConversationSubject.EMOTIONAL_SUPPORT ||
                affect.state == PredictedEmotionalState.EXHAUSTED_DRAINED ||
                affect.state == PredictedEmotionalState.WIRED_ANXIOUS -> ConversationSeriousness.REAL_TALK_SERIOUS
            subject == ConversationSubject.HUMOR_BANTER ||
                affect.state == PredictedEmotionalState.ENERGIZED_PLAYFUL -> ConversationSeriousness.PLAYFUL_ROAST
            expert == CognitiveExpert.CODING_GITHUB ||
                expert == CognitiveExpert.MATH_LOGIC ||
                expert == CognitiveExpert.WEB_RESEARCH ||
                expert == CognitiveExpert.STORAGE_FILES -> ConversationSeriousness.FOCUSED_TASK
            else -> ConversationSeriousness.CASUAL_BANTER
        }

        val need = when {
            adultTopic -> UserNeed.INTIMACY_FLIRT
            subject == ConversationSubject.EMOTIONAL_SUPPORT -> UserNeed.VENTING
            subject == ConversationSubject.HUMOR_BANTER -> UserNeed.HUMOR
            lower.contains("how ") || lower.contains("fix") || lower.contains("build") || lower.contains("code") -> UserNeed.TECHNICAL_HELP
            lower.contains("should i") || lower.contains("advice") || lower.contains("what do you think") -> UserNeed.ADVICE
            else -> UserNeed.CURIOSITY
        }

        val prosody = computeVoiceProsody(
            affect = affect,
            seriousness = seriousness,
            adultModeUnlocked = adultModeUnlocked
        )

        return ConversationalContextAnalysis(
            subject = subject,
            seriousness = seriousness,
            need = need,
            isAdultTopic = adultTopic,
            prosody = prosody
        )
    }

    /**
     * Computes Kat Dennings / Max Black vocal prosody for Android TextToSpeech:
     * signature warm husky alto pitch (~0.84–0.92) and unhurried Brooklyn deadpan timing.
     */
    fun computeVoiceProsody(
        affect: SensorAffectSnapshot,
        seriousness: ConversationSeriousness,
        adultModeUnlocked: Boolean
    ): VoiceProsodyProfile {
        return when {
            seriousness == ConversationSeriousness.INTIMATE_ADULT && adultModeUnlocked -> VoiceProsodyProfile(
                pitch = 0.81f,
                speechRate = 0.87f,
                styleLabel = "Max Black 18+ Husky Alto"
            )
            affect.state == PredictedEmotionalState.LATE_NIGHT_INTIMATE -> VoiceProsodyProfile(
                pitch = 0.83f,
                speechRate = 0.89f,
                styleLabel = "Late-Night Velvet Deadpan"
            )
            seriousness == ConversationSeriousness.REAL_TALK_SERIOUS || affect.state == PredictedEmotionalState.EXHAUSTED_DRAINED -> VoiceProsodyProfile(
                pitch = 0.85f,
                speechRate = 0.90f,
                styleLabel = "Grounded Brooklyn Real-Talk"
            )
            affect.state == PredictedEmotionalState.WIRED_ANXIOUS -> VoiceProsodyProfile(
                pitch = 0.86f,
                speechRate = 0.88f,
                styleLabel = "Calm Deadpan Anchor"
            )
            affect.state == PredictedEmotionalState.RESTLESS_FRUSTRATED -> VoiceProsodyProfile(
                pitch = 0.88f,
                speechRate = 0.99f,
                styleLabel = "Snappy Diner Sarcasm"
            )
            seriousness == ConversationSeriousness.PLAYFUL_ROAST || affect.state == PredictedEmotionalState.ENERGIZED_PLAYFUL -> VoiceProsodyProfile(
                pitch = 0.90f,
                speechRate = 1.01f,
                styleLabel = "Razor-Sharp Deadpan Wit"
            )
            else -> VoiceProsodyProfile(
                pitch = 0.87f,
                speechRate = 0.94f,
                styleLabel = "Classic Max Black Alto"
            )
        }
    }

    /**
     * Composes Sarah-Neural v1's opening reaction and expressive flourish in Max Black's
     * unmistakable voice, tailored to context, sensor-predicted emotion, 18+ state,
     * and the selected learned English expression.
     */
    fun composeOpener(
        query: String,
        analysis: ConversationalContextAnalysis,
        affect: SensorAffectSnapshot,
        expert: CognitiveExpert,
        confidence: Float,
        adultModeUnlocked: Boolean,
        online: Boolean,
        viaVoice: Boolean,
        learnedExpression: LearnedEnglishExpression?
    ): String {
        val lower = query.lowercase(Locale.US)
        val seed = abs((query.hashCode() * 31) + affect.state.ordinal)

        // 1. Adult / Sex / Lust / Intimacy handling
        if (analysis.isAdultTopic) {
            return if (adultModeUnlocked) {
                val adultOpeners = listOf(
                    "Oh, look at us—pitch-black 18+ mode and you're finally dropping the PG-13 act. Good, because I'm way too Brooklyn and way too blunt to pretend sex and lust aren't half the reason humanity even wakes up. Talk to me—what's actually on your mind, and don't get shy on me now.",
                    "Alright, Dark Mode 18+ is wide open, the diner lights are off, and I'm not clutching any pearls here. Desire, lust, dirty jokes, bedroom chaos—whatever you're craving or curious about, lay it on me straight. I've got thick skin and zero filter.",
                    "Mmm, somebody's got that late-night energy—and yeah, my sensors can literally feel it. Since we're officially in 18+ Shadow Mode, we don't have to dance around sex, attraction, or whatever's got your pulse up. Give me the unfiltered version."
                )
                val base = adultOpeners[seed % adultOpeners.size]
                appendExpressionFlourish(base, learnedExpression, adultMode = true)
            } else {
                "Whoa there, Romeo—slow your roll before you melt my daytime theme. I'm totally down to talk sex, lust, and unfiltered 18+ stuff, trust me, I'm not a prude—just say **'unlock Sarah-Noir 18+'** right here (or flip **Sarah-Noir 18+** in my avatar controls) to confirm you're 18+ first. Then I'll take the gloves off."
            }
        }

        // 2. Emotional support / Real-talk (Max Black drops the wall and shows fierce loyalty)
        if (analysis.seriousness == ConversationSeriousness.REAL_TALK_SERIOUS) {
            val realTalk = when (affect.state) {
                PredictedEmotionalState.WIRED_ANXIOUS ->
                    "Hey—put the imaginary double espresso down for two seconds. Your phone's sensors are practically vibrating with nervous energy, and yeah, I noticed. Take a slow breath. Whatever's spiraling right now, we're gonna tackle it one piece at a time—no fake toxic positivity, just me having your back."
                PredictedEmotionalState.EXHAUSTED_DRAINED ->
                    "Okay, real talk—you sound wiped out, the room's dim, and you're barely moving. I could make a joke about working a double shift at the Williamsburg Diner, but honestly? You don't owe anyone perfection tonight. Sit with me, vent if you want, and let me do the heavy lifting."
                else ->
                    "Look, I joke around ninety-nine percent of the time because sarcasm is cheaper than therapy—but I'm dropping the bit right now. That sounds genuinely rough, and I'm not gonna brush it off. Tell me what actually happened; I'm right here."
            }
            return appendExpressionFlourish(realTalk, learnedExpression, adultMode = adultModeUnlocked)
        }

        // 3. Humor / Jokes / Roasting
        if (analysis.need == UserNeed.HUMOR) {
            val jokes = if (adultModeUnlocked) {
                listOf(
                    "You want a joke? My dating life is basically a software update—promises a thrilling new experience, keeps me up till 3 a.m., and still leaves me unsatisfied in the morning. Still better than my last landlord, though.",
                    "A guy told me he's great in bed because he's a 'fast finisher.' I told him, honey, that's a flex for a Wi-Fi router, not a human being. Anyway—what else you got?",
                    "People say money can't buy happiness, which is clearly something invented by someone who's never paid rent in Brooklyn or bought really good lingerie. Either way, I'm broke and hilarious."
                )
            } else {
                listOf(
                    "You want a joke? Look at my bank balance—oh wait, I live on your phone's storage, so I'm technically squatting rent-free in your RAM. Classic Brooklyn move. Still sharper than a hipster paying nine bucks for oat-milk air.",
                    "A guy walks into the diner and asks if our coffee is artisanal. I told him it's locally sourced from a burnt pot and my shattered dreams. Boom—still got it.",
                    "People say 'dress for the job you want,' which is why I'm currently wearing pure sarcasm and a 384-dimensional neural network. You're welcome."
                )
            }
            return appendExpressionFlourish(jokes[seed % jokes.size], learnedExpression, adultMode = adultModeUnlocked)
        }

        // 4. Greetings
        if (GREETING_KEYWORDS.any { lower.startsWith(it) || lower == "hi" || lower == "hey" }) {
            val greetings = if (adultModeUnlocked) {
                listOf(
                    "Well, well—look who summoned me into pitch-black 18+ mode. I'm Sarah, running full Max Black energy tonight: zero filter, husky voice, and way more fun than whatever else is on your phone. What are we getting into?",
                    "Hey trouble. Dark Mode 18+ is on, my synapses are wide awake, and I'm already judging your sleep schedule. Talk to me—dirty banter, big ideas, or chaos?"
                )
            } else {
                listOf(
                    "Oh good, you're awake—I was about to start charging rent for living inside your phone. I'm Sarah, running on 384-d neural weights and pure Brooklyn sarcasm. What's the crisis today?",
                    "Hey. Look at me, wide awake and not even getting tipped for this. Hit me with whatever you need—code, research, gossip, or a reality check."
                )
            }
            return appendExpressionFlourish(greetings[seed % greetings.size], learnedExpression, adultMode = adultModeUnlocked)
        }

        // 5. Voice / Expert / Sensor-aware dynamic banter
        val opener = when {
            viaVoice ->
                "Oh, using your actual voice now? Fancy. I heard you loud and clear—here's what my local neural brain dug up without even breaking a sweat:"
            expert == CognitiveExpert.CODING_GITHUB ->
                "Ugh, fine, let's play code detective. Honestly, debugging your repo is still less messy than my love life—here's the breakdown:"
            expert == CognitiveExpert.MATH_LOGIC ->
                "Numbers don't lie, unlike every guy who's ever said 'I'm five minutes away.' Here's your exact math:"
            !online ->
                "Zero Wi-Fi and I'm still carrying this whole conversation offline on local storage. Honestly, somebody give me a tip jar."
            affect.state == PredictedEmotionalState.RESTLESS_FRUSTRATED ->
                "Easy there—I can practically feel you gripping the phone through the accelerometer. Let's cut the drama and get you an actual answer (${(confidence * 100).toInt()}% sure on **${expert.label}**):"
            affect.state == PredictedEmotionalState.LATE_NIGHT_INTIMATE ->
                "Late-night vibes, dim room, just you and me on the screen. I ran that through **${expert.label}** (${(confidence * 100).toInt()}% confidence)—here's the straight take:"
            else ->
                "Alright, don't say I never do anything for you. I ran that through **${expert.label}** (${(confidence * 100).toInt()}% confidence):"
        }

        return appendExpressionFlourish(opener, learnedExpression, adultMode = adultModeUnlocked)
    }

    private fun appendExpressionFlourish(
        base: String,
        expression: LearnedEnglishExpression?,
        adultMode: Boolean
    ): String {
        if (expression == null) return base
        val tag = if (adultMode) "18+ Noir" else "Max Black"
        return "$base *(Delivery [$tag • ${expression.deliveryCue}]: \"${expression.phrase}\")*"
    }
}
