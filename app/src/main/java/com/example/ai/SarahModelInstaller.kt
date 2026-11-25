package com.example.ai

import android.content.Context
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SarahModelConfig(
    val modelName: String = "Sarah-Neural-v1",
    val architecture: String = "MoE-MLP(384→64→8) + Oja-Hebbian(64×64 + 8×64) + KG + Trigram",
    val embeddingVocabBuckets: Int = 256,
    val embeddingDim: Int = 384,
    val hiddenDim: Int = 64,
    val numExperts: Int = 8,
    val learningRate: Float = 0.045f,
    val epochsTrained: Long = 1L,
    val totalUpdates: Long = 0L,
    val lastTrainingLoss: Float = 0.42f,
    val mlpTrainingAccuracy: Float = 0.0f,
    val hebbianUpdates: Long = 0L,
    val synapticFrobeniusNorm: Float = 0.0f,
    val installedAtMs: Long = System.currentTimeMillis(),
    val lastUpdatedMs: Long = System.currentTimeMillis()
)

@Serializable
data class KnowledgeTriple(
    val subject: String,
    val predicate: String,
    val obj: String,
    val weight: Float = 0.75f,
    val source: String = "seed",
    val metadata: Map<String, String> = emptyMap(),
    val updatedAtMs: Long = 0L
)

@Serializable
data class KnowledgeGraphStore(
    val triples: MutableList<KnowledgeTriple> = mutableListOf()
)

@Serializable
data class NgramStore(
    val transitions: MutableMap<String, MutableMap<String, Int>> = mutableMapOf()
)

data class ModelFileArtifact(
    val fileName: String,
    val sizeBytes: Long,
    val description: String
)

data class ModelWorkspaceMetrics(
    val installedPath: String,
    val totalBytes: Long,
    val parameterCount: Long,
    val kgTripleCount: Int,
    val ngramStatesCount: Int,
    val epochsTrained: Long,
    val totalUpdates: Long,
    val lastTrainingLoss: Float,
    val isHealthy: Boolean,
    val artifacts: List<ModelFileArtifact>,
    val hebbianUpdates: Long = 0L,
    val synapticFrobeniusNorm: Float = 0f,
    val mlpTrainingAccuracy: Float = 0f
)

class SarahModelInstaller(private val context: Context) {

    val modelDir: File by lazy { File(context.filesDir, "sarah_model") }
    val configFile: File by lazy { File(modelDir, "sarah_config.json") }
    val embeddingsFile: File by lazy { File(modelDir, "sarah_embeddings.bin") }
    val mlpFile: File by lazy { File(modelDir, "sarah_intent_mlp.bin") }
    val hebbianFile: File by lazy { File(modelDir, "sarah_hebbian_matrix.bin") }
    val kgFile: File by lazy { File(modelDir, "sarah_knowledge_graph.json") }
    val ngramFile: File by lazy { File(modelDir, "sarah_ngrams.json") }

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun isRemotePackageDownloadAllowed(networkGate: NetworkGate = NetworkGate.shared): Boolean {
        return networkGate.checkAllowed(NetworkFeature.MODEL_DOWNLOAD)
    }

    fun requireRemotePackageDownloadAllowed(networkGate: NetworkGate = NetworkGate.shared) {
        networkGate.requireAllowed(NetworkFeature.MODEL_DOWNLOAD)
    }

    fun isInstalled(): Boolean {
        return modelDir.exists() &&
            configFile.exists() &&
            embeddingsFile.exists() &&
            mlpFile.exists() &&
            hebbianFile.exists() &&
            kgFile.exists() &&
            ngramFile.exists()
    }

