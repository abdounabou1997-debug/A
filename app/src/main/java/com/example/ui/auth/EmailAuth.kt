package com.example.ui.auth

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Pure validation and wording for email sign-in; no Android or Firebase calls, so it is unit-tested. */
object EmailAuthRules {
    /** Firebase Auth's default minimum; a stricter Firebase password policy is reported by the server. */
    const val MIN_PASSWORD_LENGTH = 6

    private val EMAIL_PATTERN = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun normalizeEmail(raw: String): String = raw.trim()

    fun validateEmail(raw: String): String? {
        val email = normalizeEmail(raw)
        return when {
            email.isEmpty() -> "Enter your email."
            !EMAIL_PATTERN.matches(email) -> "That email doesn't look right."
            else -> null
        }
    }

    /** Returns a user-facing problem, or null when the form can be submitted. */
    fun validateCredentials(email: String, password: String, isSignUp: Boolean): String? {
        validateEmail(email)?.let { return it }
        return when {
            password.isEmpty() -> "Enter your password."
            isSignUp && password.length < MIN_PASSWORD_LENGTH ->
                "Use at least $MIN_PASSWORD_LENGTH characters for your password."
            else -> null
        }
    }

    fun messageForErrorCode(code: String?): String = when (code) {
        "ERROR_INVALID_EMAIL" -> "That email doesn't look right."
        "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND" ->
            "Email or password is incorrect."
        "ERROR_EMAIL_ALREADY_IN_USE" ->
            "An account with this email already exists. Sign in instead, or use Google if that's how you signed up."
        "ERROR_WEAK_PASSWORD" -> "Choose a stronger password."
        "ERROR_USER_DISABLED" -> "This account has been disabled."
        "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Wait a bit and try again."
        "ERROR_OPERATION_NOT_ALLOWED" -> "Email sign-in isn't enabled for this app yet."
        else -> "Couldn't complete that. Check your connection and try again."
    }
}

/** Firebase Auth email/password calls. Failures carry a friendly message from [EmailAuthRules]. */
object EmailAuthHelper {

    suspend fun signIn(email: String, password: String): Result<Unit> = attempt {
        Firebase.auth.signInWithEmailAndPassword(EmailAuthRules.normalizeEmail(email), password).await()
    }

    suspend fun signUp(email: String, password: String): Result<Unit> = attempt {
        val created = Firebase.auth
            .createUserWithEmailAndPassword(EmailAuthRules.normalizeEmail(email), password)
            .await()
        // Best effort: a verified email is what unlocks owner-only features (see AdminAccessPolicy).
        try {
            created.user?.sendEmailVerification()?.await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> = attempt {
        Firebase.auth.sendPasswordResetEmail(EmailAuthRules.normalizeEmail(email)).await()
    }

    private suspend fun attempt(block: suspend () -> Unit): Result<Unit> =
        try {
            block()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val code = (e as? FirebaseAuthException)?.errorCode
            val message = if (e is FirebaseNetworkException) {
                "No connection. Check your internet and try again."
            } else {
                EmailAuthRules.messageForErrorCode(code)
            }
            Result.failure(IllegalStateException(message, e))
        }
}
