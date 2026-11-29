package com.example.data.cloud

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@IgnoreExtraProperties
data class CloudMemoryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val content: String = "",
    val source: String = "chat",
    val tags: List<String> = emptyList(),
    val importance: Double = 0.5,
    val syncedFromLocal: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CloudSkillDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val domain: String = "",
    val proficiency: Double = 0.5,
    val usageCount: Long = 0L,
    val promptTemplate: String = "",
    val version: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CloudEvolutionDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val moduleName: String = "",
    val rationale: String = "",
    val proposedDiff: String = "",
    val status: String = "pending",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CloudAuditDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val action: String = "",
    val pipeline: String = "LOCAL",
    val detail: String = "",
    val status: String = "SUCCESS",
    val latencyMs: Long = 0L,
    val integrityHash: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CloudIncidentDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val severity: String = "INFO",
    val component: String = "",
    val message: String = "",
    val recoveryAction: String = "",
    val status: String = "open",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CloudHebbianNodeDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conceptLabel: String = "",
    val domain: String = "Memory",
    val source: String = "inference",
    val vector64Csv: String = "",
    val activationEnergy: Double = 0.0,
    val synapticWeight: Double = 0.5,
    val firingCount: Long = 1L,
    val cumulativeReward: Double = 0.0,
    val clientUpdatedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CloudWeightMatrixDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val modelVersion: String = "Sarah-Neural-v1",
    val rows: Int = 0,
    val cols: Int = 0,
    val formatVersion: Int = 1,
    val weightBlobBase64: String = "",
    val biasOrTraceBlobBase64: String = "",
    val checksumCrc32: Long = 0L,
    val frobeniusNorm: Double = 0.0,
    val epochsTrained: Long = 1L,
    val totalUpdates: Long = 0L,
    val lastLoss: Double = 0.0,
    val accuracy: Double = 0.0,
    val revision: Long = 1L,
    val deviceId: String = "android_local",
    val clientUpdatedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CloudNeuralAssociationDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subject: String = "",
    val predicate: String = "",
    val obj: String = "",
    val weight: Double = 0.75,
    val source: String = "seed",
    val assocType: String = "kg_triple",
    val contextTokens: String = "",
    val clientUpdatedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CloudActivationStateDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val lastQuery: String = "",
    val activeExpertIndex: Int = 7,
    val activeExpertLabel: String = "Empathic Companion",
    val confidence: Double = 0.0,
    val hiddenReLuCsv: String = "",
    val hebbianConceptCsv: String = "",
    val expertProbsCsv: String = "",
    val eligibilityTraceCsv: String = "",
    val synapticEnergy: Double = 0.0,
    val epochsTrained: Long = 1L,
    val hebbianSteps: Long = 0L,
    val deviceId: String = "android_local",
    val clientUpdatedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CloudControllerProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = "SYSTEM_NAVIGATION",
    val cursorSensitivity: Double = 1.35,
    val touchpadSensitivity: Double = 1.45,
    val deadzone: Double = 0.08,
    val predictionHorizonMs: Double = 14.0,
    val smoothingFactor: Double = 0.28,
    val hapticPreset: String = "PRECISION_MICRO",
    val pollingCapHz: Long = 125L,
    val mappingsJson: String = "{}",
    val activeProfile: Boolean = false,
    val deviceId: String = "android_local",
    val clientUpdatedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CloudCommandShortcutDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val triggerPhrase: String = "",
    val aliasesCsv: String = "",
    val category: String = "ASSISTIVE_VOICE",
    val description: String = "",
    val stepsJson: String = "[]",
    val enabled: Boolean = true,
    val runCount: Long = 0L,
    val lastRunAtMs: Long = 0L,
    val deviceId: String = "android_local",
    val clientUpdatedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
