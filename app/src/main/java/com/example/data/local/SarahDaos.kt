package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_chunks WHERE userId = :userId ORDER BY createdAtMs DESC LIMIT 200")
    fun observeMemories(userId: String): Flow<List<MemoryChunkEntity>>

    @Query("SELECT * FROM memory_chunks WHERE userId = :userId ORDER BY createdAtMs DESC LIMIT 200")
    suspend fun getMemoriesSnapshot(userId: String): List<MemoryChunkEntity>

    @Query("SELECT * FROM memory_chunks WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getUnsyncedMemories(userId: String): List<MemoryChunkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemory(memory: MemoryChunkEntity)

    @Query("UPDATE memory_chunks SET syncedToCloud = 1 WHERE id = :id")
    suspend fun markMemorySynced(id: String)

    @Query("DELETE FROM memory_chunks WHERE id = :id")
    suspend fun deleteMemoryById(id: String)
}

@Dao
interface SkillDao {
    @Query("SELECT * FROM skill_nodes WHERE userId = :userId ORDER BY proficiency DESC")
    fun observeSkills(userId: String): Flow<List<SkillNodeEntity>>

    @Query("SELECT * FROM skill_nodes WHERE userId = :userId ORDER BY proficiency DESC")
    suspend fun getSkillsSnapshot(userId: String): List<SkillNodeEntity>

    @Query("SELECT * FROM skill_nodes WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getUnsyncedSkills(userId: String): List<SkillNodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSkill(skill: SkillNodeEntity)

    @Query("UPDATE skill_nodes SET syncedToCloud = 1 WHERE id = :id")
    suspend fun markSkillSynced(id: String)

    @Query("SELECT * FROM skill_evolutions WHERE userId = :userId ORDER BY createdAtMs DESC")
    fun observeEvolutions(userId: String): Flow<List<SkillEvolutionEntity>>

    @Query("SELECT * FROM skill_evolutions WHERE userId = :userId ORDER BY createdAtMs DESC")
    suspend fun getEvolutionsSnapshot(userId: String): List<SkillEvolutionEntity>

    @Query("SELECT * FROM skill_evolutions WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getUnsyncedEvolutions(userId: String): List<SkillEvolutionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEvolution(evolution: SkillEvolutionEntity)

    @Query("UPDATE skill_evolutions SET status = :status, syncedToCloud = :synced WHERE id = :id")
    suspend fun updateEvolutionStatus(id: String, status: String, synced: Boolean = false)
}

@Dao
interface TerminalDao {
    @Query("SELECT * FROM terminal_history WHERE userId = :userId ORDER BY id ASC LIMIT 200")
    fun observeHistory(userId: String): Flow<List<TerminalHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: TerminalHistoryEntity)

    @Query("DELETE FROM terminal_history WHERE userId = :userId")
    suspend fun clearHistory(userId: String)
}

@Dao
interface OpsDao {
    @Query("SELECT * FROM audit_logs WHERE userId = :userId ORDER BY createdAtMs DESC LIMIT 200")
    fun observeAuditLogs(userId: String): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getUnsyncedAuditLogs(userId: String): List<AuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: AuditLogEntity)

    @Query("UPDATE audit_logs SET syncedToCloud = 1 WHERE id = :id")
    suspend fun markAuditSynced(id: String)

    @Query("SELECT * FROM incident_alerts WHERE userId = :userId ORDER BY createdAtMs DESC LIMIT 100")
    fun observeIncidents(userId: String): Flow<List<IncidentAlertEntity>>

