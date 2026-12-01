package com.example.core.system

import android.content.Context
import com.google.firebase.FirebaseApp

/**
 * What the build was given at compile time. Firebase is configured from `app/google-services.json`
 * (processed by the google-services Gradle plugin); a build made without that file has no default
 * FirebaseApp, so anything that touches `Firebase.auth` would crash at launch.
 */
data class FirebaseSetupReport(
    /** A default FirebaseApp exists, so Auth/Firestore/AI Logic can be used. */
    val firebaseReady: Boolean,
    /** `default_web_client_id` exists, so Google sign-in can be offered. */
    val googleSignInReady: Boolean
) {
    /** Human-readable problems, empty when everything is configured. */
    val issues: List<String>
        get() = buildList {
            if (!firebaseReady) {
                add("Firebase is not configured: this build has no app/google-services.json.")
            }
            if (!googleSignInReady) {
                add("Google sign-in is unavailable: default_web_client_id is missing.")
            }
        }
}

object FirebaseSetupCheck {

    /** Pure decision logic, kept separate from Android calls so it is unit-testable. */
    fun evaluate(defaultAppPresent: Boolean, webClientIdPresent: Boolean) =
        FirebaseSetupReport(
            firebaseReady = defaultAppPresent,
            googleSignInReady = defaultAppPresent && webClientIdPresent
        )

    @Suppress("DiscouragedApi")
    fun inspect(context: Context): FirebaseSetupReport {
        val appPresent = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
        val webClientId = context.resources.getIdentifier(
            "default_web_client_id", "string", context.packageName
        ) != 0
        return evaluate(defaultAppPresent = appPresent, webClientIdPresent = webClientId)
    }
}
