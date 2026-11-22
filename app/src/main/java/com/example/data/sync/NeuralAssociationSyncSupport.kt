package com.example.data.sync

import com.example.ai.KnowledgeTriple
import com.example.data.cloud.CloudActivationStateDoc
import com.example.data.cloud.CloudNeuralAssociationDoc
import com.example.data.cloud.SarahCloudSyncGateway
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralStateDao
import com.example.data.local.NeuralStateRepository
import com.example.data.local.SarahDatabase
import com.example.data.local.SkillEvolutionEntity
import com.example.data.local.SkillNodeEntity
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

internal object NeuralAssociationSyncSupport {

    fun tripleDocId(triple: KnowledgeTriple): String {
        val normalized = "${triple.subject.trim().lowercase(Locale.US)}|" +
            "${triple.predicate.trim().lowercase(Locale.US)}|" +
            triple.obj.trim().lowercase(Locale.US)
        return "kg_${sha256Hex(normalized).take(24)}"
    }

    fun ngramDocId(bigramKey: String): String {
        return "ng_${sha256Hex(bigramKey.trim().lowercase(Locale.US)).take(24)}"
    }

    fun encodeNgramTransitions(nextMap: Map<String, Int>, maxChars: Int = 1450): String {
        val sb = StringBuilder()
        nextMap.entries
            .filter { it.key.isNotBlank() && it.value > 0 }
            .sortedByDescending { it.value }
            .take(28)
            .forEach { (word, count) ->
                val encodedWord = URLEncoder.encode(word.trim().take(32), StandardCharsets.UTF_8.name())
                val entry = "$encodedWord=$count"
                val needed = entry.length + if (sb.isEmpty()) 0 else 1
                if (sb.length + needed <= maxChars) {
                    if (sb.isNotEmpty()) sb.append('&')
                    sb.append(entry)
                }
            }
        return sb.toString()
    }

    fun decodeNgramTransitions(contextTokens: String): Map<String, Int> {
        if (contextTokens.isBlank()) return emptyMap()
        val out = linkedMapOf<String, Int>()
        contextTokens.split('&').forEach { part ->
            val eqIdx = part.lastIndexOf('=')
            if (eqIdx > 0 && eqIdx < part.length - 1) {
                val rawKey = part.substring(0, eqIdx)
                val count = part.substring(eqIdx + 1).toIntOrNull() ?: 0
                if (count > 0) {
                    val decodedWord = runCatching {
                        URLDecoder.decode(rawKey, StandardCharsets.UTF_8.name())
                    }.getOrDefault(rawKey).trim().take(32)
                    if (decodedWord.isNotBlank()) {
                        out[decodedWord] = maxOf(out[decodedWord] ?: 0, count)
                    }
                }
            }
        }
        return out
    }

