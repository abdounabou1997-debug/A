package com.example.controller

import android.os.Build
import com.example.data.cloud.CloudControllerProfileDoc
import com.example.data.cloud.SarahCloudSyncGateway
import com.example.data.local.ControllerProfileDao
import com.example.data.local.ControllerProfileEntity
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class ControllerSyncResult(
    val pushed: Int = 0,
    val pulled: Int = 0,
    val totalProfiles: Int = 0,
    val message: String = "Profiles up to date"
)

/**
 * Offline-first DualShock 4 profile store & cross-device cloud synchronizer.
 *
 * Always writes immediately to Room SQLite (ensuring uninterrupted offline travel use) and
 * synchronizes to Firestore `/users/{uid}/controller_profiles` when online & signed in.
 */
class ControllerProfileSyncManager(
    private val dao: ControllerProfileDao,
    private val cloud: SarahCloudSyncGateway,
    private val deviceId: String = "${Build.MANUFACTURER}_${Build.MODEL}"
        .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        .take(64)
        .ifBlank { "android_local" }
) {
    fun observeProfiles(userId: String): Flow<List<ControllerProfile>> {
        return dao.observeProfiles(userId).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    suspend fun ensureSeeded(userId: String, activeProfileIdHint: String? = null): List<ControllerProfile> {
        val existing = dao.getProfilesSnapshot(userId)
        if (existing.isEmpty()) {
            val presets = ControllerProfile.defaultPresets(userId)
            presets.forEach { preset ->
                val active = if (!activeProfileIdHint.isNullOrBlank()) {
                    preset.id == activeProfileIdHint
                } else {
                    preset.isActive
                }
                dao.upsertProfile(preset.copy(isActive = active).toEntity())
            }
            return dao.getProfilesSnapshot(userId).map { it.toDomain() }
        }
        if (existing.none { it.isActive }) {
            val targetId = activeProfileIdHint?.takeIf { hint -> existing.any { it.id == hint } }
                ?: existing.first().id
            dao.markActiveProfile(userId, targetId)
        }
        return dao.getProfilesSnapshot(userId).map { it.toDomain() }
    }

    suspend fun saveProfile(profile: ControllerProfile, markActive: Boolean = profile.isActive): ControllerProfile {
        val updated = profile.copy(
            updatedAtMs = System.currentTimeMillis(),
            syncedToCloud = false,
            isActive = markActive
        )
        dao.upsertProfile(updated.toEntity())
        if (markActive) {
            dao.markActiveProfile(updated.userId, updated.id)
        }
        return updated
    }

    suspend fun activateProfile(userId: String, profileId: String) {
        dao.markActiveProfile(userId, profileId)
    }

    suspend fun deleteProfile(
        userId: String,
        profileId: String,
        offlineMode: Boolean,
        isOnline: Boolean
    ) {
        val remaining = dao.getProfilesSnapshot(userId)
        if (remaining.size <= 1) return
        dao.deleteProfile(userId, profileId)
        val after = dao.getProfilesSnapshot(userId)
        if (after.isNotEmpty() && after.none { it.isActive }) {
            dao.markActiveProfile(userId, after.first().id)
        }
        if (!offlineMode && isOnline && canUseCloudAuth()) {
            runCatching { cloud.deleteControllerProfile(profileId) }
        }
    }

    suspend fun syncWithCloud(
        userId: String,
        offlineMode: Boolean,
        isOnline: Boolean
    ): Result<ControllerSyncResult> {
        if (offlineMode) {
            val count = dao.getProfilesSnapshot(userId).size
            return Result.success(
                ControllerSyncResult(
                    totalProfiles = count,
                    message = "Offline Mode active — $count profile(s) stored locally"
                )
            )
        }
        if (!isOnline) {
            val count = dao.getProfilesSnapshot(userId).size
            return Result.success(
                ControllerSyncResult(
                    totalProfiles = count,
                    message = "No connection — changes queued in Room ($count local)"
                )
            )
        }
        if (!canUseCloudAuth()) {
            val count = dao.getProfilesSnapshot(userId).size
            return Result.success(
                ControllerSyncResult(
                    totalProfiles = count,
                    message = "Sign in with Google for cross-device cloud sync ($count local)"
                )
            )
        }

        return runCatching {
            val localList = dao.getProfilesSnapshot(userId)
            val localMap = localList.associateBy { it.id }
            val remoteList = cloud.listControllerProfilesOnce()
            val remoteMap = remoteList.associateBy { it.id }

            var pushed = 0
            var pulled = 0

            // 1. Push unsynced or newer local profiles
            for (local in localList) {
                val remote = remoteMap[local.id]
                if (remote == null || (!local.syncedToCloud && local.updatedAtMs >= remote.clientUpdatedAtMs)) {
                    cloud.upsertControllerProfile(local.toCloudDoc())
                    dao.markProfileSynced(local.id)
                    pushed++
                }
            }

            // 2. Pull newer remote profiles from other devices
            for (remote in remoteList) {
                val local = localMap[remote.id]
                if (local == null || remote.clientUpdatedAtMs > local.updatedAtMs) {
                    val domain = remote.toDomain(userId)
                    dao.upsertProfile(domain.toEntity().copy(syncedToCloud = true))
                    pulled++
                }
            }

            val total = dao.getProfilesSnapshot(userId).size
            ControllerSyncResult(
                pushed = pushed,
                pulled = pulled,
                totalProfiles = total,
                message = "Cloud synced ($pushed pushed, $pulled pulled)"
            )
        }
    }

    private fun canUseCloudAuth(): Boolean {
        return runCatching { FirebaseAuth.getInstance().currentUser != null }.getOrDefault(false)
    }

    private fun ControllerProfileEntity.toDomain(): ControllerProfile {
        val cat = runCatching { ControllerProfileCategory.valueOf(category) }
            .getOrDefault(ControllerProfileCategory.SYSTEM_NAVIGATION)
        val haptic = runCatching { HapticProfilePreset.valueOf(hapticPreset) }
            .getOrDefault(HapticProfilePreset.PRECISION_MICRO)
        return ControllerProfile(
            id = id,
            userId = userId,
            name = name,
            category = cat,
            cursorSensitivity = cursorSensitivity,
            touchpadSensitivity = touchpadSensitivity,
            deadzone = deadzone,
            predictionHorizonMs = predictionHorizonMs,
            smoothingFactor = smoothingFactor,
            hapticPreset = haptic,
            pollingCapHz = pollingCapHz,
            buttonMappings = ControllerProfile.decodeMappingsJson(mappingsJson, cat),
            isActive = isActive,
            updatedAtMs = updatedAtMs,
            syncedToCloud = syncedToCloud
        )
    }

    private fun ControllerProfile.toEntity(): ControllerProfileEntity {
        return ControllerProfileEntity(
            id = id,
            userId = userId,
            name = name,
            category = category.name,
            cursorSensitivity = cursorSensitivity,
            touchpadSensitivity = touchpadSensitivity,
            deadzone = deadzone,
            predictionHorizonMs = predictionHorizonMs,
            smoothingFactor = smoothingFactor,
            hapticPreset = hapticPreset.name,
            pollingCapHz = pollingCapHz,
            mappingsJson = encodeMappingsJson(),
            isActive = isActive,
            syncedToCloud = syncedToCloud,
            updatedAtMs = updatedAtMs
        )
    }

    private fun ControllerProfileEntity.toCloudDoc(): CloudControllerProfileDoc {
        return CloudControllerProfileDoc(
            id = id,
            userId = userId,
            name = name,
            category = category,
            cursorSensitivity = cursorSensitivity.toDouble(),
            touchpadSensitivity = touchpadSensitivity.toDouble(),
            deadzone = deadzone.toDouble(),
            predictionHorizonMs = predictionHorizonMs.toDouble(),
            smoothingFactor = smoothingFactor.toDouble(),
            hapticPreset = hapticPreset,
            pollingCapHz = pollingCapHz.toLong(),
            mappingsJson = mappingsJson,
            activeProfile = isActive,
            deviceId = deviceId,
            clientUpdatedAtMs = updatedAtMs
        )
    }

    private fun CloudControllerProfileDoc.toDomain(userId: String): ControllerProfile {
        val cat = runCatching { ControllerProfileCategory.valueOf(category) }
            .getOrDefault(ControllerProfileCategory.SYSTEM_NAVIGATION)
        val haptic = runCatching { HapticProfilePreset.valueOf(hapticPreset) }
            .getOrDefault(HapticProfilePreset.PRECISION_MICRO)
        return ControllerProfile(
            id = id.ifBlank { java.util.UUID.randomUUID().toString() },
            userId = userId,
            name = name.ifBlank { "Synced Profile" },
            category = cat,
            cursorSensitivity = cursorSensitivity.toFloat().coerceIn(0.2f, 4.0f),
            touchpadSensitivity = touchpadSensitivity.toFloat().coerceIn(0.2f, 4.0f),
            deadzone = deadzone.toFloat().coerceIn(0.01f, 0.45f),
            predictionHorizonMs = predictionHorizonMs.toFloat().coerceIn(0f, 30f),
            smoothingFactor = smoothingFactor.toFloat().coerceIn(0.05f, 0.85f),
            hapticPreset = haptic,
            pollingCapHz = pollingCapHz.toInt().coerceIn(60, 250),
            buttonMappings = ControllerProfile.decodeMappingsJson(mappingsJson, cat),
            isActive = activeProfile,
            updatedAtMs = clientUpdatedAtMs,
            syncedToCloud = true
        )
    }
}
