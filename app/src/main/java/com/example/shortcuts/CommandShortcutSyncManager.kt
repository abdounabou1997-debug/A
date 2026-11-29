package com.example.shortcuts

import android.os.Build
import com.example.data.cloud.CloudCommandShortcutDoc
import com.example.data.cloud.SarahCloudSyncGateway
import com.example.data.local.CommandShortcutDao
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

data class ShortcutSyncResult(
    val pushed: Int = 0,
    val pulled: Int = 0,
    val totalShortcuts: Int = 0,
    val message: String = "Shortcuts up to date"
)

/**
 * Offline-first Room store & bidirectional Firestore cloud synchronizer for voice Command Shortcuts.
 */
class CommandShortcutSyncManager(
    private val dao: CommandShortcutDao,
    private val cloud: SarahCloudSyncGateway,
    private val deviceId: String = "${Build.MANUFACTURER}_${Build.MODEL}"
        .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        .take(64)
        .ifBlank { "android_local" }
) {
    fun observeShortcuts(userId: String): Flow<List<CommandShortcut>> {
        return dao.observeShortcuts(userId).map { list ->
            list.map { CommandShortcut.fromEntity(it) }
        }
    }

    suspend fun getShortcutsSnapshot(userId: String): List<CommandShortcut> {
        return dao.getShortcutsSnapshot(userId).map { CommandShortcut.fromEntity(it) }
    }

    suspend fun ensureSeeded(userId: String): List<CommandShortcut> {
        val existing = dao.getShortcutsSnapshot(userId)
        if (existing.isEmpty()) {
            CommandShortcut.starterTemplates(userId).forEach { template ->
                dao.upsertShortcut(template.toEntity())
            }
        }
        return dao.getShortcutsSnapshot(userId).map { CommandShortcut.fromEntity(it) }
    }

    suspend fun saveShortcut(shortcut: CommandShortcut): CommandShortcut {
        val normalized = shortcut.copy(
            id = shortcut.id.ifBlank { "sc_${UUID.randomUUID().toString().take(12)}" },
            name = shortcut.name.trim().take(80).ifBlank { "Voice Shortcut" },
            triggerPhrase = shortcut.triggerPhrase.trim().take(120).ifBlank { "run shortcut" },
            description = shortcut.description.trim().take(300),
            steps = shortcut.steps.take(16),
            syncedToCloud = false,
            updatedAtMs = System.currentTimeMillis()
        )
        dao.upsertShortcut(normalized.toEntity())
        return normalized
    }

    suspend fun setEnabled(userId: String, shortcutId: String, enabled: Boolean) {
        dao.setShortcutEnabled(
            userId = userId,
            shortcutId = shortcutId,
            enabled = enabled,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun recordRunStats(userId: String, shortcutId: String, runAtMs: Long = System.currentTimeMillis()) {
        dao.incrementRunStats(userId = userId, shortcutId = shortcutId, runAtMs = runAtMs)
    }

    suspend fun deleteShortcut(
        userId: String,
        shortcutId: String,
        offlineMode: Boolean,
        isOnline: Boolean
    ) {
        dao.deleteShortcut(userId, shortcutId)
        if (!offlineMode && isOnline && canUseCloudAuth()) {
            runCatching { cloud.deleteCommandShortcut(shortcutId) }
        }
    }

    suspend fun syncWithCloud(
        userId: String,
        offlineMode: Boolean,
        isOnline: Boolean
    ): Result<ShortcutSyncResult> {
        if (offlineMode) {
            val count = dao.getShortcutsSnapshot(userId).size
            return Result.success(
                ShortcutSyncResult(
                    totalShortcuts = count,
                    message = "Local-Only Mode active — $count shortcut(s) stored in Room"
                )
            )
        }
        if (!isOnline) {
            val count = dao.getShortcutsSnapshot(userId).size
            return Result.success(
                ShortcutSyncResult(
                    totalShortcuts = count,
                    message = "Offline — $count shortcut(s) queued locally in Room"
                )
            )
        }
        if (!canUseCloudAuth()) {
            val count = dao.getShortcutsSnapshot(userId).size
            return Result.success(
                ShortcutSyncResult(
                    totalShortcuts = count,
                    message = "Sign in with Google for cross-device shortcut sync ($count local)"
                )
            )
        }

        return runCatching {
            val localList = dao.getShortcutsSnapshot(userId)
            val localMap = localList.associateBy { it.id }
            val remoteList = cloud.listCommandShortcutsOnce()
            val remoteMap = remoteList.associateBy { it.id }

            var pushed = 0
            var pulled = 0

            for (local in localList) {
                val remote = remoteMap[local.id]
                if (remote == null || (!local.syncedToCloud && local.updatedAtMs >= remote.clientUpdatedAtMs)) {
                    cloud.upsertCommandShortcut(local.toCloudDoc())
                    dao.markShortcutSynced(local.id)
                    pushed++
                }
            }

            for (remote in remoteList) {
                val local = localMap[remote.id]
                if (local == null || remote.clientUpdatedAtMs > local.updatedAtMs) {
                    val domain = remote.toDomain(userId)
                    dao.upsertShortcut(domain.toEntity().copy(syncedToCloud = true))
                    pulled++
                }
            }

            val total = dao.getShortcutsSnapshot(userId).size
            ShortcutSyncResult(
                pushed = pushed,
                pulled = pulled,
                totalShortcuts = total,
                message = "Shortcuts synced ($pushed pushed, $pulled pulled)"
            )
        }
    }

    private fun canUseCloudAuth(): Boolean {
        return runCatching { FirebaseAuth.getInstance().currentUser != null }.getOrDefault(false)
    }

    private fun com.example.data.local.CommandShortcutEntity.toCloudDoc(): CloudCommandShortcutDoc {
        return CloudCommandShortcutDoc(
            id = id,
            userId = userId,
            name = name,
            triggerPhrase = triggerPhrase,
            aliasesCsv = aliasesCsv,
            category = category,
            description = description,
            stepsJson = stepsJson,
            enabled = isEnabled,
            runCount = runCount,
            lastRunAtMs = lastRunAtMs,
            deviceId = deviceId,
            clientUpdatedAtMs = updatedAtMs
        )
    }

    private fun CloudCommandShortcutDoc.toDomain(userId: String): CommandShortcut {
        val cat = ShortcutCategory.entries.firstOrNull { it.name == category }
            ?: ShortcutCategory.ASSISTIVE_VOICE
        val parsedAliases = aliasesCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        return CommandShortcut(
            id = id.ifBlank { "sc_${UUID.randomUUID().toString().take(12)}" },
            userId = userId,
            name = name.ifBlank { "Synced Shortcut" },
            triggerPhrase = triggerPhrase.ifBlank { "run shortcut" },
            aliases = parsedAliases,
            category = cat,
            description = description,
            steps = CommandShortcut.decodeStepsJson(stepsJson),
            isEnabled = enabled,
            runCount = runCount.coerceAtLeast(0L),
            lastRunAtMs = lastRunAtMs.coerceAtLeast(0L),
            syncedToCloud = true,
            updatedAtMs = clientUpdatedAtMs
        )
    }
}