    @Query("SELECT * FROM incident_alerts WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getUnsyncedIncidents(userId: String): List<IncidentAlertEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIncident(incident: IncidentAlertEntity)

    @Query("UPDATE incident_alerts SET status = :status, syncedToCloud = :synced WHERE id = :id")
    suspend fun updateIncidentStatus(id: String, status: String, synced: Boolean = false)

    @Query("SELECT * FROM learning_notices WHERE userId = :userId ORDER BY createdAtMs DESC LIMIT 50")
    fun observeLearningNotices(userId: String): Flow<List<LearningNoticeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotice(notice: LearningNoticeEntity)

    @Query("UPDATE learning_notices SET isRead = 1 WHERE userId = :userId")
    suspend fun markAllNoticesRead(userId: String)
}

@Dao
interface NeuralStateDao {
    @Query("SELECT * FROM neural_weight_matrices ORDER BY updatedAtMs DESC")
    fun observeWeightMatrices(): Flow<List<NeuralWeightMatrixEntity>>

    @Query("SELECT * FROM neural_weight_matrices WHERE matrixId = :matrixId LIMIT 1")
    suspend fun getWeightMatrix(matrixId: String): NeuralWeightMatrixEntity?

    @Query("SELECT * FROM neural_weight_matrices")
    suspend fun getAllWeightMatrices(): List<NeuralWeightMatrixEntity>

    @Query("SELECT * FROM neural_weight_matrices WHERE syncedToCloud = 0")
    suspend fun getUnsyncedWeightMatrices(): List<NeuralWeightMatrixEntity>

    @Query("UPDATE neural_weight_matrices SET syncedToCloud = 1 WHERE matrixId = :matrixId")
    suspend fun markWeightMatrixSynced(matrixId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeightMatrix(matrix: NeuralWeightMatrixEntity)

    @Query("DELETE FROM neural_weight_matrices")
    suspend fun clearWeightMatrices()

    @Query("SELECT * FROM neural_activation_states WHERE stateKey = :stateKey LIMIT 1")
    fun observeActivationState(stateKey: String = "active_session"): Flow<NeuralActivationStateEntity?>

    @Query("SELECT * FROM neural_activation_states WHERE stateKey = :stateKey LIMIT 1")
    suspend fun getActivationState(stateKey: String = "active_session"): NeuralActivationStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertActivationState(state: NeuralActivationStateEntity)

    @Query("DELETE FROM neural_activation_states")
    suspend fun clearActivationStates()

    @Query("SELECT * FROM hebbian_memory_nodes ORDER BY synapticWeight DESC, lastFiredAtMs DESC LIMIT 250")
    fun observeHebbianNodes(): Flow<List<HebbianMemoryNodeEntity>>

    @Query("SELECT * FROM hebbian_memory_nodes ORDER BY synapticWeight DESC, lastFiredAtMs DESC LIMIT 250")
    suspend fun getHebbianNodesSnapshot(): List<HebbianMemoryNodeEntity>

    @Query("SELECT * FROM hebbian_memory_nodes ORDER BY lastFiredAtMs DESC")
    suspend fun getAllHebbianNodesSnapshot(): List<HebbianMemoryNodeEntity>

    @Query("SELECT * FROM hebbian_memory_nodes WHERE syncedToCloud = 0 ORDER BY lastFiredAtMs DESC LIMIT 250")
    suspend fun getUnsyncedHebbianNodes(): List<HebbianMemoryNodeEntity>

    @Query("UPDATE hebbian_memory_nodes SET syncedToCloud = 1 WHERE nodeId = :nodeId")
    suspend fun markHebbianNodeSynced(nodeId: String)

    @Query("SELECT * FROM hebbian_memory_nodes WHERE nodeId = :nodeId LIMIT 1")
    suspend fun getHebbianNode(nodeId: String): HebbianMemoryNodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHebbianNode(node: HebbianMemoryNodeEntity)

    @Query("DELETE FROM hebbian_memory_nodes WHERE nodeId IN (:nodeIds)")
    suspend fun deleteHebbianNodesByIds(nodeIds: List<String>)

    @Query("DELETE FROM hebbian_memory_nodes")
    suspend fun clearHebbianNodes()
}

@Dao
interface EntangleDao {
    @Query("SELECT * FROM entangled_nodes ORDER BY ABS(correlationCoeff) DESC, createdAtMs DESC LIMIT 120")
    fun observeEntanglements(): Flow<List<EntangleEntity>>

