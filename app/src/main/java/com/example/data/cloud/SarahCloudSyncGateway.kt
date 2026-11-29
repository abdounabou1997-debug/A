package com.example.data.cloud

import java.util.UUID

/**
 * Abstraction over authenticated Firestore cloud sync operations used by [com.example.data.sync.DataSyncManager].
 */
interface SarahCloudSyncGateway {
    suspend fun createMemory(
        memoryId: String = UUID.randomUUID().toString(),
        content: String,
        source: String,
        tags: List<String>,
        importance: Double,
        syncedFromLocal: Boolean = true
    ): String

    suspend fun listMemoriesOnce(limitCount: Long = 120L): List<CloudMemoryDoc>

    suspend fun upsertSkill(
        skillId: String,
        name: String,
        domain: String,
        proficiency: Double,
        usageCount: Long,
        promptTemplate: String,
        version: Long
    )

    suspend fun createEvolution(
        evolutionId: String = UUID.randomUUID().toString(),
        title: String,
        moduleName: String,
        rationale: String,
        proposedDiff: String,
        status: String = "pending"
    ): String

    suspend fun appendAuditLog(
        logId: String = UUID.randomUUID().toString(),
        action: String,
        pipeline: String,
        detail: String,
        status: String,
        latencyMs: Long,
        integrityHash: String
    ): String

    suspend fun listHebbianNodesOnce(limitCount: Long = 250L): List<CloudHebbianNodeDoc>

    suspend fun upsertHebbianNode(
        nodeId: String,
        conceptLabel: String,
        domain: String,
        source: String,
        vector64Csv: String,
        activationEnergy: Double,
        synapticWeight: Double,
        firingCount: Long,
        cumulativeReward: Double,
        clientUpdatedAtMs: Long
    )

    suspend fun listSkillsOnce(limitCount: Long = 80L): List<CloudSkillDoc>

    suspend fun listEvolutionsOnce(limitCount: Long = 60L): List<CloudEvolutionDoc>

    suspend fun updateEvolutionStatus(evolutionId: String, status: String)

    suspend fun listNeuralAssociationsOnce(limitCount: Long = 400L): List<CloudNeuralAssociationDoc>

    suspend fun upsertNeuralAssociation(doc: CloudNeuralAssociationDoc)

    suspend fun listActivationStatesOnce(limitCount: Long = 10L): List<CloudActivationStateDoc>

    suspend fun upsertActivationState(doc: CloudActivationStateDoc)

    suspend fun listWeightMatricesOnce(): List<CloudWeightMatrixDoc>

    suspend fun getWeightMatrixById(matrixId: String): CloudWeightMatrixDoc?

    suspend fun upsertWeightMatrix(doc: CloudWeightMatrixDoc)

    suspend fun listControllerProfilesOnce(limitCount: Long = 40L): List<CloudControllerProfileDoc>

    suspend fun upsertControllerProfile(doc: CloudControllerProfileDoc)

    suspend fun deleteControllerProfile(profileId: String)

    suspend fun listCommandShortcutsOnce(limitCount: Long = 60L): List<CloudCommandShortcutDoc>

    suspend fun upsertCommandShortcut(doc: CloudCommandShortcutDoc)

    suspend fun deleteCommandShortcut(shortcutId: String)
}
