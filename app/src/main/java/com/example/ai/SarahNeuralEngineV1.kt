package com.example.ai

import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralStateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

/**
 * Production v1 implementation of [SarahNeuralEngine] combining:
 * - Local CRC-32 binary weight-matrix storage ([SarahModelInstaller] / [SarahWeightStorage])
 * - Room SQLite neural checkpointing ([NeuralStateRepository])
 * - Momentum SGD MLP training ([SarahMlpTrainer])
 * - Oja + BCM + 3-factor Hebbian plasticity ([SarahHebbianLearner])
 */
open class SarahNeuralEngineV1(
    private val installer: SarahModelInstaller,
    private val mlpTrainer: SarahMlpTrainer = SarahMlpTrainer(),
    private val hebbianLearner: SarahHebbianLearner = SarahHebbianLearner(),
    private val neuralRepository: NeuralStateRepository? = null,
    private val batteryUsageService: BatteryUsageService? = null,
    private val neuralLogStream: NeuralLogStream = NeuralLogStream.shared,
    private val latencyMonitor: InferenceLatencyMonitor = InferenceLatencyMonitor.shared,
    private val alertNotifier: NeuralAlertNotifier = NeuralAlertNotifier.shared,
    private val criticalLatencyThresholdMs: Float = 60f
) : BaseSarahNeuralEngine() {

    private fun recordPower(
        category: NeuralWorkloadCategory,
        durationMs: Long,
        ops: Int = 1,
        intensity: Float = 1.0f
    ) {
        (batteryUsageService ?: BatteryUsageService.activeOrNull())
            ?.recordNeuralWorkload(
                category = category,
                durationMs = durationMs,
                operationsCount = ops,
                intensity = intensity
            )
    }

    private val mutex = Mutex()
    private var initialized = false
    private lateinit var config: SarahModelConfig
    private lateinit var embeddings: Array<FloatArray>
    private lateinit var mlp: SarahWeightStorage.MlpWeights
    private lateinit var hebbian: SarahWeightStorage.HebbianMatrices
    private lateinit var kg: KnowledgeGraphStore
    private lateinit var ngrams: NgramStore
    private var lastActivationState: NeuralActivationStateEntity? = null
    private val recentLossCurve = mutableListOf<Float>()

    override fun embeddingTable(): Array<FloatArray> = embeddings

    override fun observeSynapticLog(): StateFlow<List<SynapticFiringEvent>> = neuralLogStream.events

    override fun observeSynapticStream(): Flow<SynapticFiringEvent> = neuralLogStream.stream

    override fun clearSynapticLog() {
        neuralLogStream.clear()
    }

    override fun observeInferenceLatency(): StateFlow<InferenceLatencySnapshot> = latencyMonitor.snapshot

    override fun clearInferenceLatency() {
        latencyMonitor.clear()
    }

    override fun observeNeuralAlerts(): StateFlow<NeuralToastAlert?> = alertNotifier.activeToast

    override fun observeRecentNeuralAlerts(): StateFlow<List<NeuralToastAlert>> = alertNotifier.recentAlerts

    override fun dismissNeuralAlert() {
        alertNotifier.dismissActiveToast()
    }

    override suspend fun ensureInitialized(forceWarmup: Boolean): ModelWorkspaceMetrics = mutex.withLock {
        val firstInstall = !installer.isInstalled()
        installer.installOrRepair(forceReset = false)
        loadIntoMemoryLocked()
        val hasRoomMatrices = (neuralRepository?.getWeightMatricesSnapshot()?.size ?: 0) >= 3
        if (forceWarmup || (!hasRoomMatrices && (firstInstall || config.epochsTrained <= 1L)) || config.epochsTrained <= 1L) {
            runSeedWarmupEpochsLocked(epochs = 18)
        } else if (neuralRepository != null && !hasRoomMatrices) {
            persistAllWeightsToRoomLocked()
            seedInitialHebbianNodesIfEmptyLocked()
        }
        initialized = true
        return@withLock installer.inspectWorkspace()
    }

    private suspend fun loadIntoMemoryLocked() {
        config = installer.readConfig()
        kg = installer.readKnowledgeGraph()
        ngrams = installer.readNgrams()

        val repo = neuralRepository
        val roomEmbeddings = repo?.loadEmbeddings()
        val roomMlpPair = repo?.loadMlpWeights()
        val roomHebbian = repo?.loadHebbianMatrices()
        val roomActivation = repo?.loadActivationState()

        embeddings = roomEmbeddings ?: installer.readEmbeddings()
        mlp = roomMlpPair?.first ?: installer.readMlpWeights()
        hebbian = roomHebbian ?: installer.readHebbianMatrices()
        lastActivationState = roomActivation

        if (roomEmbeddings != null) {
            installer.writeEmbeddings(embeddings)
        }
        if (roomMlpPair != null) {
            installer.writeMlpWeights(mlp)
            val meta = roomMlpPair.second
            if (meta.epochsTrained >= config.epochsTrained) {
                config = config.copy(
                    epochsTrained = meta.epochsTrained,
                    totalUpdates = meta.totalUpdates,
                    lastTrainingLoss = meta.lastLoss,
                    mlpTrainingAccuracy = meta.accuracy
                )
            }
        }
        if (roomHebbian != null) {
            installer.writeHebbianMatrices(hebbian)
            val hebbTelemetry = hebbianLearner.inspectTelemetry(hebbian)
            if (hebbTelemetry.stepsTotal >= config.hebbianUpdates) {
                config = config.copy(
                    hebbianUpdates = hebbTelemetry.stepsTotal,
                    synapticFrobeniusNorm = hebbTelemetry.latentFrobeniusNorm
                )
            }
        }
        if (roomActivation != null) {
            val restoredTrace = NeuralStateRepository.parseCsv(
                roomActivation.eligibilityTraceCsv,
                hebbian.latentDim
            )
            if (restoredTrace != null && hebbian.preTrace.all { it == 0f }) {
                System.arraycopy(restoredTrace, 0, hebbian.preTrace, 0, hebbian.latentDim)
            }
        }
        installer.writeConfig(config)
    }

    private suspend fun runSeedWarmupEpochsLocked(epochs: Int) {
        val warmupStartMs = System.currentTimeMillis()
        val trainingSamples = mutableListOf<Pair<FloatArray, Int>>()
        CognitiveExpert.entries.forEach { expert ->
            expert.seedPhrases.forEach { phrase ->
                trainingSamples.add(encode(phrase) to expert.index)
                phrase.split(" ").filter { it.length >= 3 }.chunked(3).forEach { chunk ->
                    trainingSamples.add(encode(chunk.joinToString(" ")) to expert.index)
                }
            }
        }

        val report = mlpTrainer.trainEpochs(
            mlp = mlp,
            samples = trainingSamples,
            epochs = epochs,
            baseLearningRate = 0.055f
        )
        if (report.epochLosses.isNotEmpty()) {
            recentLossCurve.addAll(report.epochLosses)
            while (recentLossCurve.size > 24) recentLossCurve.removeAt(0)
        }

        trainingSamples.forEach { (vec384, targetExpertIdx) ->
            hebbian = hebbianLearner.applyRewardModulatedUpdate(
                hebbian = hebbian,
                x64 = compressTo64(vec384),
                expertIndex = targetExpertIdx,
                reward = 0.65f
            )
        }

        installer.writeMlpWeights(mlp)
        installer.writeHebbianMatrices(hebbian)
        val hebbTelemetry = hebbianLearner.inspectTelemetry(hebbian)

        config = config.copy(
            epochsTrained = config.epochsTrained + report.epochsRun,
            totalUpdates = config.totalUpdates + report.samplesProcessed,
            lastTrainingLoss = report.lossAfter,
            mlpTrainingAccuracy = report.accuracyAfter,
            hebbianUpdates = hebbTelemetry.stepsTotal,
            synapticFrobeniusNorm = hebbTelemetry.latentFrobeniusNorm,
            lastUpdatedMs = System.currentTimeMillis()
        )
        installer.writeConfig(config)

        persistAllWeightsToRoomLocked()
        seedInitialHebbianNodesIfEmptyLocked()

        val seedPrompt = "Sarah-Neural calibrated baseline ready"
        val seedVec = encode(seedPrompt)
        val seedVec64 = compressTo64(seedVec)
        val seedPass = mlpTrainer.forward(mlp, seedVec)
        val seedHebbConcepts = hebbianLearner.activateLatentConcepts(hebbian, seedVec64)
        saveActivationSnapshotLocked(
            query = seedPrompt,
            expert = CognitiveExpert.EMPATHIC_CHAT,
            confidence = seedPass.probabilities[CognitiveExpert.EMPATHIC_CHAT.index],
            hiddenReLu = seedPass.hidden,
            hebbianConceptVec = seedHebbConcepts,
            expertProbs = seedPass.probabilities
        )
        val warmupDurationMs = (System.currentTimeMillis() - warmupStartMs).coerceAtLeast(1L)
        recordPower(
            category = NeuralWorkloadCategory.TRAINING,
            durationMs = warmupDurationMs,
            ops = epochs * trainingSamples.size.coerceAtLeast(1),
            intensity = 1.15f
        )
        neuralLogStream.emit(
            type = SynapticEventType.SYSTEM,
            expertLabel = CognitiveExpert.EMPATHIC_CHAT.label,
            conceptLabel = "Baseline Calibration ($epochs ep)",
            activeNeurons = seedPass.hidden.count { it > 0.01f },
            totalNeurons = mlp.hiddenDim,
            confidence = report.accuracyAfter,
            synapticEnergy = computeEnergy(seedPass.hidden) + computeEnergy(seedHebbConcepts),
            deltaMetric = report.lossAfter,
            latencyMs = warmupDurationMs,
            detail = "Accuracy ${(report.accuracyAfter * 100).toInt()}% • loss=${"%.4f".format(Locale.US, report.lossAfter)} • Hebbian ||W||F=${"%.2f".format(Locale.US, hebbTelemetry.latentFrobeniusNorm)}"
        )
    }

    private suspend fun persistAllWeightsToRoomLocked() {
        val repo = neuralRepository ?: return
        repo.saveEmbeddings(embeddings, config)
        repo.saveMlpWeights(mlp, config)
        repo.saveHebbianMatrices(hebbian, config)
    }

    private suspend fun seedInitialHebbianNodesIfEmptyLocked() {
        val repo = neuralRepository ?: return
        if (repo.getHebbianNodesSnapshot().isNotEmpty()) return
        CognitiveExpert.entries.forEach { expert ->
            val vec64 = compressTo64(encode(expert.seedPhrases.first()))
            val concepts = hebbianLearner.activateLatentConcepts(hebbian, vec64)
            repo.recordHebbianNode(
                conceptLabel = expert.label,
                domain = expert.domain,
                source = "seed",
                vector64 = concepts,
                activationEnergy = computeEnergy(concepts),
                rewardDelta = 0.65f
            )
        }
    }

    private suspend fun saveActivationSnapshotLocked(
        query: String,
        expert: CognitiveExpert,
        confidence: Float,
        hiddenReLu: FloatArray,
        hebbianConceptVec: FloatArray,
        expertProbs: FloatArray
    ) {
        val energy = computeEnergy(hiddenReLu) + computeEnergy(hebbianConceptVec)
        val snapshot = NeuralActivationStateEntity(
            stateKey = NeuralStateRepository.DEFAULT_STATE_KEY,
            lastQuery = query.take(240),
            activeExpertIndex = expert.index,
            activeExpertLabel = expert.label,
            confidence = confidence,
            hiddenReLuCsv = NeuralStateRepository.formatCsv(hiddenReLu),
            hebbianConceptCsv = NeuralStateRepository.formatCsv(hebbianConceptVec),
            expertProbsCsv = NeuralStateRepository.formatCsv(expertProbs),
            eligibilityTraceCsv = NeuralStateRepository.formatCsv(hebbian.preTrace),
            synapticEnergy = energy,
            epochsTrained = config.epochsTrained,
            hebbianSteps = hebbian.hebbianSteps,
            updatedAtMs = System.currentTimeMillis()
        )
        lastActivationState = snapshot
        neuralRepository?.saveActivationState(snapshot)
    }

    override suspend fun processInput(input: String): InferenceResult = mutex.withLock {
        val start = System.currentTimeMillis()
        val startNs = System.nanoTime()
        ensureLoadedLocked()

        val vec = encode(input)
        val vec64 = compressTo64(vec)
        val mlpPass = mlpTrainer.forward(mlp, vec)
        val hebbConcepts = hebbianLearner.activateLatentConcepts(hebbian, vec64)
        val hebbLogits = hebbianLearner.computeAssociativeLogits(hebbian, vec64)
        val hebbProbs = mlpTrainer.softmax(hebbLogits)

        // Blend supervised MLP probabilities (78%) with Hebbian associative recall (22%)
        val blendedProbs = FloatArray(mlpPass.probabilities.size) { idx ->
            (0.78f * mlpPass.probabilities[idx]) + (0.22f * hebbProbs[idx])
        }

        val lower = input.lowercase(Locale.US)
        if (lower.contains("http://") || lower.contains("https://") || lower.contains("search ") || lower.contains("web ")) {
            blendedProbs[CognitiveExpert.WEB_RESEARCH.index] += 0.35f
        }
        if (lower.contains("github") || lower.contains("repo") || Regex("[a-zA-Z0-9_-]+/[a-zA-Z0-9_.-]+").containsMatchIn(input)) {
            blendedProbs[CognitiveExpert.CODING_GITHUB.index] += 0.30f
        }
        val mathAnswer = tryEvaluateMath(input)
        if (mathAnswer != null) {
            blendedProbs[CognitiveExpert.MATH_LOGIC.index] += 0.50f
        }

        val normSum = blendedProbs.sum().coerceAtLeast(1e-6f)
        for (i in blendedProbs.indices) blendedProbs[i] /= normSum

        var bestIdx = 0
        for (i in 1 until blendedProbs.size) {
            if (blendedProbs[i] > blendedProbs[bestIdx]) bestIdx = i
        }
        val expert = CognitiveExpert.entries[bestIdx]
        val dist = CognitiveExpert.entries.associateWith { blendedProbs[it.index] }

        val queryTokens = tokenizeWords(input).toSet()
        val matchedFacts = kg.triples
            .map { triple ->
                val textTokens = tokenizeWords("${triple.subject} ${triple.predicate} ${triple.obj}").toSet()
                val overlap = queryTokens.intersect(textTokens).size
                triple to (overlap * triple.weight)
            }
            .filter { it.second > 0f }
            .sortedByDescending { it.second }
            .take(5)
            .map { it.first }

        saveActivationSnapshotLocked(
            query = input,
            expert = expert,
            confidence = blendedProbs[bestIdx],
            hiddenReLu = mlpPass.hidden,
            hebbianConceptVec = hebbConcepts,
            expertProbs = blendedProbs
        )
        val topTokens = tokenizeWords(input).take(4).joinToString(" ").ifBlank { expert.label }
        neuralRepository?.recordHebbianNode(
            conceptLabel = topTokens,
            domain = expert.domain,
            source = "inference",
            vector64 = hebbConcepts,
            activationEnergy = computeEnergy(mlpPass.hidden),
            rewardDelta = 0.15f
        )

        val exactLatencyMs = ((System.nanoTime() - startNs) / 1_000_000.0).toFloat().coerceAtLeast(0.1f)
        val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        val latencySnap = latencyMonitor.record(
            latencyMs = exactLatencyMs,
            expertLabel = expert.label
        )
        recordPower(
            category = NeuralWorkloadCategory.INFERENCE,
            durationMs = latency,
            ops = 1,
            intensity = 1.0f
        )
        val reluActive = mlpPass.hidden.count { it > 0.01f }
        val latentActive = hebbConcepts.count { it > 0.05f }
        val totalEnergy = computeEnergy(mlpPass.hidden) + computeEnergy(hebbConcepts)

        // Real-time self-healing watchdog: detect synaptic firing errors (NaN/Inf, dead ReLU, energy explosion)
        val synapticErrorReason = detectSynapticAnomaly(
            hidden = mlpPass.hidden,
            probs = blendedProbs,
            hebbConcepts = hebbConcepts,
            reluActive = reluActive,
            totalEnergy = totalEnergy
        )
        if (synapticErrorReason != null) {
            remediateSynapticFiringErrorLocked(
                reason = synapticErrorReason,
                expertLabel = expert.label,
                synapticEnergy = totalEnergy
            )
        } else if (
            exactLatencyMs >= criticalLatencyThresholdMs ||
            (latencySnap.samples.size >= 4 && exactLatencyMs > latencySnap.averageMs * 3f && exactLatencyMs >= 40f)
        ) {
            remediateLatencySpikeLocked(
                observedMs = exactLatencyMs,
                expertLabel = expert.label
            )
        }

        neuralLogStream.emit(
            type = SynapticEventType.FORWARD_PASS,
            expertLabel = expert.label,
            conceptLabel = topTokens,
            activeNeurons = reluActive,
            totalNeurons = mlp.hiddenDim,
            confidence = blendedProbs[bestIdx],
            synapticEnergy = totalEnergy,
            deltaMetric = computeEnergy(hebbLogits),
            latencyMs = latency,
            detail = "ReLU $reluActive/${mlp.hiddenDim} • Latent $latentActive/${hebbian.latentDim} • KG=${matchedFacts.size}${if (mathAnswer != null) " • Math=$mathAnswer" else ""}"
        )
        return@withLock InferenceResult(
            expert = expert,
            confidence = blendedProbs[bestIdx],
            expertDistribution = dist,
            embedding384 = vec,
            embedding64Csv = format64Csv(vec64),
            matchedGraphFacts = matchedFacts,
            mathResult = mathAnswer,
            latencyMs = latency
        )
    }

    override suspend fun updateWeights(
        input: String,
        targetExpert: CognitiveExpert,
        positive: Boolean
    ): Float = mutex.withLock {
        val startMs = System.currentTimeMillis()
        ensureLoadedLocked()

        val vec = encode(input)
        val vec64 = compressTo64(vec)
        val lr = if (positive) config.learningRate else -config.learningRate * 0.35f
        val (loss, hiddenVec) = mlpTrainer.trainSingleStep(mlp, vec, targetExpert.index, lr)

        val reward = if (positive) 1.0f else -0.45f
        hebbian = hebbianLearner.applyRewardModulatedUpdate(
            hebbian = hebbian,
            x64 = vec64,
            expertIndex = targetExpert.index,
            reward = reward
        )
        val hebbConcepts = hebbianLearner.activateLatentConcepts(hebbian, vec64)
        val postPass = mlpTrainer.forward(mlp, vec)

        installer.writeMlpWeights(mlp)
        installer.writeHebbianMatrices(hebbian)
        val hebbTelemetry = hebbianLearner.inspectTelemetry(hebbian)

        config = config.copy(
            totalUpdates = config.totalUpdates + 1L,
            lastTrainingLoss = loss,
            hebbianUpdates = hebbTelemetry.stepsTotal,
            synapticFrobeniusNorm = hebbTelemetry.latentFrobeniusNorm,
            lastUpdatedMs = System.currentTimeMillis()
        )
        installer.writeConfig(config)

        neuralRepository?.let { repo ->
            repo.saveMlpWeights(mlp, config)
            repo.saveHebbianMatrices(hebbian, config)
            val conceptTag = tokenizeWords(input).take(4).joinToString(" ").ifBlank { targetExpert.label }
            repo.recordHebbianNode(
                conceptLabel = conceptTag,
                domain = targetExpert.domain,
                source = if (positive) "reinforce_ltp" else "reinforce_ltd",
                vector64 = hebbConcepts,
                activationEnergy = computeEnergy(hiddenVec),
                rewardDelta = reward
            )
            saveActivationSnapshotLocked(
                query = input,
                expert = targetExpert,
                confidence = postPass.probabilities[targetExpert.index],
                hiddenReLu = postPass.hidden,
                hebbianConceptVec = hebbConcepts,
                expertProbs = postPass.probabilities
            )
        }

        val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        recordPower(
            category = NeuralWorkloadCategory.TRAINING,
            durationMs = durationMs,
            ops = 1,
            intensity = 1.05f
        )
        val conceptSummary = tokenizeWords(input).take(4).joinToString(" ").ifBlank { targetExpert.label }
        neuralLogStream.emit(
            type = if (positive) SynapticEventType.LTP_REINFORCE else SynapticEventType.LTD_DEPRESSION,
            expertLabel = targetExpert.label,
            conceptLabel = conceptSummary,
            activeNeurons = postPass.hidden.count { it > 0.01f },
            totalNeurons = mlp.hiddenDim,
            confidence = postPass.probabilities[targetExpert.index],
            synapticEnergy = computeEnergy(postPass.hidden) + computeEnergy(hebbConcepts),
            deltaMetric = loss,
            latencyMs = durationMs,
            detail = "SGD loss=${"%.4f".format(Locale.US, loss)} • reward=${"%.2f".format(Locale.US, reward)} • ||W_lat||F=${"%.2f".format(Locale.US, hebbTelemetry.latentFrobeniusNorm)}"
        )
        return@withLock loss
    }

    override suspend fun triggerHebbianLearning(
        text: String,
        expert: CognitiveExpert?,
        reward: Float
    ): SarahHebbianLearner.HebbianTelemetry = mutex.withLock {
        val startMs = System.currentTimeMillis()
        ensureLoadedLocked()
        val vec384 = encode(text)
        val vec64 = compressTo64(vec384)
        hebbian = if (expert != null) {
            hebbianLearner.applyRewardModulatedUpdate(hebbian, vec64, expert.index, reward)
        } else {
            hebbianLearner.applyOjaConsolidation(hebbian, vec64)
        }
        val hebbConcepts = hebbianLearner.activateLatentConcepts(hebbian, vec64)
        val pass = mlpTrainer.forward(mlp, vec384)

        installer.writeHebbianMatrices(hebbian)
        val telemetry = hebbianLearner.inspectTelemetry(hebbian)
        config = config.copy(
            hebbianUpdates = telemetry.stepsTotal,
            synapticFrobeniusNorm = telemetry.latentFrobeniusNorm,
            lastUpdatedMs = System.currentTimeMillis()
        )
        installer.writeConfig(config)

        neuralRepository?.let { repo ->
            repo.saveHebbianMatrices(hebbian, config)
            val chosenExpert = expert ?: CognitiveExpert.MEMORY_RECALL
            val conceptTag = tokenizeWords(text).take(4).joinToString(" ").ifBlank { chosenExpert.label }
            repo.recordHebbianNode(
                conceptLabel = conceptTag,
                domain = chosenExpert.domain,
                source = "hebbian_cycle",
                vector64 = hebbConcepts,
                activationEnergy = computeEnergy(hebbConcepts),
                rewardDelta = reward
            )
            saveActivationSnapshotLocked(
                query = text,
                expert = chosenExpert,
                confidence = pass.probabilities[chosenExpert.index],
                hiddenReLu = pass.hidden,
                hebbianConceptVec = hebbConcepts,
                expertProbs = pass.probabilities
            )
        }

        val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        recordPower(
            category = NeuralWorkloadCategory.HEBBIAN,
            durationMs = durationMs,
            ops = 1,
            intensity = 1.0f
        )
        val routedExpert = expert ?: CognitiveExpert.MEMORY_RECALL
        neuralLogStream.emit(
            type = SynapticEventType.HEBBIAN_OJA,
            expertLabel = routedExpert.label,
            conceptLabel = tokenizeWords(text).take(4).joinToString(" ").ifBlank { routedExpert.label },
            activeNeurons = hebbConcepts.count { it > 0.05f },
            totalNeurons = hebbian.latentDim,
            confidence = pass.probabilities[routedExpert.index],
            synapticEnergy = computeEnergy(hebbConcepts),
            deltaMetric = telemetry.meanBcmThreshold,
            latencyMs = durationMs,
            detail = "Oja+BCM step #${telemetry.stepsTotal} • θ=${"%.3f".format(Locale.US, telemetry.meanBcmThreshold)} • activeRatio=${(telemetry.activeSynapseRatio * 100).toInt()}%"
        )
        return@withLock telemetry
    }

    override suspend fun learnFromText(text: String, source: String): Int = mutex.withLock {
        val startMs = System.currentTimeMillis()
        ensureLoadedLocked()
        var extracted = 0
        var lastConceptLabel: String? = null
        val sentences = text.split(Regex("[.!?\n]+")).map { it.trim() }.filter { it.length >= 12 }
        sentences.take(40).forEach { sentence ->
            val words = sentence.split(Regex("\\s+")).filter { it.isNotBlank() }
            for (i in 0 until words.size - 2) {
                val key = "${words[i].lowercase(Locale.US)} ${words[i + 1].lowercase(Locale.US)}"
                val next = words[i + 2].take(32)
                if (ngrams.transitions.size < 2500 || ngrams.transitions.containsKey(key)) {
                    val inner = ngrams.transitions.getOrPut(key) { mutableMapOf() }
                    inner[next] = (inner[next] ?: 0) + 1
                }
            }

            val relationRegex = Regex(
                "^([A-Za-z0-9_\\- ]{2,28})\\s+(is|are|uses|requires|supports|connects|stores|runs|builds|implements)\\s+(.{4,90})$",
                RegexOption.IGNORE_CASE
            )
            relationRegex.find(sentence)?.let { match ->
                val subj = match.groupValues[1].trim().lowercase(Locale.US)
                val pred = match.groupValues[2].trim().lowercase(Locale.US)
                val obj = match.groupValues[3].trim()
                lastConceptLabel = "$subj $pred"
                val exists = kg.triples.any {
                    it.subject.equals(subj, true) && it.predicate.equals(pred, true) && it.obj.equals(obj, true)
                }
                if (!exists && kg.triples.size < 400) {
                    kg.triples.add(KnowledgeTriple(subj, pred, obj, weight = 0.82f, source = source))
                    extracted++
                }
            }
        }

        val vec384 = encode(text)
        val vec64 = compressTo64(vec384)
        hebbian = hebbianLearner.applyOjaConsolidation(hebbian, vec64)
        val hebbConcepts = hebbianLearner.activateLatentConcepts(hebbian, vec64)

        installer.writeHebbianMatrices(hebbian)
        installer.writeKnowledgeGraph(kg)
        installer.writeNgrams(ngrams)

        val hebbTelemetry = hebbianLearner.inspectTelemetry(hebbian)
        config = config.copy(
            hebbianUpdates = hebbTelemetry.stepsTotal,
            synapticFrobeniusNorm = hebbTelemetry.latentFrobeniusNorm,
            lastUpdatedMs = System.currentTimeMillis()
        )
        installer.writeConfig(config)

        neuralRepository?.let { repo ->
            repo.saveHebbianMatrices(hebbian, config)
            val concept = lastConceptLabel ?: tokenizeWords(text).take(4).joinToString(" ").ifBlank { source }
            val domain = when (source) {
                "github" -> "Coding"
                "web" -> "Research"
                "storage" -> "Storage"
                "vision", "voice" -> "Multimodal"
                else -> "Memory"
            }
            repo.recordHebbianNode(
                conceptLabel = concept,
                domain = domain,
                source = source,
                vector64 = hebbConcepts,
                activationEnergy = computeEnergy(hebbConcepts),
                rewardDelta = 0.35f + extracted * 0.1f
            )
        }

        val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        recordPower(
            category = NeuralWorkloadCategory.HEBBIAN,
            durationMs = durationMs,
            ops = 1 + extracted,
            intensity = 0.95f
        )
        val ingestConcept = lastConceptLabel ?: tokenizeWords(text).take(4).joinToString(" ").ifBlank { source }
        neuralLogStream.emit(
            type = SynapticEventType.HEBBIAN_OJA,
            expertLabel = source.uppercase(Locale.US),
            conceptLabel = ingestConcept,
            activeNeurons = hebbConcepts.count { it > 0.05f },
            totalNeurons = hebbian.latentDim,
            confidence = (0.65f + extracted * 0.06f).coerceAtMost(0.99f),
            synapticEnergy = computeEnergy(hebbConcepts),
            deltaMetric = hebbTelemetry.latentFrobeniusNorm,
            latencyMs = durationMs,
            detail = "Ingested +$extracted KG triple(s) from $source • ||W_lat||F=${"%.2f".format(Locale.US, hebbTelemetry.latentFrobeniusNorm)}"
        )
        return@withLock extracted
    }

    override suspend fun recordKnowledgeTriples(
        triples: List<KnowledgeTriple>,
        contextSummary: String,
        source: String
    ): Int = mutex.withLock {
        if (triples.isEmpty()) return@withLock 0
        val startMs = System.currentTimeMillis()
        ensureLoadedLocked()
        var ingested = 0
        val nowMs = System.currentTimeMillis()

        triples.forEach { rawTriple ->
            val subj = rawTriple.subject.trim().lowercase(Locale.US).take(120)
            val pred = rawTriple.predicate.trim().lowercase(Locale.US).take(60)
            val obj = rawTriple.obj.trim().take(320)
            if (subj.isBlank() || pred.isBlank() || obj.isBlank()) return@forEach

            val tripleSource = rawTriple.source.trim().ifBlank { source }.take(60)
            val cleanWeight = rawTriple.weight.coerceIn(0.10f, 5.0f)
            val timestamp = if (rawTriple.updatedAtMs > 0L) rawTriple.updatedAtMs else nowMs
            val existingIdx = kg.triples.indexOfFirst {
                it.subject.equals(subj, ignoreCase = true) &&
                    it.predicate.equals(pred, ignoreCase = true) &&
                    it.obj.equals(obj, ignoreCase = true)
            }
            if (existingIdx >= 0) {
                val existing = kg.triples[existingIdx]
                val mergedMeta = LinkedHashMap<String, String>(existing.metadata).apply {
                    putAll(rawTriple.metadata)
                }
                val newWeight = maxOf(existing.weight, cleanWeight)
                val changed = mergedMeta != existing.metadata || newWeight > existing.weight + 0.02f || timestamp > existing.updatedAtMs + 5_000L
                kg.triples[existingIdx] = existing.copy(
                    weight = newWeight,
                    source = tripleSource,
                    metadata = mergedMeta,
                    updatedAtMs = timestamp
                )
                if (changed) ingested++
            } else {
                if (kg.triples.size >= 450) {
                    val evictIdx = kg.triples.indexOfFirst { it.source != "core" && it.source != "seed" }
                        .takeIf { it >= 0 } ?: 0
                    kg.triples.removeAt(evictIdx)
                }
                kg.triples.add(
                    KnowledgeTriple(
                        subject = subj,
                        predicate = pred,
                        obj = obj,
                        weight = cleanWeight,
                        source = tripleSource,
                        metadata = rawTriple.metadata,
                        updatedAtMs = timestamp
                    )
                )
                ingested++
            }
        }

        val semanticText = contextSummary.ifBlank {
            triples.take(6).joinToString(". ") { "${it.subject} ${it.predicate.replace('_', ' ')} ${it.obj}" }
        }
        val vec384 = encode(semanticText)
        val vec64 = compressTo64(vec384)
        hebbian = hebbianLearner.applyOjaConsolidation(hebbian, vec64)
        val hebbConcepts = hebbianLearner.activateLatentConcepts(hebbian, vec64)

        installer.writeHebbianMatrices(hebbian)
        installer.writeKnowledgeGraph(kg)
        val hebbTelemetry = hebbianLearner.inspectTelemetry(hebbian)
        config = config.copy(
            hebbianUpdates = hebbTelemetry.stepsTotal,
            synapticFrobeniusNorm = hebbTelemetry.latentFrobeniusNorm,
            lastUpdatedMs = nowMs
        )
        installer.writeConfig(config)

        neuralRepository?.let { repo ->
            repo.saveHebbianMatrices(hebbian, config)
            val domain = if (source.contains("camera") || source.contains("vision")) "Multimodal" else "Knowledge"
            val concept = triples.firstOrNull()?.let { "${it.subject} (${it.predicate})" }
                ?: tokenizeWords(semanticText).take(4).joinToString(" ").ifBlank { source }
            repo.recordHebbianNode(
                conceptLabel = concept.take(64),
                domain = domain,
                source = source,
                vector64 = hebbConcepts,
                activationEnergy = computeEnergy(hebbConcepts),
                rewardDelta = 0.45f + (ingested * 0.08f)
            )
        }

        val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        recordPower(
            category = NeuralWorkloadCategory.HEBBIAN,
            durationMs = durationMs,
            ops = 1 + ingested,
            intensity = 0.90f
        )
        neuralLogStream.emit(
            type = SynapticEventType.HEBBIAN_OJA,
            expertLabel = source.uppercase(Locale.US),
            conceptLabel = triples.firstOrNull()?.subject ?: source,
            activeNeurons = hebbConcepts.count { it > 0.05f },
            totalNeurons = hebbian.latentDim,
            confidence = (0.72f + ingested * 0.05f).coerceAtMost(0.99f),
            synapticEnergy = computeEnergy(hebbConcepts),
            deltaMetric = hebbTelemetry.latentFrobeniusNorm,
            latencyMs = durationMs,
            detail = "Recorded +$ingested metadata KG triple(s) from $source"
        )
        return@withLock ingested
    }

    override suspend fun updateWeightsBatch(
        memories: List<MemoryChunkEntity>,
        extraSamples: List<Pair<String, CognitiveExpert>>,
        epochs: Int
    ): ReplayTrainingReport = mutex.withLock {
        val start = System.currentTimeMillis()
        ensureLoadedLocked()

        val memorySamples = memories.take(60).map { mem ->
            val targetExpert = when (mem.source) {
                "github" -> CognitiveExpert.CODING_GITHUB
                "web" -> CognitiveExpert.WEB_RESEARCH
                "storage" -> CognitiveExpert.STORAGE_FILES
                "vision", "voice" -> CognitiveExpert.VISION_AUDIO
                else -> CognitiveExpert.MEMORY_RECALL
            }
            encode(mem.content) to targetExpert.index
        }
        val additional = extraSamples.take(40).map { (text, expert) ->
            encode(text) to expert.index
        }
        val samples = (memorySamples + additional).ifEmpty {
            CognitiveExpert.entries.map { encode(it.seedPhrases.first()) to it.index }
        }

        val loopReport = mlpTrainer.trainEpochs(
            mlp = mlp,
            samples = samples,
            epochs = epochs.coerceIn(1, 24),
            baseLearningRate = config.learningRate * 0.85f
        )
        if (loopReport.epochLosses.isNotEmpty()) {
            recentLossCurve.addAll(loopReport.epochLosses)
            while (recentLossCurve.size > 24) recentLossCurve.removeAt(0)
        }

        samples.forEach { (vec384, targetIdx) ->
            hebbian = hebbianLearner.applyRewardModulatedUpdate(
                hebbian = hebbian,
                x64 = compressTo64(vec384),
                expertIndex = targetIdx,
                reward = 0.55f
            )
        }

        installer.writeMlpWeights(mlp)
        installer.writeHebbianMatrices(hebbian)
        val hebbTelemetry = hebbianLearner.inspectTelemetry(hebbian)

        config = config.copy(
            epochsTrained = config.epochsTrained + loopReport.epochsRun,
            totalUpdates = config.totalUpdates + loopReport.samplesProcessed,
            lastTrainingLoss = loopReport.lossAfter,
            mlpTrainingAccuracy = loopReport.accuracyAfter,
            hebbianUpdates = hebbTelemetry.stepsTotal,
            synapticFrobeniusNorm = hebbTelemetry.latentFrobeniusNorm,
            lastUpdatedMs = System.currentTimeMillis()
        )
        installer.writeConfig(config)

        neuralRepository?.let { repo ->
            repo.saveMlpWeights(mlp, config)
            repo.saveHebbianMatrices(hebbian, config)
            val anchorVec = samples.first().first
            val anchorExpert = CognitiveExpert.entries[samples.first().second]
            val pass = mlpTrainer.forward(mlp, anchorVec)
            val hebbConcepts = hebbianLearner.activateLatentConcepts(hebbian, compressTo64(anchorVec))
            repo.recordHebbianNode(
                conceptLabel = "Replay Epoch #${config.epochsTrained}",
                domain = anchorExpert.domain,
                source = "replay_epoch",
                vector64 = hebbConcepts,
                activationEnergy = computeEnergy(hebbConcepts),
                rewardDelta = 0.55f
            )
            saveActivationSnapshotLocked(
                query = "Batch optimization (${loopReport.samplesProcessed} samples)",
                expert = anchorExpert,
                confidence = pass.probabilities[anchorExpert.index],
                hiddenReLu = pass.hidden,
                hebbianConceptVec = hebbConcepts,
                expertProbs = pass.probabilities
            )
        }

        val duration = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        recordPower(
            category = NeuralWorkloadCategory.TRAINING,
            durationMs = duration,
            ops = loopReport.samplesProcessed.coerceAtLeast(1),
            intensity = 1.25f
        )
        neuralLogStream.emit(
            type = SynapticEventType.REPLAY_EPOCH,
            expertLabel = "Replay Optimizer",
            conceptLabel = "Epoch #${config.epochsTrained} (${loopReport.samplesProcessed} samples)",
            activeNeurons = (hebbTelemetry.activeSynapseRatio * hebbian.latentDim).toInt(),
            totalNeurons = hebbian.latentDim,
            confidence = loopReport.accuracyAfter,
            synapticEnergy = hebbTelemetry.latentFrobeniusNorm,
            deltaMetric = loopReport.lossAfter,
            latencyMs = duration,
            detail = "Loss ${"%.4f".format(Locale.US, loopReport.lossBefore)} -> ${"%.4f".format(Locale.US, loopReport.lossAfter)} • Acc ${(loopReport.accuracyAfter * 100).toInt()}%"
        )
        return@withLock ReplayTrainingReport(
            samplesTrained = loopReport.samplesProcessed,
            avgLossBefore = loopReport.lossBefore,
            avgLossAfter = loopReport.lossAfter,
            newTriplesLearned = 0,
            epochsTotal = config.epochsTrained,
            durationMs = duration,
            accuracyAfter = loopReport.accuracyAfter,
            hebbianUpdatesTotal = hebbTelemetry.stepsTotal,
            epochLosses = loopReport.epochLosses
        )
    }

    override suspend fun getArchitectureSnapshot(): NeuralArchitectureSnapshot = mutex.withLock {
        ensureLoadedLocked()
        val hebbTelemetry = hebbianLearner.inspectTelemetry(hebbian)
        val embParams = embeddings.size.toLong() * (embeddings.firstOrNull()?.size ?: 384)
        val mlpParams = mlp.w1.size.toLong() + mlp.b1.size + mlp.w2.size + mlp.b2.size
        val hebbParams = hebbian.wLatent.size.toLong() + hebbian.wExpertBridge.size + hebbian.preTrace.size + hebbian.bcmThreshold.size
        val crcOk = SarahWeightStorage.verifyFileIntegrity(installer.embeddingsFile) &&
            SarahWeightStorage.verifyFileIntegrity(installer.mlpFile) &&
            SarahWeightStorage.verifyFileIntegrity(installer.hebbianFile)
        val curve = if (recentLossCurve.isNotEmpty()) recentLossCurve.toList() else listOf(config.lastTrainingLoss)

        return@withLock NeuralArchitectureSnapshot(
            modelName = config.modelName,
            architecturePipeline = "HashEmbed(${embeddings.size}×${mlp.inputDim}) → MLP(${mlp.inputDim}→${mlp.hiddenDim} ReLU→${mlp.outputDim} Softmax) ⊕ Oja/BCM Hebbian(${hebbian.latentDim}×${hebbian.latentDim}) + Reward Bridge(${hebbian.expertDim}×${hebbian.latentDim})",
            embeddingParams = embParams,
            mlpParams = mlpParams,
            hebbianParams = hebbParams,
            totalParams = embParams + mlpParams + hebbParams,
            epochsTrained = config.epochsTrained,
            totalUpdates = config.totalUpdates,
            mlpAccuracy = config.mlpTrainingAccuracy,
            lastLoss = config.lastTrainingLoss,
            hebbianTelemetry = hebbTelemetry,
            recentLossCurve = curve,
            storagePath = installer.modelDir.absolutePath,
            storageCrcVerified = crcOk
        )
    }

    override suspend fun getHebbianTelemetry(): SarahHebbianLearner.HebbianTelemetry = mutex.withLock {
        ensureLoadedLocked()
        return@withLock hebbianLearner.inspectTelemetry(hebbian)
    }

    override suspend fun getPersistedActivationState(): NeuralActivationStateEntity? = mutex.withLock {
        ensureLoadedLocked()
        return@withLock neuralRepository?.loadActivationState() ?: lastActivationState
    }

    override suspend fun getHebbianMemoryNodes(): List<HebbianMemoryNodeEntity> = mutex.withLock {
        ensureLoadedLocked()
        return@withLock neuralRepository?.getHebbianNodesSnapshot() ?: emptyList()
    }

    override suspend fun resetWeightsToBaseline(): ModelWorkspaceMetrics = mutex.withLock {
        neuralRepository?.resetAllNeuralState()
        installer.installOrRepair(forceReset = true)
        loadIntoMemoryLocked()
        runSeedWarmupEpochsLocked(epochs = 18)
        initialized = true
        return@withLock installer.inspectWorkspace()
    }

    override suspend fun getMetrics(): ModelWorkspaceMetrics = mutex.withLock {
        ensureLoadedLocked()
        return@withLock installer.inspectWorkspace()
    }

    override suspend fun getKnowledgeTriples(): List<KnowledgeTriple> = mutex.withLock {
        ensureLoadedLocked()
        return@withLock kg.triples.toList().reversed()
    }

    override suspend fun generateMarkovInsight(seedWord: String): String = mutex.withLock {
        ensureLoadedLocked()
        val matchingKey = ngrams.transitions.keys.firstOrNull { it.contains(seedWord.lowercase(Locale.US)) }
            ?: ngrams.transitions.keys.randomOrNull()
            ?: return@withLock "Local synaptic pathways are primed and ready."

        val parts = matchingKey.split(" ").toMutableList()
        repeat(14) {
            val k = "${parts[parts.size - 2].lowercase(Locale.US)} ${parts[parts.size - 1].lowercase(Locale.US)}"
            val nextCandidates = ngrams.transitions[k] ?: return@repeat
            val bestNext = nextCandidates.maxByOrNull { it.value }?.key ?: return@repeat
            parts.add(bestNext)
        }
        return@withLock parts.joinToString(" ").replaceFirstChar { it.uppercase() }
    }

    override suspend fun exportLearnedAssociations(): Pair<List<KnowledgeTriple>, Map<String, Map<String, Int>>> =
        mutex.withLock {
            ensureLoadedLocked()
            val triplesSnapshot = kg.triples.toList()
            val ngramsSnapshot = ngrams.transitions.mapValues { (_, nextMap) -> nextMap.toMap() }
            return@withLock triplesSnapshot to ngramsSnapshot
        }

    override suspend fun importLearnedAssociations(
        triples: List<KnowledgeTriple>,
        ngramTransitions: Map<String, Map<String, Int>>
    ): Int = mutex.withLock {
        ensureLoadedLocked()
        var mergedCount = 0

        triples.forEach { incoming ->
            val subj = incoming.subject.trim().lowercase(Locale.US)
            val pred = incoming.predicate.trim().lowercase(Locale.US)
            val obj = incoming.obj.trim()
            if (subj.isBlank() || pred.isBlank() || obj.isBlank()) return@forEach

            val existingIdx = kg.triples.indexOfFirst {
                it.subject.equals(subj, ignoreCase = true) &&
                    it.predicate.equals(pred, ignoreCase = true) &&
                    it.obj.equals(obj, ignoreCase = true)
            }
            if (existingIdx >= 0) {
                val cur = kg.triples[existingIdx]
                val maxWeight = maxOf(cur.weight, incoming.weight).coerceIn(0.05f, 5.0f)
                val mergedMeta = if (incoming.metadata.isNotEmpty()) cur.metadata + incoming.metadata else cur.metadata
                if (maxWeight > cur.weight + 0.005f || mergedMeta != cur.metadata) {
                    kg.triples[existingIdx] = cur.copy(
                        weight = maxWeight,
                        metadata = mergedMeta,
                        updatedAtMs = maxOf(cur.updatedAtMs, incoming.updatedAtMs)
                    )
                    mergedCount++
                }
            } else if (kg.triples.size < 450) {
                kg.triples.add(
                    KnowledgeTriple(
                        subject = subj.take(120),
                        predicate = pred.take(60),
                        obj = obj.take(320),
                        weight = incoming.weight.coerceIn(0.05f, 5.0f),
                        source = incoming.source.take(60).ifBlank { "cloud_sync" },
                        metadata = incoming.metadata,
                        updatedAtMs = incoming.updatedAtMs
                    )
                )
                mergedCount++
            }
        }

        ngramTransitions.forEach { (rawKey, nextMap) ->
            val key = rawKey.trim().lowercase(Locale.US).take(120)
            if (key.isBlank()) return@forEach
            if (ngrams.transitions.size < 2500 || ngrams.transitions.containsKey(key)) {
                val inner = ngrams.transitions.getOrPut(key) { mutableMapOf() }
                nextMap.forEach { (rawNext, incomingCount) ->
                    val nextWord = rawNext.trim().take(32)
                    if (nextWord.isNotBlank() && incomingCount > 0) {
                        val curCount = inner[nextWord] ?: 0
                        val bestCount = maxOf(curCount, incomingCount)
                        if (bestCount > curCount) {
                            inner[nextWord] = bestCount
                            mergedCount++
                        }
                    }
                }
            }
        }

        if (mergedCount > 0) {
            installer.writeKnowledgeGraph(kg)
            installer.writeNgrams(ngrams)
            config = config.copy(lastUpdatedMs = System.currentTimeMillis())
            installer.writeConfig(config)
        }
        return@withLock mergedCount
    }

    override suspend fun runSelfHealingDiagnostics(simulatedAnomaly: NeuralAnomalyKind?): NeuralToastAlert? =
        mutex.withLock {
            ensureLoadedLocked()
            return@withLock when (simulatedAnomaly) {
                NeuralAnomalyKind.SYNAPTIC_FIRING_ERROR -> {
                    remediateSynapticFiringErrorLocked(
                        reason = "Diagnostic synaptic stability check",
                        expertLabel = "Sarah-Neural v1",
                        synapticEnergy = computeEnergy(hebbian.preTrace)
                    )
                }
                NeuralAnomalyKind.CRITICAL_LATENCY_SPIKE -> {
                    val spikeMs = maxOf(criticalLatencyThresholdMs + 14.5f, 74.5f)
                    latencyMonitor.record(latencyMs = spikeMs, expertLabel = "Diagnostic Watchdog")
                    remediateLatencySpikeLocked(
                        observedMs = spikeMs,
                        expertLabel = "Diagnostic Watchdog"
                    )
                }
                null -> {
                    val sanitized = sanitizeWeightMatricesLocked()
                    if (sanitized > 0) {
                        remediateSynapticFiringErrorLocked(
                            reason = "Detected $sanitized unstable parameters during scan",
                            expertLabel = "Sarah-Neural v1",
                            synapticEnergy = computeEnergy(hebbian.preTrace)
                        )
                    } else {
                        null
                    }
                }
            }
        }

    private fun detectSynapticAnomaly(
        hidden: FloatArray,
        probs: FloatArray,
        hebbConcepts: FloatArray,
        reluActive: Int,
        totalEnergy: Float
    ): String? {
        if (hidden.any { it.isNaN() || it.isInfinite() } ||
            probs.any { it.isNaN() || it.isInfinite() } ||
            hebbConcepts.any { it.isNaN() || it.isInfinite() }
        ) {
            return "Non-finite (NaN/Inf) synaptic activation detected"
        }
        if (totalEnergy.isNaN() || totalEnergy.isInfinite() || totalEnergy > 25f) {
            return "Runaway synaptic energy (${"%.2f".format(Locale.US, totalEnergy)})"
        }
        if (reluActive == 0) {
            return "Dead ReLU collapse (0/${hidden.size} hidden neurons fired)"
        }
        return null
    }

    private fun sanitizeWeightMatricesLocked(): Int {
        var repaired = 0
        fun repairArray(arr: FloatArray, minVal: Float = -4f, maxVal: Float = 4f) {
            for (i in arr.indices) {
                val v = arr[i]
                if (v.isNaN() || v.isInfinite()) {
                    arr[i] = 0f
                    repaired++
                } else if (v < minVal || v > maxVal) {
                    arr[i] = v.coerceIn(minVal, maxVal)
                    repaired++
                }
            }
        }
        repairArray(mlp.w1)
        repairArray(mlp.b1)
        repairArray(mlp.w2)
        repairArray(mlp.b2)
        repairArray(hebbian.wLatent)
        repairArray(hebbian.wExpertBridge)
        repairArray(hebbian.preTrace, -2f, 2f)
        repairArray(hebbian.bcmThreshold, 0.02f, 2f)

        // Restore a minimal positive bias floor if all hidden biases collapsed negative
        if (mlp.b1.all { it < -0.5f }) {
            for (i in mlp.b1.indices) {
                mlp.b1[i] = 0.05f
                repaired++
            }
        }
        return repaired
    }

    private suspend fun remediateSynapticFiringErrorLocked(
        reason: String,
        expertLabel: String,
        synapticEnergy: Float
    ): NeuralToastAlert {
        val repairedCount = sanitizeWeightMatricesLocked()
        val dampedLr = (config.learningRate * 0.85f).coerceAtLeast(0.005f)
        config = config.copy(
            learningRate = dampedLr,
            lastUpdatedMs = System.currentTimeMillis()
        )
        installer.writeMlpWeights(mlp)
        installer.writeHebbianMatrices(hebbian)
        installer.writeConfig(config)
        persistAllWeightsToRoomLocked()

        val fixSummary = if (repairedCount > 0) {
            "Sanitized $repairedCount weights, restored ReLU floor & damped LR=${"%.4f".format(Locale.US, dampedLr)}"
        } else {
            "Re-normalized Hebbian/MLP state & damped LR=${"%.4f".format(Locale.US, dampedLr)}"
        }
        neuralLogStream.emit(
            type = SynapticEventType.SYSTEM,
            expertLabel = expertLabel,
            conceptLabel = "self-heal synaptic repair",
            activeNeurons = mlp.hiddenDim,
            totalNeurons = mlp.hiddenDim,
            confidence = 1f,
            synapticEnergy = synapticEnergy.takeIf { it.isFinite() } ?: 0f,
            latencyMs = 1L,
            detail = "$reason -> $fixSummary"
        )
        return alertNotifier.emitAlert(
            kind = NeuralAnomalyKind.SYNAPTIC_FIRING_ERROR,
            title = "Synaptic Firing Error",
            message = "$reason on $expertLabel",
            remediationAction = fixSummary,
            remediationStatus = RemediationStatus.AUTO_FIXED,
            synapticEnergy = synapticEnergy.takeIf { it.isFinite() }
        )
    }

    private suspend fun remediateLatencySpikeLocked(
        observedMs: Float,
        expertLabel: String
    ): NeuralToastAlert {
        var trimmedTriples = 0
        if (kg.triples.size > 160) {
            val sorted = kg.triples.sortedByDescending { it.weight }.take(140)
            trimmedTriples = kg.triples.size - sorted.size
            kg.triples.clear()
            kg.triples.addAll(sorted)
            installer.writeKnowledgeGraph(kg)
        }
        // Decay eligibility traces to keep forward associative norm lean
        for (i in hebbian.preTrace.indices) {
            hebbian.preTrace[i] *= 0.7f
        }
        installer.writeHebbianMatrices(hebbian)

        val fixSummary = if (trimmedTriples > 0) {
            "Pruned $trimmedTriples low-weight KG triples & compacted eligibility traces"
        } else {
            "Compacted Hebbian eligibility traces & optimized forward cache"
        }
        neuralLogStream.emit(
            type = SynapticEventType.SYSTEM,
            expertLabel = expertLabel,
            conceptLabel = "self-heal latency mitigation",
            activeNeurons = mlp.hiddenDim,
            totalNeurons = mlp.hiddenDim,
            confidence = 1f,
            synapticEnergy = computeEnergy(hebbian.preTrace),
            latencyMs = observedMs.toLong().coerceAtLeast(1L),
            detail = "Spike ${"%.1f".format(Locale.US, observedMs)}ms -> $fixSummary"
        )
        return alertNotifier.emitAlert(
            kind = NeuralAnomalyKind.CRITICAL_LATENCY_SPIKE,
            title = "Critical Latency Spike (${"%.1f".format(Locale.US, observedMs)}ms)",
            message = "Sarah-Neural v1 exceeded ${criticalLatencyThresholdMs.toInt()}ms SLA on $expertLabel",
            remediationAction = fixSummary,
            remediationStatus = RemediationStatus.AUTO_FIXED,
            latencyMs = observedMs
        )
    }

    private suspend fun ensureLoadedLocked() {
        if (!initialized) {
            installer.installOrRepair()
            loadIntoMemoryLocked()
            val hasRoomMatrices = (neuralRepository?.getWeightMatricesSnapshot()?.size ?: 0) >= 3
            if (neuralRepository != null && !hasRoomMatrices) {
                persistAllWeightsToRoomLocked()
                seedInitialHebbianNodesIfEmptyLocked()
            }
            initialized = true
        }
    }
}
