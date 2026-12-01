package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.system.FirebaseSetupReport

/**
 * Shown instead of the app when the build has no Firebase configuration, so a half-configured
 * APK explains itself instead of crashing on the first frame.
 */
@Composable
fun FirebaseSetupScreen(report: FirebaseSetupReport, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        SelectionContainer {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Sarah needs her Firebase config",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "This build was made without app/google-services.json, so sign-in and cloud " +
                        "features cannot start. Nothing is broken on your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                report.issues.forEach { issue ->
                    Text(
                        text = "• $issue",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = "To fix it (for whoever builds the app):",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "1. In the Firebase console, open Project settings → Your apps and download " +
                        "google-services.json.\n" +
                        "2. Local build: copy it into the app/ folder and rebuild.\n" +
                        "   GitHub Actions build: base64 it and save it as the repository secret " +
                        "GOOGLE_SERVICES_JSON_BASE64, then re-run the workflow.\n" +
                        "3. For Google sign-in, add this build's SHA-1 fingerprint to the Firebase app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}
