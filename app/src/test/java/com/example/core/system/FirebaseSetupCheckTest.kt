package com.example.core.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseSetupCheckTest {

    @Test
    fun fullyConfigured_hasNoIssues() {
        val report = FirebaseSetupCheck.evaluate(defaultAppPresent = true, webClientIdPresent = true)
        assertTrue(report.firebaseReady)
        assertTrue(report.googleSignInReady)
        assertTrue(report.issues.isEmpty())
    }

    @Test
    fun noGoogleServicesFile_blocksFirebaseAndGoogleSignIn() {
        val report = FirebaseSetupCheck.evaluate(defaultAppPresent = false, webClientIdPresent = false)
        assertFalse(report.firebaseReady)
        assertFalse(report.googleSignInReady)
        assertEquals(2, report.issues.size)
    }

    @Test
    fun missingWebClientId_onlyDisablesGoogleSignIn() {
        val report = FirebaseSetupCheck.evaluate(defaultAppPresent = true, webClientIdPresent = false)
        assertTrue(report.firebaseReady)
        assertFalse(report.googleSignInReady)
        assertEquals(1, report.issues.size)
    }

    @Test
    fun webClientIdWithoutFirebaseApp_isNeverReportedAsReady() {
        val report = FirebaseSetupCheck.evaluate(defaultAppPresent = false, webClientIdPresent = true)
        assertFalse(report.googleSignInReady)
    }
}