    fun installOrRepair(forceReset: Boolean = false): ModelWorkspaceMetrics {
        if (!modelDir.exists()) {
            modelDir.mkdirs()
        }

        if (forceReset || !configFile.exists()) {
            writeConfig(SarahModelConfig())
        }

        if (forceReset || !embeddingsFile.exists()) {
            val initialEmbeddings = SarahWeightStorage.createInitialEmbeddings(buckets = 256, dim = 384)
            SarahWeightStorage.writeEmbeddings(embeddingsFile, initialEmbeddings)
        }

        if (forceReset || !mlpFile.exists()) {
            val initialMlp = SarahWeightStorage.createInitialMlp(inputDim = 384, hiddenDim = 64, outputDim = 8)
            SarahWeightStorage.writeMlpWeights(mlpFile, initialMlp)
        }

        if (forceReset || !hebbianFile.exists()) {
            val initialHebbian = SarahWeightStorage.createInitialHebbian(latentDim = 64, expertDim = 8)
            SarahWeightStorage.writeHebbianMatrices(hebbianFile, initialHebbian)
        }

        if (forceReset || !kgFile.exists()) {
            writeKnowledgeGraph(seedKnowledgeGraph())
        }

        if (forceReset || !ngramFile.exists()) {
            writeNgrams(seedNgrams())
        }

        return inspectWorkspace()
    }

    fun readConfig(): SarahModelConfig {
        return runCatching {
            json.decodeFromString<SarahModelConfig>(configFile.readText())
        }.getOrDefault(SarahModelConfig())
    }

    fun writeConfig(config: SarahModelConfig) {
        configFile.writeText(json.encodeToString(config))
    }

    fun readEmbeddings(): Array<FloatArray> = SarahWeightStorage.readEmbeddings(embeddingsFile)

    fun writeEmbeddings(embeddings: Array<FloatArray>) =
        SarahWeightStorage.writeEmbeddings(embeddingsFile, embeddings)

    fun readMlpWeights(): SarahWeightStorage.MlpWeights = SarahWeightStorage.readMlpWeights(mlpFile)

    fun writeMlpWeights(weights: SarahWeightStorage.MlpWeights) =
        SarahWeightStorage.writeMlpWeights(mlpFile, weights)

    fun readHebbianMatrices(): SarahWeightStorage.HebbianMatrices =
        SarahWeightStorage.readHebbianMatrices(hebbianFile)

    fun writeHebbianMatrices(matrices: SarahWeightStorage.HebbianMatrices) =
        SarahWeightStorage.writeHebbianMatrices(hebbianFile, matrices)

    fun readKnowledgeGraph(): KnowledgeGraphStore {
        return runCatching {
            json.decodeFromString<KnowledgeGraphStore>(kgFile.readText())
        }.getOrDefault(seedKnowledgeGraph())
    }

    fun writeKnowledgeGraph(store: KnowledgeGraphStore) {
        kgFile.writeText(json.encodeToString(store))
    }

    fun readNgrams(): NgramStore {
        return runCatching {
            json.decodeFromString<NgramStore>(ngramFile.readText())
        }.getOrDefault(seedNgrams())
    }

    fun writeNgrams(store: NgramStore) {
        ngramFile.writeText(json.encodeToString(store))
    }

    fun inspectWorkspace(): ModelWorkspaceMetrics {
        val cfg = readConfig()
        val kg = readKnowledgeGraph()
        val ngrams = readNgrams()
        val artifacts = listOf(
            ModelFileArtifact("sarah_config.json", configFile.length(), "Hyperparameters & training telemetry"),
            ModelFileArtifact("sarah_embeddings.bin", embeddingsFile.length(), "256x384 float32 semantic projection matrix"),
            ModelFileArtifact("sarah_intent_mlp.bin", mlpFile.length(), "Trainable 384→64→8 MoE MLP weight matrices"),
            ModelFileArtifact("sarah_hebbian_matrix.bin", hebbianFile.length(), "Oja 64×64 & 8×64 Hebbian plasticity matrices"),
            ModelFileArtifact("sarah_knowledge_graph.json", kgFile.length(), "Weighted semantic relation triples"),
            ModelFileArtifact("sarah_ngrams.json", ngramFile.length(), "Adaptive persona & domain Markov transitions")
        )
        val totalBytes = artifacts.sumOf { it.sizeBytes }
        val hebbianParams = (cfg.hiddenDim.toLong() * cfg.hiddenDim) + (cfg.numExperts.toLong() * cfg.hiddenDim)
        val paramCount = (cfg.embeddingVocabBuckets.toLong() * cfg.embeddingDim) +
            (cfg.embeddingDim.toLong() * cfg.hiddenDim) +
            cfg.hiddenDim +
            (cfg.hiddenDim.toLong() * cfg.numExperts) +
            cfg.numExperts +
            hebbianParams +
            kg.triples.size.toLong() +
            ngrams.transitions.size.toLong()

        val integrityOk = SarahWeightStorage.verifyFileIntegrity(embeddingsFile) &&
            SarahWeightStorage.verifyFileIntegrity(mlpFile) &&
            SarahWeightStorage.verifyFileIntegrity(hebbianFile)

        return ModelWorkspaceMetrics(
            installedPath = modelDir.absolutePath,
            totalBytes = totalBytes,
            parameterCount = paramCount,
            kgTripleCount = kg.triples.size,
            ngramStatesCount = ngrams.transitions.size,
            epochsTrained = cfg.epochsTrained,
            totalUpdates = cfg.totalUpdates,
            lastTrainingLoss = cfg.lastTrainingLoss,
            isHealthy = isInstalled() && totalBytes > 1024L && integrityOk,
            artifacts = artifacts,
            hebbianUpdates = cfg.hebbianUpdates,
            synapticFrobeniusNorm = cfg.synapticFrobeniusNorm,
            mlpTrainingAccuracy = cfg.mlpTrainingAccuracy
        )
    }

