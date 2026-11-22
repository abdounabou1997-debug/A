package com.example.data.repository

import com.example.base.FirestoreEmulatorTestBase
import com.example.data.cloud.SarahCloudRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.UUID

class SarahCloudRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun createAndObserveMemory_authenticatedOwner_succeeds() = runBlocking {
        signInTestUser(ALICE_EMAIL)
        val repository = SarahCloudRepository(firestore, auth)
        val memId = "mem_${UUID.randomUUID()}"

        val createdId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createMemory(
                memoryId = memId,
                content = "Sarah learned Kotlin coroutine structured concurrency",
                source = "chat",
                tags = listOf("kotlin", "concurrency"),
                importance = 0.88
            )
        }
        assertEquals(memId, createdId)

        val fetched = withTimeout(DEFAULT_TIMEOUT_MS) { repository.getMemoryById(memId) }
        assertNotNull(fetched)
        assertEquals("Sarah learned Kotlin coroutine structured concurrency", fetched?.content)

        val list = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeMemories().first { items -> items.any { it.id == memId } }
        }
        assertTrue(list.any { it.id == memId })
    }

    @Test
    fun appendAuditLog_andUpsertSkill_succeeds() = runBlocking {
        signInTestUser(ALICE_EMAIL)
        val repository = SarahCloudRepository(firestore, auth)
        val logId = "audit_${UUID.randomUUID()}"
        val skillId = "skill_${UUID.randomUUID()}"

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.appendAuditLog(
                logId = logId,
                action = "NEURAL_TRAIN_EPOCH",
                pipeline = "LOCAL",
                detail = "Updated 384x64 MLP weights via SGD",
                status = "SUCCESS",
                latencyMs = 19L,
                integrityHash = "abcdef0123456789abcdef0123456789"
            )
            repository.upsertSkill(
                skillId = skillId,
                name = "GitHub Diff Analysis",
                domain = "Coding",
                proficiency = 0.82,
                usageCount = 4L,
                promptTemplate = "Inspect repo tree and summarize modules",
                version = 1L
            )
        }

        val logs = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeAuditLogs().first { it.any { doc -> doc.id == logId } }
        }
        assertTrue(logs.any { it.id == logId })
    }

    @Test
    fun crossUserRead_isRejectedWithPermissionDenied() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val aliceRepo = SarahCloudRepository(firestore, auth)
        val memId = "mem_${UUID.randomUUID()}"
        withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.createMemory(
                memoryId = memId,
                content = "Private encrypted note",
                source = "storage",
                tags = listOf("private"),
                importance = 0.9
            )
        }

        signInTestUser(BOB_EMAIL)
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                firestore.collection("users").document(aliceUid)
                    .collection("memories").document(memId)
                    .get().await()
            }
            fail("Expected PERMISSION_DENIED for cross-user read")
        } catch (e: Exception) {
            val fsEx = e as? FirebaseFirestoreException ?: e.unwrapFirestoreException()
            assertNotNull("Expected FirebaseFirestoreException, got $e", fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
        }
    }

    @Test
    fun unauthenticatedRead_isRejectedWithPermissionDenied() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        auth.signOut()

        val repository = SarahCloudRepository(firestore, auth)
        try {
            withTimeout(FLOW_TIMEOUT_MS) { repository.observeMemories().first() }
            fail("Expected IllegalStateException when unauthenticated")
        } catch (_: IllegalStateException) {
            // Expected fail-fast guard in repository
        }

        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                firestore.collection("users").document(aliceUid)
                    .collection("memories").get().await()
            }
            fail("Expected PERMISSION_DENIED for unauthenticated Firestore query")
        } catch (e: Exception) {
            val fsEx = e as? FirebaseFirestoreException ?: e.unwrapFirestoreException()
            assertNotNull("Expected FirebaseFirestoreException, got $e", fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
        }
    }

    private companion object {
        const val ALICE_EMAIL = "sarah_alice@test.com"
        const val BOB_EMAIL = "sarah_bob@test.com"
        const val DEFAULT_TIMEOUT_MS = 5000L
        const val FLOW_TIMEOUT_MS = 4000L
    }
}