    @Query("SELECT * FROM entangled_nodes ORDER BY ABS(correlationCoeff) DESC, createdAtMs DESC")
    suspend fun getAllEntanglements(): List<EntangleEntity>

    @Query("SELECT * FROM entangled_nodes WHERE nodeAId = :nodeId OR nodeBId = :nodeId")
    suspend fun getEntanglementsForNode(nodeId: String): List<EntangleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntanglement(entity: EntangleEntity)

    @Query("DELETE FROM entangled_nodes WHERE id = :id")
    suspend fun deleteEntanglement(id: String)

    @Query("DELETE FROM entangled_nodes")
    suspend fun clearEntanglements()
}

@Dao
interface ControllerProfileDao {
    @Query("SELECT * FROM controller_profiles WHERE userId = :userId ORDER BY isActive DESC, updatedAtMs DESC")
    fun observeProfiles(userId: String): Flow<List<ControllerProfileEntity>>

    @Query("SELECT * FROM controller_profiles WHERE userId = :userId ORDER BY isActive DESC, updatedAtMs DESC")
    suspend fun getProfilesSnapshot(userId: String): List<ControllerProfileEntity>

    @Query("SELECT * FROM controller_profiles WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getUnsyncedProfiles(userId: String): List<ControllerProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: ControllerProfileEntity)

    @Query("UPDATE controller_profiles SET isActive = CASE WHEN id = :profileId THEN 1 ELSE 0 END WHERE userId = :userId")
    suspend fun markActiveProfile(userId: String, profileId: String)

    @Query("UPDATE controller_profiles SET syncedToCloud = 1 WHERE id = :profileId")
    suspend fun markProfileSynced(profileId: String)

    @Query("DELETE FROM controller_profiles WHERE id = :profileId AND userId = :userId")
    suspend fun deleteProfile(userId: String, profileId: String)
}

@Dao
interface CommandShortcutDao {
    @Query("SELECT * FROM command_shortcuts WHERE userId = :userId ORDER BY isEnabled DESC, runCount DESC, updatedAtMs DESC")
    fun observeShortcuts(userId: String): Flow<List<CommandShortcutEntity>>

    @Query("SELECT * FROM command_shortcuts WHERE userId = :userId ORDER BY isEnabled DESC, runCount DESC, updatedAtMs DESC")
    suspend fun getShortcutsSnapshot(userId: String): List<CommandShortcutEntity>

    @Query("SELECT * FROM command_shortcuts WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getUnsyncedShortcuts(userId: String): List<CommandShortcutEntity>

    @Query("SELECT * FROM command_shortcuts WHERE userId = :userId AND id = :shortcutId LIMIT 1")
    suspend fun getShortcutById(userId: String, shortcutId: String): CommandShortcutEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShortcut(shortcut: CommandShortcutEntity)

    @Query("UPDATE command_shortcuts SET runCount = runCount + 1, lastRunAtMs = :runAtMs, updatedAtMs = :runAtMs, syncedToCloud = 0 WHERE userId = :userId AND id = :shortcutId")
    suspend fun incrementRunStats(userId: String, shortcutId: String, runAtMs: Long)

    @Query("UPDATE command_shortcuts SET isEnabled = :enabled, updatedAtMs = :updatedAtMs, syncedToCloud = 0 WHERE userId = :userId AND id = :shortcutId")
    suspend fun setShortcutEnabled(userId: String, shortcutId: String, enabled: Boolean, updatedAtMs: Long)

    @Query("UPDATE command_shortcuts SET syncedToCloud = 1 WHERE id = :shortcutId")
    suspend fun markShortcutSynced(shortcutId: String)

    @Query("DELETE FROM command_shortcuts WHERE userId = :userId AND id = :shortcutId")
    suspend fun deleteShortcut(userId: String, shortcutId: String)
}