    private fun seedKnowledgeGraph(): KnowledgeGraphStore {
        return KnowledgeGraphStore(
            mutableListOf(
                KnowledgeTriple("sarah", "is", "your custom self-installing local neural assistant", 0.98f, "core"),
                KnowledgeTriple("sarah", "runs_on", "sarah-neural v1 384-d encoder, mlp trainer, and hebbian plasticity", 0.96f, "core"),
                KnowledgeTriple("sarah", "remembers", "offline room memories and synced firestore knowledge", 0.95f, "core"),
                KnowledgeTriple("sarah", "learns_from", "online sgd, oja-hebbian self-organization, and replay epochs", 0.94f, "core"),
                KnowledgeTriple("kotlin", "uses", "coroutines, flows, and structured concurrency for async pipelines", 0.91f, "seed"),
                KnowledgeTriple("jetpack compose", "renders", "declarative material 3 ui with reactive stateflow", 0.90f, "seed"),
                KnowledgeTriple("android keystore", "secures", "aes-256-gcm hardware-backed encryption keys for tokens", 0.93f, "seed"),
                KnowledgeTriple("github api", "provides", "repository trees, source files, commits, and issue telemetry", 0.89f, "seed"),
                KnowledgeTriple("workmanager", "orchestrates", "reliable periodic background learning and skill consolidation", 0.92f, "seed"),
                KnowledgeTriple("audit trail", "enforces", "sha-256 hash chaining for zero-trust operational transparency", 0.95f, "seed"),
                KnowledgeTriple("saf storage", "grants", "scoped document and folder access without broad storage permissions", 0.91f, "seed"),
                KnowledgeTriple("sobel edge filter", "measures", "visual structural complexity and edge density on-device", 0.88f, "seed")
            )
        )
    }

    private fun seedNgrams(): NgramStore {
        val corpus = listOf(
            "I kept your context warm in local memory and checked every connected signal carefully.",
            "Here is what my neural router and knowledge graph surfaced for your request.",
            "Honestly, debugging without telemetry is like flying blindfolded, so I logged the full trace for you.",
            "I love a clean architecture puzzle—let us break this down step by step with precision.",
            "Your weights are updated, your audit hash is sealed, and I am ready for the next mission.",
            "Even offline in airplane mode, my local storage brain stays sharp and responsive.",
            "I distilled a fresh pattern from that task so next time I will nail it even faster.",
            "Let us keep the system resilient, encrypted, and delightfully fast."
        )
        val transitions = mutableMapOf<String, MutableMap<String, Int>>()
        corpus.forEach { sentence ->
            val words = sentence.split(Regex("\\s+")).filter { it.isNotBlank() }
            for (i in 0 until words.size - 2) {
                val key = "${words[i].lowercase()} ${words[i + 1].lowercase()}"
                val next = words[i + 2]
                val inner = transitions.getOrPut(key) { mutableMapOf() }
                inner[next] = (inner[next] ?: 0) + 1
            }
        }
        return NgramStore(transitions)
    }
}
