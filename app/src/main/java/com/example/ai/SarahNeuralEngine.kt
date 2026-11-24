package com.example.ai

import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralStateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class CognitiveExpert(
    val index: Int,
    val label: String,
    val domain: String,
    val seedPhrases: List<String>
) {
    CODING_GITHUB(
        0,
        "Coding & GitHub",
        "Coding",
        listOf("github repo commit branch kotlin code bug refactor pull request function class stacktrace compile gradle")
    ),
    WEB_RESEARCH(
        1,
        "Web Research",
        "Research",
        listOf("search web internet url fetch article research news documentation paper link website http")
    ),
    STORAGE_FILES(
        2,
        "Storage & Files",
        "Storage",
        listOf("file folder document storage read index directory pdf txt json csv disk local")
    ),
    SYSTEM_TERMINAL(
        3,
        "System & Terminal",
        "Operations",
        listOf("terminal shell command ops dashboard latency ram telemetry incident alert audit recover status")
    ),
    MATH_LOGIC(
        4,
        "Math & Logic",
        "Reasoning",
        listOf("calculate math compute equation sqrt plus minus multiply divide percentage formula convert")
    ),
    MEMORY_RECALL(
        5,
        "Memory & Knowledge",
        "Memory",
        listOf("remember recall memory earlier saved note learned skill knowledge graph history")
    ),
    VISION_AUDIO(
        6,
        "Vision & Voice",
        "Multimodal",
        listOf("image photo camera picture look see color visual voice speak listen audio")
    ),
    EMPATHIC_CHAT(
        7,
        "Empathic Companion",
        "Companion",
        listOf("hello hi sarah how are you feeling tired stressed joke funny help motivate thanks good morning")
    )
}

data class InferenceResult(
    val expert: CognitiveExpert,
    val confidence: Float,
    val expertDistribution: Map<CognitiveExpert, Float>,
    val embedding384: FloatArray,
    val embedding64Csv: String,
    val matchedGraphFacts: List<KnowledgeTriple>,
    val mathResult: String?,
    val latencyMs: Long
)

data class ReplayTrainingReport(
    val samplesTrained: Int,
    val avgLossBefore: Float,
    val avgLossAfter: Float,
    val newTriplesLearned: Int,
    val epochsTotal: Long,
    val durationMs: Long,
    val accuracyAfter: Float = 0f,
    val hebbianUpdatesTotal: Long = 0L,
    val epochLosses: List<Float> = emptyList()
)

data class NeuralArchitectureSnapshot(
    val modelName: String,
    val architecturePipeline: String,
    val embeddingParams: Long,
    val mlpParams: Long,
    val hebbianParams: Long,
    val totalParams: Long,
    val epochsTrained: Long,
    val totalUpdates: Long,
    val mlpAccuracy: Float,
    val lastLoss: Float,
    val hebbianTelemetry: SarahHebbianLearner.HebbianTelemetry,
    val recentLossCurve: List<Float>,
    val storagePath: String,
    val storageCrcVerified: Boolean
)

/**
 * Core contract for Sarah-Neural v1 on-device inference, supervised weight optimization,
 * and biologically inspired Hebbian plasticity.
 */
interface SarahNeuralEngine {

    suspend fun ensureInitialized(forceWarmup: Boolean = false): ModelWorkspaceMetrics

    /** Processes raw text input through the semantic encoder, MLP router, Hebbian bridge, and symbolic parsers. */
    suspend fun processInput(input: String): InferenceResult

    /** Applies an online supervised SGD + three-factor Hebbian weight update from user/system feedback. */
    suspend fun updateWeights(
        input: String,
        targetExpert: CognitiveExpert,
        positive: Boolean = true
    ): Float

    /** Runs a multi-epoch batch optimization pass over local Room memories and semantic samples. */
    suspend fun updateWeightsBatch(
        memories: List<MemoryChunkEntity>,
        extraSamples: List<Pair<String, CognitiveExpert>> = emptyList(),
        epochs: Int = 3
    ): ReplayTrainingReport

    /** Executes Oja + BCM homeostatic Hebbian learning (and optional reward modulation) on local synapses. */
    suspend fun triggerHebbianLearning(
        text: String,
        expert: CognitiveExpert? = null,
        reward: Float = 0.8f
    ): SarahHebbianLearner.HebbianTelemetry

    suspend fun learnFromText(text: String, source: String): Int

    /** Directly upserts structured [KnowledgeTriple] entries (with descriptive metadata) into the local KnowledgeGraph. */
    suspend fun recordKnowledgeTriples(
        triples: List<KnowledgeTriple>,
        contextSummary: String = "",
        source: String = "camera_vision"
    ): Int = 0
    suspend fun getHebbianTelemetry(): SarahHebbianLearner.HebbianTelemetry
    suspend fun getPersistedActivationState(): NeuralActivationStateEntity?
    suspend fun getHebbianMemoryNodes(): List<HebbianMemoryNodeEntity>
    suspend fun resetWeightsToBaseline(): ModelWorkspaceMetrics
    suspend fun getMetrics(): ModelWorkspaceMetrics
    suspend fun getArchitectureSnapshot(): NeuralArchitectureSnapshot
    suspend fun getKnowledgeTriples(): List<KnowledgeTriple>
    suspend fun generateMarkovInsight(seedWord: String): String

