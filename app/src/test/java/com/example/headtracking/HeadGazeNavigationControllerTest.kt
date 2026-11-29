package com.example.headtracking

import android.Manifest
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ai.SarahConversationalAction
import com.example.ai.SarahConversationalRouter
import com.example.controller.ControllerMappedAction
import com.example.controller.DualShock4ControllerHub
import com.example.controller.DualShock4StateSnapshot
import com.example.core.security.SarahPreferences
import com.example.ui.screens.HeadTrackingScreen
import com.example.ui.theme.SarahTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HeadGazeNavigationControllerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    private class RecordingHeadGazeSink(
        private val widthPx: Int = 1080,
        private val heightPx: Int = 2400
    ) : HeadGazeActionSink {
        var cursorX: Float = widthPx * 0.5f
        var cursorY: Float = heightPx * 0.5f
        var active: Boolean = false
        var lastDwellProgress: Float = 0f
        val dispatched = mutableListOf<Pair<ControllerMappedAction, String>>()

        override fun screenSizePx(): Pair<Int, Int> = widthPx to heightPx

        override fun recenterCursor() {
            cursorX = widthPx * 0.5f
            cursorY = heightPx * 0.5f
        }

        override fun updateCursor(
            dx: Float,
            dy: Float,
            dtMs: Float,
            dwellProgress: Float,
            statusLabel: String
        ): Pair<Float, Float> {
            cursorX = (cursorX + dx).coerceIn(0f, widthPx.toFloat())
            cursorY = (cursorY + dy).coerceIn(0f, heightPx.toFloat())
            return cursorX to cursorY
        }

        override fun setHeadTrackingState(
            active: Boolean,
            dwellProgress: Float,
            statusLabel: String?
        ) {
            this.active = active
            this.lastDwellProgress = dwellProgress
        }

        override fun dispatchAction(action: ControllerMappedAction, label: String) {
            dispatched.add(action to label)
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun calibrationAveragesNeutralPoseAndZerosSubsequentOffset() {
        val sink = RecordingHeadGazeSink()
        val persisted = mutableListOf<HeadTrackingConfig>()
        val controller = HeadGazeNavigationController(sink) { persisted.add(it) }

        controller.startCalibration(enableAfterCalibration = true)
        assertEquals(HeadTrackingStatus.CALIBRATING, controller.state.value.status)

        val baseTime = 10_000L
        for (i in 0 until HeadGazeNavigationController.CALIBRATION_SAMPLE_COUNT) {
            controller.processPoseSample(
                HeadPoseSample(
                    yawDeg = 12f,
                    pitchDeg = -6f,
                    gazeOffsetX = 0.2f,
                    gazeOffsetY = -0.1f,
                    timestampMs = baseTime + i * 40L
                )
            )
        }

        val stateAfterCal = controller.state.value
        assertEquals(HeadTrackingStatus.ACTIVE, stateAfterCal.status)
        assertTrue(abs(stateAfterCal.config.calibratedCenterYawDeg - 12f) < 0.01f)
        assertTrue(abs(stateAfterCal.config.calibratedCenterPitchDeg + 6f) < 0.01f)
        assertTrue(abs(stateAfterCal.config.calibratedGazeOffsetX - 0.2f) < 0.01f)
        assertTrue(abs(stateAfterCal.config.calibratedGazeOffsetY + 0.1f) < 0.01f)
        assertTrue(persisted.isNotEmpty())

        // Feeding the same calibrated neutral pose yields near-zero smoothed delta
        val afterNeutral = controller.processPoseSample(
            HeadPoseSample(
                yawDeg = 12f,
                pitchDeg = -6f,
                gazeOffsetX = 0.2f,
                gazeOffsetY = -0.1f,
                timestampMs = baseTime + 500L
            )
        )
        assertTrue(abs(afterNeutral.smoothedYawDeg) < 0.05f)
        assertTrue(abs(afterNeutral.smoothedPitchDeg) < 0.05f)
        assertEquals(0.5f, afterNeutral.normalizedCursorX, 0.01f)
        assertEquals(0.5f, afterNeutral.normalizedCursorY, 0.01f)
    }

    @Test
    fun cursorSteeringIntegratesWithDualShock4ControllerHub() {
        val hub = DualShock4ControllerHub.getOrCreate(context)
        val sink = DualShock4HeadGazeSink(hub)
        val controller = HeadGazeNavigationController(sink)

        controller.setEnabled(true)
        assertTrue(hub.state.value.headTrackingActive)
        val centerX = hub.state.value.cursorX
        val centerY = hub.state.value.cursorY

        // Feed rightward (+yaw) and upward (+pitch) head turns well beyond deadzone
        var t = 20_000L
        var latestControllerState = controller.state.value
        repeat(10) {
            t += 35L
            latestControllerState = controller.processPoseSample(
                HeadPoseSample(
                    yawDeg = 16f,
                    pitchDeg = 14f,
                    timestampMs = t
                )
            )
        }

        val hubState = hub.state.value
        assertTrue(hubState.headTrackingActive)
        assertTrue("Expected hub cursorX to steer right of center", hubState.cursorX > centerX + 10f)
        assertTrue("Expected hub cursorY to steer above center", hubState.cursorY < centerY - 10f)
        assertTrue("Expected normalizedCursorX > 0.5", latestControllerState.normalizedCursorX > 0.51f)
        assertTrue("Expected normalizedCursorY < 0.5", latestControllerState.normalizedCursorY < 0.49f)

        controller.setEnabled(false)
        assertFalse(hub.state.value.headTrackingActive)
    }

    @Test
    fun dwellToClickProgressesFiresOnceEnforcesCooldownAndResetsOnMovement() {
        val sink = RecordingHeadGazeSink()
        val controller = HeadGazeNavigationController(sink)
        controller.applyConfig(
            HeadTrackingConfig(
                enabled = true,
                dwellClickEnabled = true,
                dwellTimeMs = 500L,
                dwellRadiusPx = 40f,
                blinkClickEnabled = false,
                headTiltScrollEnabled = false
            )
        )

        // Step 100ms per frame holding neutral pose within deadzone (steady cursor)
        var t = 30_000L
        controller.processPoseSample(HeadPoseSample(yawDeg = 0f, pitchDeg = 0f, timestampMs = t))
        t += 100L
        val early = controller.processPoseSample(HeadPoseSample(yawDeg = 0f, pitchDeg = 0f, timestampMs = t))
        assertTrue("Dwell progress should increase while steady", early.dwellProgress in 0.15f..0.4f)
        assertTrue(sink.dispatched.isEmpty())

        // Reach dwell threshold (500ms total accumulated)
        repeat(4) {
            t += 100L
            controller.processPoseSample(HeadPoseSample(yawDeg = 0f, pitchDeg = 0f, timestampMs = t))
        }
        assertEquals(1, sink.dispatched.count { it.first == ControllerMappedAction.MOUSE_LEFT_CLICK })
        assertEquals(GazeTriggerGesture.DWELL_TAP, controller.state.value.lastGesture)
        assertEquals(0f, controller.state.value.dwellProgress, 0.01f)

        // During 950ms cooldown, staying steady should NOT re-fire
        repeat(4) {
            t += 100L
            val cooling = controller.processPoseSample(HeadPoseSample(yawDeg = 0f, pitchDeg = 0f, timestampMs = t))
            assertEquals(0f, cooling.dwellProgress, 0.01f)
        }
        assertEquals(1, sink.dispatched.count { it.first == ControllerMappedAction.MOUSE_LEFT_CLICK })

        // Wait past cooldown, accumulate some dwell, then sweep outside dwellRadiusPx -> progress resets
        t += 1000L
        controller.processPoseSample(HeadPoseSample(yawDeg = 0f, pitchDeg = 0f, timestampMs = t))
        t += 100L
        val midDwell = controller.processPoseSample(HeadPoseSample(yawDeg = 0f, pitchDeg = 0f, timestampMs = t))
        assertTrue(midDwell.dwellProgress > 0f)

        // Move head sharply so dx > dwellRadiusPx (40px)
        var afterMove = midDwell
        repeat(4) {
            t += 40L
            afterMove = controller.processPoseSample(HeadPoseSample(yawDeg = 22f, pitchDeg = 0f, timestampMs = t))
        }
        assertEquals(0f, afterMove.dwellProgress, 0.01f)
    }

    @Test
    fun blinkClickWinkBackPauseResumeSmileAndEdgeScrollBehaveDeterministically() {
        val sink = RecordingHeadGazeSink()
        val controller = HeadGazeNavigationController(sink)
        controller.applyConfig(
            HeadTrackingConfig(
                enabled = true,
                dwellClickEnabled = false,
                blinkClickEnabled = true,
                winkBackEnabled = true,
                smileVoiceEnabled = true,
                headTiltScrollEnabled = true,
                eyesClosedPauseEnabled = true
            )
        )

        var t = 40_000L

        // 1. Micro-blink (60ms) must be ignored
        controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.05f, rightEyeOpenProb = 0.05f, timestampMs = t))
        t += 60L
        controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.95f, rightEyeOpenProb = 0.95f, timestampMs = t))
        assertTrue(sink.dispatched.isEmpty())

        // 2. Intentional bilateral blink (260ms) fires MOUSE_LEFT_CLICK
        t += 200L
        controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.08f, rightEyeOpenProb = 0.08f, timestampMs = t))
        t += 260L
        val afterBlink = controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.95f, rightEyeOpenProb = 0.95f, timestampMs = t))
        assertEquals(ControllerMappedAction.MOUSE_LEFT_CLICK, sink.dispatched.last().first)
        assertEquals(GazeTriggerGesture.BLINK_CLICK, afterBlink.lastGesture)

        // 3. Left wink (300ms) fires BACK
        t += 300L
        controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.05f, rightEyeOpenProb = 0.95f, timestampMs = t))
        t += 300L
        val afterWink = controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.95f, rightEyeOpenProb = 0.95f, timestampMs = t))
        assertEquals(ControllerMappedAction.BACK, sink.dispatched.last().first)
        assertEquals(GazeTriggerGesture.WINK_BACK, afterWink.lastGesture)

        // 4. Smile fires SARAH_VOICE_TALK when enabled
        t += 300L
        val afterSmile = controller.processPoseSample(HeadPoseSample(0f, 0f, smileProb = 0.92f, timestampMs = t))
        assertEquals(ControllerMappedAction.SARAH_VOICE_TALK, sink.dispatched.last().first)
        assertEquals(GazeTriggerGesture.SMILE_VOICE, afterSmile.lastGesture)

        // 5. Sustained eyes closed (>= 1400ms) pauses, then repeating resumes
        t += 400L
        controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.05f, rightEyeOpenProb = 0.05f, timestampMs = t))
        t += 1450L
        val pausedState = controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.05f, rightEyeOpenProb = 0.05f, timestampMs = t))
        assertEquals(HeadTrackingStatus.PAUSED, pausedState.status)
        assertEquals(GazeTriggerGesture.EYES_CLOSED_PAUSE, pausedState.lastGesture)

        // Open eyes briefly, then hold closed >= 1400ms again to resume
        t += 200L
        controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.95f, rightEyeOpenProb = 0.95f, timestampMs = t))
        t += 200L
        controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.05f, rightEyeOpenProb = 0.05f, timestampMs = t))
        t += 1450L
        val resumedState = controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.05f, rightEyeOpenProb = 0.05f, timestampMs = t))
        assertEquals(HeadTrackingStatus.ACTIVE, resumedState.status)

        // Open eyes before testing edge scroll
        t += 100L
        controller.processPoseSample(HeadPoseSample(0f, 0f, leftEyeOpenProb = 0.95f, rightEyeOpenProb = 0.95f, timestampMs = t))

        // 6. Edge pitch scroll UP at top edge
        sink.cursorY = 40f // top <= 8% of 2400
        repeat(18) {
            t += 45L
            controller.processPoseSample(HeadPoseSample(0f, pitchDeg = 15f, timestampMs = t))
        }
        assertTrue(sink.dispatched.any { it.first == ControllerMappedAction.SCROLL_UP })

        // 7. Edge pitch scroll DOWN at bottom edge
        sink.cursorY = 2360f // bottom >= 92% of 2400
        t += 1000L
        repeat(18) {
            t += 45L
            controller.processPoseSample(HeadPoseSample(0f, pitchDeg = -15f, timestampMs = t))
        }
        assertTrue(sink.dispatched.any { it.first == ControllerMappedAction.SCROLL_DOWN })
    }

    @Test
    fun preferencesPersistenceRouterAndMlKitHeadlessSafetyWork() = runBlocking {
        val prefs = SarahPreferences(context)
        val savedConfig = HeadTrackingConfig(
            enabled = true,
            sensitivityX = 2.15f,
            sensitivityY = 1.80f,
            deadzoneDeg = 3.4f,
            dwellClickEnabled = true,
            dwellTimeMs = 850L,
            blinkClickEnabled = true,
            winkBackEnabled = false,
            smileVoiceEnabled = true,
            headTiltScrollEnabled = true,
            eyesClosedPauseEnabled = true,
            invertX = true,
            calibratedCenterYawDeg = 4.5f,
            calibratedCenterPitchDeg = -2.25f
        )
        prefs.saveHeadTrackingConfig(savedConfig)
        val restored = prefs.settingsFlow.first().headTrackingConfig
        assertEquals(savedConfig.enabled, restored.enabled)
        assertEquals(savedConfig.sensitivityX, restored.sensitivityX, 0.01f)
        assertEquals(savedConfig.sensitivityY, restored.sensitivityY, 0.01f)
        assertEquals(savedConfig.dwellTimeMs, restored.dwellTimeMs)
        assertEquals(savedConfig.winkBackEnabled, restored.winkBackEnabled)
        assertEquals(savedConfig.smileVoiceEnabled, restored.smileVoiceEnabled)
        assertEquals(savedConfig.invertX, restored.invertX)
        assertEquals(savedConfig.calibratedCenterYawDeg, restored.calibratedCenterYawDeg, 0.01f)

        // Headless ML Kit estimator safety
        val disabledEstimator = MlKitFacePoseEstimator(enableMlKit = false)
        val sampleBitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        assertNull(disabledEstimator.estimatePose(sampleBitmap))
        disabledEstimator.close()

        // Conversational router mappings
        assertEquals(SarahConversationalAction.OpenHeadTracking, SarahConversationalRouter.detectAction("Open head tracking"))
        assertEquals(
            SarahConversationalAction.SetHeadTracking(enabled = true, calibrate = false),
            SarahConversationalRouter.detectAction("Sarah start gaze control")
        )
        assertEquals(
            SarahConversationalAction.SetHeadTracking(enabled = false, calibrate = false),
            SarahConversationalRouter.detectAction("Stop head cursor")
        )
        assertEquals(
            SarahConversationalAction.SetHeadTracking(enabled = true, calibrate = true),
            SarahConversationalRouter.detectAction("Calibrate head center")
        )
    }

    @Test
    fun headTrackingScreenRendersAndHandlesControlsAndPracticeTargets() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.CAMERA)

        var state by mutableStateOf(
            HeadTrackingState(
                status = HeadTrackingStatus.OFF,
                faceDetected = true,
                cameraPermissionGranted = true,
                accessibilityServiceEnabled = false,
                config = HeadTrackingConfig(enabled = false)
            )
        )
        var toggleCalls = 0
        var calibrateCalls = 0
        var resetCalCalls = 0
        var updatedConfig: HeadTrackingConfig? = null

        composeRule.setContent {
            SarahTheme {
                HeadTrackingScreen(
                    headTrackingState = state,
                    controllerState = DualShock4StateSnapshot(accessibilityEnabled = false),
                    cameraVisionPipeline = null,
                    onToggleEnabled = { enabled ->
                        toggleCalls += 1
                        state = state.copy(
                            status = if (enabled) HeadTrackingStatus.ACTIVE else HeadTrackingStatus.OFF,
                            config = state.config.copy(enabled = enabled)
                        )
                    },
                    onStartCalibration = {
                        calibrateCalls += 1
                        state = state.copy(status = HeadTrackingStatus.CALIBRATING)
                    },
                    onResetCalibration = {
                        resetCalCalls += 1
                    },
                    onResumeFromPause = {},
                    onUpdateConfig = { cfg ->
                        updatedConfig = cfg
                        state = state.copy(config = cfg)
                    },
                    onRefreshReadiness = { _, _ -> },
                    onOpenAccessibilitySettings = {},
                    onBack = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("head_tracking_hero_card").assertIsDisplayed()
        composeRule.onNodeWithTag("head_tracking_readiness_card").assertIsDisplayed()

        composeRule.onNodeWithTag("head_tracking_toggle_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, toggleCalls)
        assertTrue(state.config.enabled)

        composeRule.onNodeWithTag("head_tracking_calibrate_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, calibrateCalls)
        assertEquals(HeadTrackingStatus.CALIBRATING, state.status)

        composeRule.onNodeWithTag("head_tracking_reset_cal_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, resetCalCalls)

        composeRule.onNodeWithTag("head_tracking_practice_tap_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("head_tracking_practice_tap_button")
            .assertTextContains("Tap Test (1)", substring = true)

        composeRule.onNodeWithTag("head_track_blink_switch")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertFalse(updatedConfig?.blinkClickEnabled ?: true)
    }
}
