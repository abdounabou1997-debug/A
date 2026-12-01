package com.example.core.security

/**
 * Strict owner-only access gate for Sarah AI's Admin & Operations console.
 * Only Abdessamad Naboulsi (Abdou.nabou.1997@gmail.com) is authorized to access
 * admin telemetry, security policies, recovery controls, and system ops.
 */
object AdminAccessPolicy {
    const val OWNER_NAME: String = "Abdessamad Naboulsi"
    const val OWNER_EMAIL: String = "abdou.nabou.1997@gmail.com"

    /** Address match only. Do not use this alone to unlock anything: anyone can type this address. */
    fun isOwnerAdmin(email: String?): Boolean {
        if (email.isNullOrBlank()) return false
        return email.trim().equals(OWNER_EMAIL, ignoreCase = true)
    }

    /**
     * Use this for access decisions. With email/password sign-up anyone can register the owner's
     * address, so the address must also be verified (Google accounts always are).
     */
    fun isOwnerAdmin(email: String?, emailVerified: Boolean): Boolean =
        emailVerified && isOwnerAdmin(email)
}