    suspend fun exportLearnedAssociations(): Pair<List<KnowledgeTriple>, Map<String, Map<String, Int>>> =
        emptyList<KnowledgeTriple>() to emptyMap()

    suspend fun importLearnedAssociations(
        triples: List<KnowledgeTriple>,
        ngramTransitions: Map<String, Map<String, Int>>
    ): Int = 0

    fun encode(text: String): FloatArray
    fun compressTo64(vec384: FloatArray): FloatArray
    fun compressTo64Csv(vec384: FloatArray): String
    fun cosineSimilarityCsv(vecA: FloatArray, csv64: String): Float
    fun tokenizeWords(text: String): List<String>
    fun tryEvaluateMath(query: String): String?

    fun observeSynapticLog(): StateFlow<List<SynapticFiringEvent>> =
        MutableStateFlow(emptyList())

    fun observeSynapticStream(): Flow<SynapticFiringEvent> = emptyFlow()

    fun clearSynapticLog() = Unit

    fun observeInferenceLatency(): StateFlow<InferenceLatencySnapshot> =
        MutableStateFlow(InferenceLatencySnapshot())

    fun clearInferenceLatency() = Unit

    fun observeNeuralAlerts(): StateFlow<NeuralToastAlert?> =
        MutableStateFlow(null)

    fun observeRecentNeuralAlerts(): StateFlow<List<NeuralToastAlert>> =
        MutableStateFlow(emptyList())

    fun dismissNeuralAlert() = Unit

    suspend fun runSelfHealingDiagnostics(simulatedAnomaly: NeuralAnomalyKind? = null): NeuralToastAlert? = null

    // Backward-compatible method aliases delegating to the core interface contract
    suspend fun analyzeQuery(query: String): InferenceResult = processInput(query)

    suspend fun reinforceInteraction(
        query: String,
        targetExpert: CognitiveExpert,
        positive: Boolean
    ): Float = updateWeights(input = query, targetExpert = targetExpert, positive = positive)

    suspend fun runHebbianCycle(
        text: String,
        expert: CognitiveExpert? = null,
        reward: Float = 0.8f
    ): SarahHebbianLearner.HebbianTelemetry = triggerHebbianLearning(text = text, expert = expert, reward = reward)

    suspend fun runReplayEpoch(memories: List<MemoryChunkEntity>): ReplayTrainingReport =
        updateWeightsBatch(memories = memories)

    companion object {
        operator fun invoke(
            installer: SarahModelInstaller,
            mlpTrainer: SarahMlpTrainer = SarahMlpTrainer(),
            hebbianLearner: SarahHebbianLearner = SarahHebbianLearner(),
            neuralRepository: NeuralStateRepository? = null,
            batteryUsageService: BatteryUsageService? = null,
            neuralLogStream: NeuralLogStream = NeuralLogStream.shared,
            latencyMonitor: InferenceLatencyMonitor = InferenceLatencyMonitor.shared,
            alertNotifier: NeuralAlertNotifier = NeuralAlertNotifier.shared,
            criticalLatencyThresholdMs: Float = 60f
        ): SarahNeuralEngine {
            return SarahNeuralEngineV1(
                installer = installer,
                mlpTrainer = mlpTrainer,
                hebbianLearner = hebbianLearner,
                neuralRepository = neuralRepository,
                batteryUsageService = batteryUsageService,
                neuralLogStream = neuralLogStream,
                latencyMonitor = latencyMonitor,
                alertNotifier = alertNotifier,
                criticalLatencyThresholdMs = criticalLatencyThresholdMs
            )
        }
    }
}

/**
 * Base template implementation for Sarah-Neural models providing shared 384-d TF-IDF hashed encoding,
 * 64-d subspace projection, cosine similarity, tokenization, and symbolic math parsing.
 */
abstract class BaseSarahNeuralEngine : SarahNeuralEngine {

    protected abstract fun embeddingTable(): Array<FloatArray>

