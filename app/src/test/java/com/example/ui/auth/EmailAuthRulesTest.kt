package com.example.ui.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailAuthRulesTest {

    @Test
    fun validEmails_pass_andAreTrimmed() {
        assertNull(EmailAuthRules.validateEmail("  sarah@example.com "))
        assertEquals("sarah@example.com", EmailAuthRules.normalizeEmail("  sarah@example.com "))
    }

    @Test
    fun invalidEmails_areRejected() {
        listOf("", "   ", "plain", "a@b", "a b@c.com", "@c.com", "a@.com").forEach {
            assertNotNull("expected '$it' to be rejected", EmailAuthRules.validateEmail(it))
        }
    }

    @Test
    fun signUp_requiresMinimumPasswordLength_butSignInDoesNot() {
        assertNotNull(EmailAuthRules.validateCredentials("a@b.co", "12345", isSignUp = true))
        assertNull(EmailAuthRules.validateCredentials("a@b.co", "123456", isSignUp = true))
        assertNull(EmailAuthRules.validateCredentials("a@b.co", "12345", isSignUp = false))
    }

    @Test
    fun emptyPassword_isAlwaysRejected() {
        assertNotNull(EmailAuthRules.validateCredentials("a@b.co", "", isSignUp = false))
        assertNotNull(EmailAuthRules.validateCredentials("a@b.co", "", isSignUp = true))
    }

    @Test
    fun badEmail_isReportedBeforePassword() {
        assertEquals("Enter your email.", EmailAuthRules.validateCredentials("", "", isSignUp = false))
    }

    @Test
    fun wrongPasswordAndUnknownUser_shareOneMessage_soAccountsCannotBeProbed() {
        val wrong = EmailAuthRules.messageForErrorCode("ERROR_WRONG_PASSWORD")
        assertEquals(wrong, EmailAuthRules.messageForErrorCode("ERROR_USER_NOT_FOUND"))
        assertEquals(wrong, EmailAuthRules.messageForErrorCode("ERROR_INVALID_CREDENTIAL"))
    }

    @Test
    fun knownCodesGetSpecificMessages_unknownCodesGetAFallback() {
        assertTrue(EmailAuthRules.messageForErrorCode("ERROR_EMAIL_ALREADY_IN_USE").contains("already exists"))
        assertTrue(EmailAuthRules.messageForErrorCode("ERROR_TOO_MANY_REQUESTS").contains("Too many"))
        assertTrue(EmailAuthRules.messageForErrorCode("ERROR_OPERATION_NOT_ALLOWED").contains("isn't enabled"))
        assertTrue(EmailAuthRules.messageForErrorCode(null).contains("try again"))
        assertTrue(EmailAuthRules.messageForErrorCode("SOMETHING_NEW").contains("try again"))
    }
}
