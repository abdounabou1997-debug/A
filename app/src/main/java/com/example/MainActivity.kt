package com.example

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.controller.DualShock4ControllerHub
import com.example.core.security.configureAppCheck
import com.example.core.system.FirebaseSetupCheck
import com.example.ui.AppNavigation
import com.example.ui.screens.FirebaseSetupScreen
import com.example.ui.theme.SarahTheme

data class IncomingLaunchRequest(
    val id: Long = System.currentTimeMillis(),
    val action: String = MainActivity.ACTION_OPEN_HUB,
    val sharedText: String? = null,
    val sharedImageUri: Uri? = null
)

class MainActivity : ComponentActivity() {

    private var pendingLaunchRequest by mutableStateOf<IncomingLaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        pendingLaunchRequest = parseLaunchIntent(intent)
        // Without a default FirebaseApp (no google-services.json at build time) AppNavigation would
        // crash on its first frame, so explain the problem instead of launching into it.
        val firebaseSetup = FirebaseSetupCheck.inspect(this)
        enableEdgeToEdge()
        setContent {
            SarahTheme {
                if (firebaseSetup.firebaseReady) {
                    AppNavigation(
                        launchRequest = pendingLaunchRequest,
                        onConsumeLaunchRequest = { pendingLaunchRequest = null }
                    )
                } else {
                    FirebaseSetupScreen(report = firebaseSetup)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingLaunchRequest = parseLaunchIntent(intent)
    }

    @SuppressLint("RestrictedApi") // super.dispatchKeyEvent is the standard Activity override
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val hub = DualShock4ControllerHub.activeInstance
        if (hub != null && hub.handleKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        val hub = DualShock4ControllerHub.activeInstance
        if (hub != null && hub.handleMotionEvent(ev)) {
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    private fun parseLaunchIntent(intent: Intent?): IncomingLaunchRequest? {
        if (intent == null) return null
        val extraAction = intent.getStringExtra(EXTRA_SARAH_ACTION)
        if (!extraAction.isNullOrBlank()) {
            return IncomingLaunchRequest(action = extraAction)
        }
        if (intent.action == Intent.ACTION_ASSIST) {
            return IncomingLaunchRequest(action = ACTION_OPEN_VOICE)
        }
        if (intent.action == Intent.ACTION_SEND) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            val sharedUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (!sharedText.isNullOrBlank() || sharedUri != null) {
                return IncomingLaunchRequest(
                    action = ACTION_SHARED_INPUT,
                    sharedText = sharedText,
                    sharedImageUri = sharedUri
                )
            }
        }
        return null
    }

    companion object {
        const val EXTRA_SARAH_ACTION = "extra_sarah_launch_action"
        const val ACTION_OPEN_HUB = "open_hub"
        const val ACTION_OPEN_VOICE = "open_voice"
        const val ACTION_OPEN_CAMERA = "open_camera"
        const val ACTION_OPEN_SOCIETY = "open_society"
        const val ACTION_SHARED_INPUT = "shared_input"
    }
}
