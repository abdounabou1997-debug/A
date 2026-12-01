package com.example.core.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminVerifiedEmailTest {

    @Test
    fun ownerAddress_withVerifiedEmail_isAdmin() {
        assertTrue(AdminAccessPolicy.isOwnerAdmin("abdou.nabou.1997@gmail.com", emailVerified = true))
        assertTrue(AdminAccessPolicy.isOwnerAdmin(" Abdou.Nabou.1997@Gmail.com ", emailVerified = true))
    }

    @Test
    fun ownerAddress_withoutVerification_isNotAdmin() {
        // Email/password sign-up lets anyone register this address; it must not unlock the console.
        assertFalse(AdminAccessPolicy.isOwnerAdmin("abdou.nabou.1997@gmail.com", emailVerified = false))
    }

    @Test
    fun otherAddresses_areNeverAdmin_evenWhenVerified() {
        assertFalse(AdminAccessPolicy.isOwnerAdmin("guest@example.com", emailVerified = true))
        assertFalse(AdminAccessPolicy.isOwnerAdmin(null, emailVerified = true))
    }
}
