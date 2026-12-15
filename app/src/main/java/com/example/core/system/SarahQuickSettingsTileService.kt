package com.example.core.system

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MainActivity
import com.example.ai.v2.NetworkGate
import com.example.core.security.SarahPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile ("Sarah AI Stage") — launches directly into Sarah's unified Stage
 * from anywhere on the OS.
 */
class SarahStageTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.state = Tile.STATE_ACTIVE
            tile.label = "Ask Sarah"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = if (NetworkGate.shared.isLocalOnly) "0B Local" else "Hybrid Stage"
            }
            tile.updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // Intent overload is only used below API 34
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_SARAH_ACTION, MainActivity.ACTION_OPEN_VOICE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pi = PendingIntent.getActivity(
            this,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

/**
 * Android Quick Settings Tile ("0B Privacy Lock") — toggles Sarah's NetworkGate Local-Only lock
 * right from the system shade.
 */
class SarahPrivacyLockTileService : TileService() {

    private var tileScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        tileScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        tileScope = scope
        scope.launch {
            val prefs = SarahPreferences(applicationContext)
            val locked = runCatching { prefs.settingsFlow.first().localOnlyMode }
                .getOrDefault(NetworkGate.shared.isLocalOnly)
            NetworkGate.shared.setLocalOnly(locked)
            applyTileVisual(locked)
        }
    }

    override fun onClick() {
        super.onClick()
        val scope = tileScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also {
            tileScope = it
        }
        scope.launch {
            val prefs = SarahPreferences(applicationContext)
            val current = runCatching { prefs.settingsFlow.first().localOnlyMode }
                .getOrDefault(NetworkGate.shared.isLocalOnly)
            val next = !current
            prefs.setLocalOnlyMode(next)
            NetworkGate.shared.setLocalOnly(next)
            applyTileVisual(next)
        }
    }

    override fun onStopListening() {
        tileScope?.cancel()
        tileScope = null
        super.onStopListening()
    }

    private fun applyTileVisual(locked: Boolean) {
        qsTile?.let { tile ->
            tile.state = if (locked) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = if (locked) "Sarah 0B Lock" else "Sarah Hybrid"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = if (locked) "Offline Strict" else "Cloud Enabled"
            }
            tile.updateTile()
        }
    }
}