    suspend fun syncSkills(
        db: SarahDatabase,
        cloud: SarahCloudSyncGateway,
        userId: String,
        errors: MutableList<String>
    ): Pair<Int, Int> {
        var pushed = 0
        var pulled = 0
        db.skillDao().getUnsyncedSkills(userId).forEach { s ->
            runCatching {
                cloud.upsertSkill(s.id, s.name, s.domain, s.proficiency, s.usageCount, s.promptTemplate, s.version)
                db.skillDao().markSkillSynced(s.id)
                pushed++
            }.onFailure { err ->
                errors.add("skill_push[${s.id}]: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
        }

        val remoteSkills = runCatching { cloud.listSkillsOnce() }
            .onFailure { err ->
                errors.add("skill_pull: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
            .getOrDefault(emptyList())
        val localMap = db.skillDao().getSkillsSnapshot(userId).associateBy { it.id }

        remoteSkills.forEach { remote ->
            val local = localMap[remote.id]
            val remoteTs = remote.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
            if (local == null) {
                db.skillDao().upsertSkill(
                    SkillNodeEntity(
                        id = remote.id,
                        userId = userId,
                        name = remote.name,
                        domain = remote.domain,
                        proficiency = remote.proficiency.coerceIn(0.0, 1.0),
                        usageCount = remote.usageCount.coerceAtLeast(0L),
                        promptTemplate = remote.promptTemplate,
                        version = remote.version.coerceAtLeast(1L),
                        syncedToCloud = true,
                        updatedAtMs = remoteTs
                    )
                )
                pulled++
            } else if (
                remote.version > local.version ||
                remote.usageCount > local.usageCount ||
                remote.proficiency > local.proficiency + 0.01
            ) {
                db.skillDao().upsertSkill(
                    local.copy(
                        proficiency = maxOf(local.proficiency, remote.proficiency).coerceIn(0.0, 1.0),
                        usageCount = maxOf(local.usageCount, remote.usageCount),
                        version = maxOf(local.version, remote.version),
                        promptTemplate = if (remote.version >= local.version && remote.promptTemplate.isNotBlank()) {
                            remote.promptTemplate
                        } else {
                            local.promptTemplate
                        },
                        syncedToCloud = true,
                        updatedAtMs = maxOf(local.updatedAtMs, remoteTs)
                    )
                )
                pulled++
            }
        }
        return pushed to pulled
    }

    suspend fun syncEvolutions(
        db: SarahDatabase,
        cloud: SarahCloudSyncGateway,
        userId: String,
        errors: MutableList<String>
    ): Pair<Int, Int> {
        var pushed = 0
        var pulled = 0

        val remoteList = runCatching { cloud.listEvolutionsOnce() }
            .onFailure { err ->
                errors.add("evolution_pull: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
            .getOrDefault(emptyList())
        val remoteMap = remoteList.associateBy { it.id }

        db.skillDao().getUnsyncedEvolutions(userId).forEach { e ->
            runCatching {
                val existingRemote = remoteMap[e.id]
                if (existingRemote == null) {
                    cloud.createEvolution(e.id, e.title, e.moduleName, e.rationale, e.proposedDiff, e.status)
                } else if (existingRemote.status != e.status) {
                    cloud.updateEvolutionStatus(e.id, e.status)
                }
                db.skillDao().updateEvolutionStatus(e.id, e.status, synced = true)
                pushed++
            }.onFailure { err ->
                errors.add("evolution_push[${e.id}]: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
        }

        val localMap = db.skillDao().getEvolutionsSnapshot(userId).associateBy { it.id }
        remoteList.forEach { remote ->
            val local = localMap[remote.id]
            val remoteTs = remote.createdAt?.toDate()?.time ?: System.currentTimeMillis()
            if (local == null) {
                db.skillDao().upsertEvolution(
                    SkillEvolutionEntity(
                        id = remote.id,
                        userId = userId,
                        title = remote.title,
                        moduleName = remote.moduleName,
                        rationale = remote.rationale,
                        proposedDiff = remote.proposedDiff,
                        status = remote.status,
                        syncedToCloud = true,
                        createdAtMs = remoteTs
                    )
                )
                pulled++
            } else if (local.syncedToCloud && local.status != remote.status) {
                db.skillDao().updateEvolutionStatus(local.id, remote.status, synced = true)
                pulled++
            }
        }
        return pushed to pulled
    }

    suspend fun syncNeuralAssociations(
        cloud: SarahCloudSyncGateway,
        exportAssociations: (suspend () -> Pair<List<KnowledgeTriple>, Map<String, Map<String, Int>>>)?,
        importAssociations: (suspend (List<KnowledgeTriple>, Map<String, Map<String, Int>>) -> Int)?,
        errors: MutableList<String>
    ): Pair<Int, Int> {
        val remoteAssocs = runCatching { cloud.listNeuralAssociationsOnce(limitCount = 400L) }
            .onFailure { err ->
                errors.add("assoc_pull: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
            .getOrDefault(emptyList())
        val remoteMap = remoteAssocs.associateBy { it.id }

        var pushed = 0
        val exported = runCatching { exportAssociations?.invoke() }.getOrNull()
        if (exported != null) {
            val now = System.currentTimeMillis()
            val (localTriples, localNgrams) = exported
            localTriples.forEach { triple ->
                val subj = triple.subject.trim().lowercase(Locale.US).take(120)
                val pred = triple.predicate.trim().lowercase(Locale.US).take(60)
                val obj = triple.obj.trim().take(320)
                if (subj.isBlank() || pred.isBlank() || obj.isBlank()) return@forEach

                val id = tripleDocId(triple)
                val rem = remoteMap[id]
                val w = triple.weight.coerceIn(0.05f, 5.0f).toDouble()
                if (rem == null || w > rem.weight + 0.01) {
                    runCatching {
                        cloud.upsertNeuralAssociation(
                            CloudNeuralAssociationDoc(
                                id = id,
                                subject = subj,
                                predicate = pred,
                                obj = obj,
                                weight = w,
                                source = triple.source.take(60).ifBlank { "seed" },
                                assocType = "kg_triple",
                                contextTokens = "",
                                clientUpdatedAtMs = now
                            )
                        )
                        pushed++
                    }.onFailure { err ->
                        errors.add("assoc_push[$id]: ${err.localizedMessage ?: err.javaClass.simpleName}")
                    }
                }
            }

            localNgrams.forEach { (rawKey, nextMap) ->
                val key = rawKey.trim().lowercase(Locale.US).take(120)
                if (key.isBlank() || nextMap.isEmpty()) return@forEach
                val id = ngramDocId(key)
                val encoded = encodeNgramTransitions(nextMap)
                if (encoded.isBlank()) return@forEach
                val topNext = nextMap.maxByOrNull { it.value }?.key?.trim()?.take(320).orEmpty().ifBlank { "next" }
                val totalCount = nextMap.values.sum().coerceAtLeast(1).toDouble().coerceAtMost(100000.0)
                val rem = remoteMap[id]
                if (rem == null || totalCount > rem.weight + 0.5 || (rem.contextTokens != encoded && totalCount >= rem.weight)) {
                    runCatching {
                        cloud.upsertNeuralAssociation(
                            CloudNeuralAssociationDoc(
                                id = id,
                                subject = key,
                                predicate = "ngram_next",
                                obj = topNext,
                                weight = totalCount,
                                source = "markov_trigram",
                                assocType = "ngram_chain",
                                contextTokens = encoded,
                                clientUpdatedAtMs = now
                            )
                        )
                        pushed++
                    }.onFailure { err ->
                        errors.add("ngram_push[$id]: ${err.localizedMessage ?: err.javaClass.simpleName}")
                    }
                }
            }
        }

        val pulledTriples = mutableListOf<KnowledgeTriple>()
        val pulledNgrams = mutableMapOf<String, MutableMap<String, Int>>()
        remoteAssocs.forEach { doc ->
            when (doc.assocType) {
                "kg_triple" -> {
                    if (doc.subject.isNotBlank() && doc.predicate.isNotBlank() && doc.obj.isNotBlank()) {
                        pulledTriples.add(
                            KnowledgeTriple(
                                subject = doc.subject,
                                predicate = doc.predicate,
                                obj = doc.obj,
                                weight = doc.weight.toFloat().coerceIn(0.05f, 5.0f),
                                source = doc.source.ifBlank { "cloud_sync" }
                            )
                        )
                    }
                }
                "ngram_chain" -> {
                    val decoded = decodeNgramTransitions(doc.contextTokens).toMutableMap()
                    if (decoded.isEmpty() && doc.obj.isNotBlank()) {
                        decoded[doc.obj] = doc.weight.toInt().coerceAtLeast(1)
                    }
                    if (doc.subject.isNotBlank() && decoded.isNotEmpty()) {
                        val inner = pulledNgrams.getOrPut(doc.subject) { mutableMapOf() }
                        decoded.forEach { (tok, cnt) ->
                            inner[tok] = maxOf(inner[tok] ?: 0, cnt)
                        }
                    }
                }
            }
        }

        val imported = if (pulledTriples.isNotEmpty() || pulledNgrams.isNotEmpty()) {
            runCatching { importAssociations?.invoke(pulledTriples, pulledNgrams) ?: 0 }
                .onFailure { err ->
                    errors.add("assoc_import: ${err.localizedMessage ?: err.javaClass.simpleName}")
                }
                .getOrDefault(0)
        } else 0

        return pushed to imported
    }

    suspend fun syncActivationState(
        neuralDao: NeuralStateDao,
        cloud: SarahCloudSyncGateway,
        deviceId: String,
        errors: MutableList<String>
    ): Pair<Boolean, Boolean> {
        val localAct = neuralDao.getActivationState(NeuralStateRepository.DEFAULT_STATE_KEY)
        val remoteList = runCatching { cloud.listActivationStatesOnce(limitCount = 10L) }
            .onFailure { err ->
                errors.add("activation_pull: ${err.localizedMessage ?: err.javaClass.simpleName}")
            }
            .getOrDefault(emptyList())
        val remoteAct = remoteList.firstOrNull { it.id == NeuralStateRepository.DEFAULT_STATE_KEY }
            ?: remoteList.firstOrNull()

        if (localAct == null && remoteAct == null) return false to false

        if (localAct != null && (remoteAct == null || isLocalActivationAhead(localAct, remoteAct))) {
            runCatching {
                cloud.upsertActivationState(
                    CloudActivationStateDoc(
                        id = localAct.stateKey.ifBlank { NeuralStateRepository.DEFAULT_STATE_KEY },
                        lastQuery = localAct.lastQuery.take(300),
                        activeExpertIndex = localAct.activeExpertIndex.coerceIn(0, 16),
                        activeExpertLabel = localAct.activeExpertLabel.take(120).ifBlank { "Empathic Companion" },
                        confidence = localAct.confidence.toDouble().coerceIn(0.0, 1.0),
                        hiddenReLuCsv = localAct.hiddenReLuCsv.take(4000),
                        hebbianConceptCsv = localAct.hebbianConceptCsv.take(4000),
                        expertProbsCsv = localAct.expertProbsCsv.take(1000),
                        eligibilityTraceCsv = localAct.eligibilityTraceCsv.take(4000),
                        synapticEnergy = localAct.synapticEnergy.toDouble().coerceIn(0.0, 1000.0),
                        epochsTrained = localAct.epochsTrained.coerceAtLeast(1L),
                        hebbianSteps = localAct.hebbianSteps.coerceAtLeast(0L),
                        deviceId = deviceId,
                        clientUpdatedAtMs = localAct.updatedAtMs.coerceAtLeast(0L)
                    )
                )
            }.onFailure { err ->
                errors.add("activation_push: ${err.localizedMessage ?: err.javaClass.simpleName}")
                return false to false
            }
            return true to false
        }

        if (remoteAct != null && (localAct == null || isRemoteActivationAhead(localAct, remoteAct))) {
            val remoteTs = remoteAct.clientUpdatedAtMs.takeIf { it > 0L }
                ?: remoteAct.updatedAt?.toDate()?.time
                ?: System.currentTimeMillis()
            neuralDao.upsertActivationState(
                NeuralActivationStateEntity(
                    stateKey = remoteAct.id.ifBlank { NeuralStateRepository.DEFAULT_STATE_KEY },
                    lastQuery = remoteAct.lastQuery,
                    activeExpertIndex = remoteAct.activeExpertIndex,
                    activeExpertLabel = remoteAct.activeExpertLabel,
                    confidence = remoteAct.confidence.toFloat(),
                    hiddenReLuCsv = remoteAct.hiddenReLuCsv,
                    hebbianConceptCsv = remoteAct.hebbianConceptCsv,
                    expertProbsCsv = remoteAct.expertProbsCsv,
                    eligibilityTraceCsv = remoteAct.eligibilityTraceCsv,
                    synapticEnergy = remoteAct.synapticEnergy.toFloat(),
                    epochsTrained = remoteAct.epochsTrained,
                    hebbianSteps = remoteAct.hebbianSteps,
                    updatedAtMs = remoteTs
                )
            )
            return true to true
        }

        return false to false
    }

    private fun isLocalActivationAhead(local: NeuralActivationStateEntity, remote: CloudActivationStateDoc): Boolean {
        if (local.epochsTrained != remote.epochsTrained) return local.epochsTrained > remote.epochsTrained
        if (local.hebbianSteps != remote.hebbianSteps) return local.hebbianSteps > remote.hebbianSteps
        return local.updatedAtMs > remote.clientUpdatedAtMs + 1000L
    }

    private fun isRemoteActivationAhead(local: NeuralActivationStateEntity, remote: CloudActivationStateDoc): Boolean {
        if (remote.epochsTrained != local.epochsTrained) return remote.epochsTrained > local.epochsTrained
        if (remote.hebbianSteps != local.hebbianSteps) return remote.hebbianSteps > local.hebbianSteps
        return remote.clientUpdatedAtMs > local.updatedAtMs + 1000L
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
