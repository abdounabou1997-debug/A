package com.example.core.security

/**
 * Strict owner-only access gate for Sarah AI's Admin & Operations console.
 * Only Abdessamad Naboulsi (Abdou.nabou.1997@gmail.com) is authorized to access
 * admin telemetry, security policies, recovery controls, and system ops.
 */
object AdminAccessPolicy {
    const val OWNER_NAME: String = "Abdessamad Naboulsi"
    const val OWNER_EMAIL: String = "abdou.nabou.1997@gmail.com"

    fun isOwnerAdmin(email: String?): Boolean {
        if (email.isNullOrBlank()) return false
        return email.trim().equals(OWNER_EMAIL, ignoreCase = true)
    }
}
