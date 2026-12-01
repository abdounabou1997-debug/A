package com.example.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Optional email sign-in / sign-up below the Google button, collapsed by default so the portal
 * stays minimal. Errors are reported through [onError] so the portal's existing error card shows them.
 */
@Composable
fun EmailAuthSection(
    enabled: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onError: (String?) -> Unit,
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var isSignUp by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    fun setBusy(value: Boolean) {
        working = value
        onBusyChange(value)
    }

    fun submit() {
        onError(null)
        info = null
        val problem = EmailAuthRules.validateCredentials(email, password, isSignUp)
        if (problem != null) {
            onError(problem)
            return
        }
        setBusy(true)
        scope.launch {
            val result = if (isSignUp) {
                EmailAuthHelper.signUp(email, password)
            } else {
                EmailAuthHelper.signIn(email, password)
            }
            setBusy(false)
            result
                .onSuccess { onAuthSuccess() }
                .onFailure { onError(it.message) }
        }
    }

    fun resetPassword() {
        onError(null)
        info = null
        val problem = EmailAuthRules.validateEmail(email)
        if (problem != null) {
            onError(problem)
            return
        }
        setBusy(true)
        scope.launch {
            val result = EmailAuthHelper.sendPasswordReset(email)
            setBusy(false)
            result
                .onSuccess { info = "If an account exists for that email, a reset link is on its way." }
                .onFailure { onError(it.message) }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(
            onClick = {
                expanded = !expanded
                onError(null)
                info = null
            },
            enabled = enabled,
            modifier = Modifier.testTag("email_toggle")
        ) {
            Text(if (expanded) "Hide email sign-in" else "Use email instead")
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    enabled = enabled,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("email_field")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    enabled = enabled,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().testTag("password_field")
                )
                Button(
                    onClick = { submit() },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("email_submit")
                ) {
                    if (working) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(if (isSignUp) "Create account" else "Sign in with email")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            isSignUp = !isSignUp
                            onError(null)
                            info = null
                        },
                        enabled = enabled,
                        modifier = Modifier.testTag("email_mode_toggle")
                    ) {
                        Text(if (isSignUp) "Have an account? Sign in" else "New here? Create an account")
                    }
                    if (!isSignUp) {
                        TextButton(
                            onClick = { resetPassword() },
                            enabled = enabled,
                            modifier = Modifier.testTag("email_forgot")
                        ) {
                            Text("Forgot password?")
                        }
                    }
                }
                info?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
