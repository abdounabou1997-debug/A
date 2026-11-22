package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.controller.ControllerDeviceSpecs
import com.example.controller.ControllerMappedAction
import com.example.controller.ControllerProfile
import com.example.controller.ControllerProfileCategory
import com.example.controller.DualShock4Button
import com.example.controller.DualShock4StateSnapshot
import com.example.controller.HapticProfilePreset
import com.example.ui.screens.DualShock4ControlHubScreen
import com.example.ui.theme.SarahTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class DualShock4ControlHubUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dualShock4ControlHub_displaysTelemetryHandlesProfilesOverlayAndCloudSync(): Unit {
        val profiles = ControllerProfile.defaultPresets("user_1")
        var activeProfile = profiles.first()
        var state = DualShock4StateSnapshot(
            connected = true,
            connectionTransport = "Bluetooth LE / Classic Link",
            controllerBatteryPct = 18,
            lowBatteryAlert = true,
            predictedLatencySavedMs = 14.2f,
            overlayVisible = false,
            deviceSpecs = ControllerDeviceSpecs(
                modelName = "Pixel 9 Pro",
                totalRamMb = 12288L,
                cpuCores = 8,
                refreshRateHz = 120
            )
        )

        var selectedProfileId: String? = null
        var selectedHaptic: HapticProfilePreset? = null
        var offlineToggledTo: Boolean? = null
        var cloudSyncCalled = false
        var autoTuneCalled = false
        var overlayToggledTo: Boolean? = null

        composeRule.setContent {
            SarahTheme {
                DualShock4ControlHubScreen(
                    controllerState = state,
                    activeProfile = activeProfile,
                    profiles = profiles,
                    onSelectProfile = { selectedProfileId = it },
                    onCreateProfile = { _, _ -> },
                    onDeleteProfile = {},
                    onUpdateSensitivity = { _, _, _, _ -> },
                    onSelectHapticPreset = { selectedHaptic = it },
                    onRemapButton = { _, _ -> },
                    onTestButton = {},
                    onTouchpadDelta = { _, _ -> },
                    onToggleOverlay = { overlayToggledTo = it },
                    onToggleCursor = {},
                    onToggleOfflineMode = { offlineToggledTo = it },
                    onSyncProfilesCloud = { cloudSyncCalled = true },
                    onAutoTuneWithSarah = { autoTuneCalled = true },
                    onOpenAccessibilitySettings = {},
                    onRequestBluetoothPermission = {},
                    onSpeakToSarah = {}
                )
            }
        }

        composeRule.onNodeWithTag("ds4_status_card").assertIsDisplayed()
        composeRule.onNodeWithText("BAT 18%").assertIsDisplayed()
        composeRule.onNodeWithTag("ds4_profile_chip_ds4_fps_gaming").performScrollTo().performClick()
        assertEquals("ds4_fps_gaming", selectedProfileId)

        composeRule.onNodeWithTag("ds4_haptic_racing_pulse").performScrollTo().performClick()
        assertEquals(HapticProfilePreset.RACING_PULSE, selectedHaptic)

        composeRule.onNodeWithTag("ds4_offline_switch").performScrollTo().performClick()
        assertEquals(true, offlineToggledTo)

        composeRule.onNodeWithTag("ds4_cloud_sync_button").performScrollTo().performClick()
        assertTrue(cloudSyncCalled)

        composeRule.onNodeWithTag("ds4_auto_tune_button").performScrollTo().performClick()
        assertTrue(autoTuneCalled)

        composeRule.onNodeWithTag("ds4_open_mapping_overlay_btn").performScrollTo().performClick()
        assertEquals(true, overlayToggledTo)
    }

    @Test
    fun dualShock4ControlHub_realTimeMappingOverlay_remapsButtonsAndTriggersVoice(): Unit {
        val profiles = ControllerProfile.defaultPresets("user_2")
        val state = DualShock4StateSnapshot(
            connected = true,
            overlayVisible = true
        )
        var remappedPair: Pair<DualShock4Button, ControllerMappedAction>? = null
        var sarahVoiceTriggered = false

        composeRule.setContent {
            SarahTheme {
                DualShock4ControlHubScreen(
                    controllerState = state,
                    activeProfile = profiles.first(),
                    profiles = profiles,
                    onSelectProfile = {},
                    onCreateProfile = { _, _ -> },
                    onDeleteProfile = {},
                    onUpdateSensitivity = { _, _, _, _ -> },
                    onSelectHapticPreset = {},
                    onRemapButton = { btn, act -> remappedPair = btn to act },
                    onTestButton = {},
                    onTouchpadDelta = { _, _ -> },
                    onToggleOverlay = {},
                    onToggleCursor = {},
                    onToggleOfflineMode = {},
                    onSyncProfilesCloud = {},
                    onAutoTuneWithSarah = {},
                    onOpenAccessibilitySettings = {},
                    onRequestBluetoothPermission = {},
                    onSpeakToSarah = { sarahVoiceTriggered = true }
                )
            }
        }

        composeRule.onNodeWithTag("ds4_realtime_mapping_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("ds4_map_btn_circle").performScrollTo().performClick()
        composeRule.onNodeWithTag("ds4_assign_action_sarah_voice_talk").performScrollTo().performClick()
        assertEquals(DualShock4Button.CIRCLE to ControllerMappedAction.SARAH_VOICE_TALK, remappedPair)

        composeRule.onNodeWithTag("ds4_overlay_sarah_mic_button").performScrollTo().performClick()
        assertTrue(sarahVoiceTriggered)
    }
}