    override fun encode(text: String): FloatArray {
        val embeddings = embeddingTable()
        val dim = embeddings.firstOrNull()?.size ?: 384
        val buckets = embeddings.size
        val acc = FloatArray(dim)
        val tokens = tokenizeWords(text)
        val features = mutableListOf<String>()
        tokens.forEach { w ->
            features.add("w:$w")
            if (w.length >= 3) {
                for (i in 0..w.length - 3) {
                    features.add("g:${w.substring(i, i + 3)}")
                }
            }
        }
        for (i in 0 until tokens.size - 1) {
            features.add("b:${tokens[i]}_${tokens[i + 1]}")
        }
        if (features.isEmpty()) features.add("empty")

        val counts = mutableMapOf<Int, Float>()
        features.forEach { f ->
            val bucket = abs(fnv1a32(f)) % buckets
            counts[bucket] = (counts[bucket] ?: 0f) + 1f
        }
        counts.forEach { (bucket, tf) ->
            val weight = 1f + ln(tf)
            val row = embeddings[bucket]
            for (d in 0 until dim) {
                acc[d] += row[d] * weight
            }
        }
        var norm = 0f
        for (d in 0 until dim) norm += acc[d] * acc[d]
        val invNorm = 1f / sqrt(norm).coerceAtLeast(1e-6f)
        for (d in 0 until dim) acc[d] *= invNorm
        return acc
    }

    override fun compressTo64(vec384: FloatArray): FloatArray {
        val out = FloatArray(64)
        for (i in 0 until 64) {
            var s = 0f
            for (k in 0 until 6) s += vec384[i * 6 + k]
            out[i] = s / 6f
        }
        return out
    }

    override fun compressTo64Csv(vec384: FloatArray): String = format64Csv(compressTo64(vec384))

    protected fun format64Csv(vec64: FloatArray): String {
        return vec64.joinToString(",") { "%.4f".format(Locale.US, it) }
    }

    override fun cosineSimilarityCsv(vecA: FloatArray, csv64: String): Float {
        if (csv64.isBlank()) return 0f
        val b = csv64.split(",").mapNotNull { it.toFloatOrNull() }
        if (b.size != 64) return 0f
        val a64 = compressTo64(vecA)
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in 0 until 64) {
            dot += a64[i] * b[i]
            na += a64[i] * a64[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt(na) * sqrt(nb)
        return if (denom > 1e-6f) (dot / denom).coerceIn(-1f, 1f) else 0f
    }

    override fun tokenizeWords(text: String): List<String> {
        return text.lowercase(Locale.US)
            .split(Regex("[^a-z0-9_]+"))
            .filter { it.length >= 2 }
    }

    protected fun computeEnergy(vec: FloatArray): Float {
        var sq = 0f
        for (v in vec) sq += v * v
        return sqrt(sq)
    }

    private fun fnv1a32(input: String): Int {
        var hash = -0x7ee3623b
        for (ch in input) {
            hash = hash xor ch.code
            hash *= 0x01000193
        }
        return hash
    }

    override fun tryEvaluateMath(query: String): String? {
        val cleaned = query.lowercase(Locale.US)
            .replace("what is", "")
            .replace("calculate", "")
            .replace("compute", "")
            .replace("solve", "")
            .replace("=", "")
            .replace("pi", PI.toString())
            .trim()
        if (!cleaned.any { it.isDigit() }) return null
        if (!cleaned.contains("+") && !cleaned.contains("-") && !cleaned.contains("*") &&
            !cleaned.contains("/") && !cleaned.contains("^") && !cleaned.contains("sqrt")
        ) {
            return null
        }
        val expr = cleaned.replace(Regex("[^0-9.+\\-*/^()%a-z ]"), "").trim()
        return runCatching {
            val result = RecursiveMathParser(expr).parse()
            if (result.isNaN() || result.isInfinite()) null
            else if (abs(result - result.toLong()) < 1e-9) result.toLong().toString()
            else "%.6f".format(Locale.US, result).trimEnd('0').trimEnd('.')
        }.getOrNull()
    }

    private class RecursiveMathParser(private val s: String) {
        private var pos = -1
        private var ch = 0

        private fun nextChar() {
            ch = if (++pos < s.length) s[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            if (pos < s.length) throw IllegalArgumentException("Unexpected char")
            return x
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                when {
                    eat('+'.code) -> x += parseTerm()
                    eat('-'.code) -> x -= parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                when {
                    eat('*'.code) -> x *= parseFactor()
                    eat('/'.code) -> x /= parseFactor()
                    eat('%'.code) -> x %= parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()
            var x: Double
            val startPos = pos
            if (eat('('.code)) {
                x = parseExpression()
                if (!eat(')'.code)) throw IllegalArgumentException("Missing )")
            } else if (ch in '0'.code..'9'.code || ch == '.'.code) {
                while (ch in '0'.code..'9'.code || ch == '.'.code) nextChar()
                x = s.substring(startPos, pos).toDouble()
            } else if (ch in 'a'.code..'z'.code) {
                while (ch in 'a'.code..'z'.code) nextChar()
                val func = s.substring(startPos, pos)
                x = parseFactor()
                x = when (func) {
                    "sqrt" -> sqrt(x)
                    "sin" -> sin(Math.toRadians(x))
                    "cos" -> cos(Math.toRadians(x))
                    "abs" -> abs(x)
                    "log" -> ln(x)
                    else -> throw IllegalArgumentException("Unknown function: $func")
                }
            } else {
                throw IllegalArgumentException("Unexpected char")
            }
            if (eat('^'.code)) x = x.pow(parseFactor())
            return x
        }
    }
}
