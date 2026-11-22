package com.example.controller

import android.content.Context
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.example.ai.SarahConversationalAction
import com.example.ai.SarahConversationalRouter
import com.example.ai.VoiceCommandCategory
import com.example.ai.VoiceToTextCommandModule
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuantumPredictiveCursorEngineTest {

    @Test
    fun deadzoneAndPredictiveExtrapolation_eliminateLagDuringFastMotion(): Unit {
        val engine = QuantumPredictiveCursorEngine()
        engine.setScreenBounds(1080, 2400)
        engine.resetCenter()

        // Analog input inside deadzone should collapse cleanly to zero
        assertEquals(0f, engine.shapeStickAxis(0.05f, deadzone = 0.08f), 0.0001f)
        assertTrue(engine.shapeStickAxis(0.90f, deadzone = 0.08f) > 0.7f)

        val profile = ControllerProfile.defaultPresets("u1").first().copy(
            predictionHorizonMs = 18f,
            touchpadSensitivity = 1.5f
        )
        val specs = ControllerDeviceSpecs(refreshRateHz = 120, thermalSeverity = 0, deviceBatteryPercent = 90)

        var lastSample: PredictiveCursorSample? = null
        repeat(6) {
            lastSample = engine.stepTouchpadDelta(
                deltaPxX = 24f,
                deltaPxY = -10f,
                dtMs = 12f,
                profile = profile,
                specs = specs
            )
        }
        val sample = lastSample!!
        assertTrue("Predicted X should lead actual X on positive velocity sweep", sample.predictedX > sample.cursorX)
        assertTrue("Predicted Y should lead actual Y on upward velocity sweep", sample.predictedY < sample.cursorY)
        assertTrue("Predictive horizon should report positive latency savings", sample.latencySavedMs > 1.0f)
        assertTrue("Quantum coherence stays bounded", sample.quantumCoherence in 0.35..1.0)
        assertEquals(125, sample.effectivePollingHz)
        assertFalse(sample.thermalGovernorActive)
    }

    @Test
    fun thermalAndBatteryGovernor_clampsPollingToAvoidThrottling(): Unit {
        val hotSpecs = ControllerDeviceSpecs(
            refreshRateHz = 120,
            thermalSeverity = 3,
            deviceBatteryPercent = 75
        )
        val (hotHz, hotGuard) = QuantumPredictiveCursorEngine.resolveGovernorPolling(250, hotSpecs)
        assertEquals(60, hotHz)
        assertTrue(hotGuard)

        val lowBatSpecs = ControllerDeviceSpecs(
            refreshRateHz = 120,
            thermalSeverity = 0,
            deviceBatteryPercent = 12
        )
        val (batHz, batGuard) = QuantumPredictiveCursorEngine.resolveGovernorPolling(250, lowBatSpecs)
        assertEquals(60, batHz)
        assertTrue(batGuard)
    }

    @Test
    fun profileButtonMappingsJson_roundTripsAccurately(): Unit {
        val original = mapOf(
            DualShock4Button.CROSS to ControllerMappedAction.MOUSE_LEFT_CLICK,
            DualShock4Button.TRIANGLE to ControllerMappedAction.SARAH_VOICE_TALK,
            DualShock4Button.OPTIONS to ControllerMappedAction.TOGGLE_OVERLAY
        )
        val profile = ControllerProfile(
            name = "Custom Test",
            buttonMappings = original
        )
        val encoded = profile.encodeMappingsJson()
        val decoded = ControllerProfile.decodeMappingsJson(encoded)
        assertEquals(ControllerMappedAction.MOUSE_LEFT_CLICK, decoded[DualShock4Button.CROSS])
        assertEquals(ControllerMappedAction.SARAH_VOICE_TALK, decoded[DualShock4Button.TRIANGLE])
        assertEquals(ControllerMappedAction.TOGGLE_OVERLAY, decoded[DualShock4Button.OPTIONS])
    }

    @Test
    fun controllerHub_handlesLowBatteryAlertKeyEventsAndVoiceTrigger(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hub = DualShock4ControllerHub(context)

        // Low battery alert check
        hub.reportControllerBatteryLevel(14, isCharging = false)
        assertTrue(hub.state.value.lowBatteryAlert)
        assertEquals(14, hub.state.value.controllerBatteryPct)

        hub.reportControllerBatteryLevel(85, isCharging = true)
        assertFalse(hub.state.value.lowBatteryAlert)

        // Haptic curve generation
        val (timings, amps) = DualShock4HapticsEngine.patternFor(
            HapticProfilePreset.DUALSENSE_TACTILE,
            ControllerHapticEvent.CURSOR_CLICK
        )
        assertTrue(timings.isNotEmpty() && amps.isNotEmpty())

        // Button simulation triggers voice event
        var triggeredVoiceSource: String? = null
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            triggeredVoiceSource = withTimeout(3000L) {
                hub.sarahVoiceEvents.first()
            }
        }
        val mapped = hub.simulateButtonPress(DualShock4Button.TRIANGLE)
        assertEquals(ControllerMappedAction.SARAH_VOICE_TALK, mapped)
        job.join()
        assertEquals("Triangle", triggeredVoiceSource)

        // Hardware KeyEvent toggle overlay check
        val optionsDown = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_START)
        assertTrue(hub.handleKeyEvent(optionsDown))
        assertTrue(hub.state.value.overlayVisible)
    }

    @Test
    fun conversationalAndVoiceRouters_recognizeDualShock4Intents(): Unit {
        val action = SarahConversationalRouter.detectAction("connect my dualshock 4 controller mouse")
        assertEquals(SarahConversationalAction.OpenController, action)

        val (cmd, category) = VoiceToTextCommandModule.resolveSpokenCommand("Hey Sarah, check dualshock controller status")
        assertEquals("controller status", cmd)
        assertEquals(VoiceCommandCategory.ENGINE_CONTROL, category)
    }
}
