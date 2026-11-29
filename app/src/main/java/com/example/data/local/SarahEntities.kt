package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "memory_chunks")
data class MemoryChunkEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val content: String,
    val source: String, // chat, github, web, storage, distilled, vision, voice
    val tagsCsv: String,
    val vectorCsv: String, // Compact 64/384-dim quantized semantic vector
    val importance: Double = 0.6,
    val syncedToCloud: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "skill_nodes")
data class SkillNodeEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val name: String,
    val domain: String,
    val proficiency: Double,
    val usageCount: Long = 0L,
    val promptTemplate: String,
    val version: Long = 1L,
    val syncedToCloud: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "skill_evolutions")
data class SkillEvolutionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val title: String,
    val moduleName: String,
    val rationale: String,
    val proposedDiff: String,
    val status: String = "pending", // pending, applied, rolled_back
    val syncedToCloud: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "terminal_history")
data class TerminalHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: String,
    val command: String,
    val output: String,
    val exitCode: Int = 0,
    val durationMs: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val action: String,
    val pipeline: String,
    val detail: String,
    val status: String,
    val latencyMs: Long,
    val integrityHash: String,
    val syncedToCloud: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "incident_alerts")
data class IncidentAlertEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val severity: String, // INFO, WARN, CRITICAL
    val component: String,
    val message: String,
    val recoveryAction: String,
    val status: String = "open", // open, acknowledged, resolved
    val syncedToCloud: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "learning_notices")
data class LearningNoticeEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val title: String,
    val summary: String,
    val metricDelta: String,
    val isRead: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "neural_weight_matrices")
data class NeuralWeightMatrixEntity(
    @PrimaryKey val matrixId: String, // "semantic_embeddings", "mlp_core", "hebbian_plasticity"
    val modelVersion: String = "Sarah-Neural-v1",
    val rows: Int,
    val cols: Int,
    val formatVersion: Int = 1,
    val weightBlob: ByteArray,
    val biasOrTraceBlob: ByteArray = ByteArray(0),
    val frobeniusNorm: Float = 0f,
    val epochsTrained: Long = 1L,
    val totalUpdates: Long = 0L,
    val lastLoss: Float = 0f,
    val accuracy: Float = 0f,
    val revision: Long = 1L,
    val checksumCrc32: Long = 0L,
    val syncedToCloud: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NeuralWeightMatrixEntity) return false
        return matrixId == other.matrixId &&
            modelVersion == other.modelVersion &&
            rows == other.rows &&
            cols == other.cols &&
            formatVersion == other.formatVersion &&
            weightBlob.contentEquals(other.weightBlob) &&
            biasOrTraceBlob.contentEquals(other.biasOrTraceBlob) &&
            frobeniusNorm == other.frobeniusNorm &&
            epochsTrained == other.epochsTrained &&
            totalUpdates == other.totalUpdates &&
            lastLoss == other.lastLoss &&
            accuracy == other.accuracy &&
            revision == other.revision &&
            checksumCrc32 == other.checksumCrc32 &&
            syncedToCloud == other.syncedToCloud &&
            updatedAtMs == other.updatedAtMs
    }

    override fun hashCode(): Int {
        var result = matrixId.hashCode()
        result = 31 * result + modelVersion.hashCode()
        result = 31 * result + rows
        result = 31 * result + cols
        result = 31 * result + formatVersion
        result = 31 * result + weightBlob.contentHashCode()
        result = 31 * result + biasOrTraceBlob.contentHashCode()
        result = 31 * result + frobeniusNorm.hashCode()
        result = 31 * result + epochsTrained.hashCode()
        result = 31 * result + totalUpdates.hashCode()
        result = 31 * result + lastLoss.hashCode()
        result = 31 * result + accuracy.hashCode()
        result = 31 * result + revision.hashCode()
        result = 31 * result + checksumCrc32.hashCode()
        result = 31 * result + syncedToCloud.hashCode()
        result = 31 * result + updatedAtMs.hashCode()
        return result
    }
}

@Entity(tableName = "neural_activation_states")
data class NeuralActivationStateEntity(
    @PrimaryKey val stateKey: String = "active_session",
    val lastQuery: String = "",
    val activeExpertIndex: Int = 7,
    val activeExpertLabel: String = "Empathic Companion",
    val confidence: Float = 0f,
    val hiddenReLuCsv: String = "",
    val hebbianConceptCsv: String = "",
    val expertProbsCsv: String = "",
    val eligibilityTraceCsv: String = "",
    val synapticEnergy: Float = 0f,
    val epochsTrained: Long = 1L,
    val hebbianSteps: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "hebbian_memory_nodes")
data class HebbianMemoryNodeEntity(
    @PrimaryKey val nodeId: String,
    val conceptLabel: String,
    val domain: String,
    val source: String,
    val vector64Csv: String,
    val activationEnergy: Float,
    val synapticWeight: Float,
    val firingCount: Long = 1L,
    val cumulativeReward: Float = 0f,
    val syncedToCloud: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastFiredAtMs: Long = System.currentTimeMillis(),
    val qubitAlpha: Double = 0.7071067811865476,
    val qubitBeta: Double = 0.7071067811865476
)

@Entity(tableName = "entangled_nodes")
data class EntangleEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val nodeAId: String,
    val nodeBId: String,
    val correlationCoeff: Double, // C in [-1.0, 1.0]
    val contextLabelA: String = "General",
    val contextLabelB: String = "General",
    val lastCollapsedAtMs: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "controller_profiles")
data class ControllerProfileEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val name: String,
    val category: String,
    val cursorSensitivity: Float = 1.35f,
    val touchpadSensitivity: Float = 1.45f,
    val deadzone: Float = 0.08f,
    val predictionHorizonMs: Float = 14f,
    val smoothingFactor: Float = 0.28f,
    val hapticPreset: String = "PRECISION_MICRO",
    val pollingCapHz: Int = 125,
    val mappingsJson: String = "{}",
    val isActive: Boolean = false,
    val syncedToCloud: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "command_shortcuts")
data class CommandShortcutEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val userId: String,
    val name: String,
    val triggerPhrase: String,
    val aliasesCsv: String = "",
    val category: String = "ASSISTIVE_VOICE",
    val description: String = "",
    val stepsJson: String = "[]",
    val isEnabled: Boolean = true,
    val runCount: Long = 0L,
    val lastRunAtMs: Long = 0L,
    val syncedToCloud: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)


