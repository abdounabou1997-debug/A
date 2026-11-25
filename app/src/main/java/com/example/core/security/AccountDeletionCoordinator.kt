package com.example.core.security

import com.example.ai.v2.NetworkGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class AccountDeletionResult(
    val cloudDocsDeleted: Int,
    val localDirectoriesDeleted: Int,
    val keystoreCleared: Boolean
)

/**
 * Coordinates GDPR-style full account & device data erasure:
 * 1. Re-authenticate the active Google user (aborts before any deletion if re-auth fails).
 * 2. Batch-delete all owner-deletable Firestore subcollections under `users/{uid}`.
 * 3. Delete Firebase Auth account + clear credential state & sign out.
 * 4. Wipe local Room tables, DataStore prefs, Keystore AES key, and downloaded model artifacts.
 */
class AccountDeletionCoordinator(
    private val reauthenticate: suspend () -> Result<Unit>,
    private val getCurrentUserId: () -> String?,
    private val deleteCloudData: suspend (uid: String) -> Int,
    private val deleteAuthUser: suspend () -> Unit,
    private val clearCredentialAndSignOut: suspend () -> Unit,
    private val clearLocalDatabase: suspend () -> Unit,
    private val clearLocalPreferences: suspend () -> Unit,
    private val deleteVaultKey: () -> Boolean,
    private val localModelDirectories: () -> List<File>,
    private val resetNetworkGate: () -> Unit = { NetworkGate.shared.resetForTests() }
) {
    suspend fun executeDeletion(): Result<AccountDeletionResult> {
        val uid = getCurrentUserId()
            ?: return Result.failure(IllegalStateException("No signed-in Google account found."))

        val reauthResult = runCatching { reauthenticate() }
            .getOrElse { Result.failure(it) }
        if (reauthResult.isFailure) {
            return Result.failure(
                reauthResult.exceptionOrNull()
                    ?: IllegalStateException("Google re-authentication failed.")
            )
        }

        return try {
            val cloudDeleted = deleteCloudData(uid)
            deleteAuthUser()
            runCatching { clearCredentialAndSignOut() }

            var dirsDeleted = 0
            withContext(Dispatchers.IO) {
                clearLocalDatabase()
                clearLocalPreferences()
                localModelDirectories().forEach { dir ->
                    if (dir.exists() && dir.deleteRecursively()) {
                        dirsDeleted++
                    }
                }
            }
            val keystoreCleared = deleteVaultKey()
            resetNetworkGate()

            Result.success(
                AccountDeletionResult(
                    cloudDocsDeleted = cloudDeleted,
                    localDirectoriesDeleted = dirsDeleted,
                    keystoreCleared = keystoreCleared
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
