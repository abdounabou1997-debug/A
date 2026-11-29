package com.example.headtracking

import com.example.controller.ControllerMappedAction
import com.example.controller.DualShock4ControllerHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign

/**
 * Target sink receiving cursor delta updates and mapped system navigation actions
 * from [HeadGazeNavigationController].
 */
interface HeadGazeActionSink {
    fun screenSizePx(): Pair<Int, Int>
    fun recenterCursor()
    fun updateCursor(
        dx: Float,
        dy: Float,
        dtMs: Float,
        dwellProgress: Float,
        statusLabel: String
    ): Pair<Float, Float>

    fun setHeadTrackingState(active: Boolean, dwellProgress: Float = 0f, statusLabel: String? = null)
    fun dispatchAction(action: ControllerMappedAction, label: String)
}

class DualShock4HeadGazeSink(
    private val hub: DualShock4ControllerHub
) : HeadGazeActionSink {

    override fun screenSizePx(): Pair<Int, Int> {
        val specs = hub.state.value.deviceSpecs
        return specs.screenWidthPx.coerceAtLeast(720) to specs.screenHeightPx.coerceAtLeast(1280)
    }

    override fun recenterCursor() {
        hub.recenterCursor()
    }

    override fun updateCursor(
        dx: Float,
        dy: Float,
        dtMs: Float,
        dwellProgress: Float,
        statusLabel: String
    ): Pair<Float, Float> {
        val sample = hub.driveHeadGazeDelta(
            dx = dx,
            dy = dy,
            dtMs = dtMs,
            dwellProgress = dwellProgress,
            statusLabel = statusLabel
        )
        return sample.predictedX to sample.predictedY
    }

    override fun setHeadTrackingState(active: Boolean, dwellProgress: Float, statusLabel: String?) {
        hub.setHeadTrackingActive(active, statusLabel)
        hub.setDwellProgress(dwellProgress)
    }

    override fun dispatchAction(action: ControllerMappedAction, label: String) {
        hub.dispatchMappedAction(action, sourceButton = null)
        hub.setHeadTrackingActive(active = hub.state.value.headTrackingActive, statusLabel = label)
    }
}

/**
 * Deterministic Head-Tracking & Gaze-Control state machine for hands-free device navigation.
 *
 * Pipeline:
 * 1. Neutral center-pose calibration averaging [CALIBRATION_SAMPLE_COUNT] face pose frames.
 * 2. EMA smoothing + radial deadzone + non-linear head-yaw/pitch + eye-gaze velocity mapping.
 * 3. System-wide cursor positioning via [HeadGazeActionSink] (connected to [DualShock4ControllerHub]
 *    and [com.example.controller.SarahControllerAccessibilityService]).
 * 4. Dwell-to-Click timer with stability radius & post-tap cooldown.
 * 5. Intention-filtered Eye Blink / Left Wink Back / Smile-to-Sarah / Sustained Eyes-Closed Pause /
 *    Edge Tilt Auto-Scroll triggers.
 */
class HeadGazeNavigationController(
    private val sink: HeadGazeActionSink,
    private val onConfigChanged: (HeadTrackingConfig) -> Unit = {}
) {

    private val _state = MutableStateFlow(HeadTrackingState())
    val state: StateFlow<HeadTrackingState> = _state.asStateFlow()

    private val stateLock = Any()

    private var smoothedYaw: Float = 0f
    private var smoothedPitch: Float = 0f
    private var lastSampleTimestampMs: Long = 0L

    // Dwell tracking
    private var dwellAnchorX: Float? = null
    private var dwellAnchorY: Float? = null
    private var dwellAccumulatedMs: Float = 0f
    private var dwellCooldownUntilMs: Long = 0L

    // Eye closure & wink tracking
    private var bothEyesClosedStartMs: Long = -1L
    private var pauseToggledForClosure: Boolean = false
    private var leftWinkStartMs: Long = -1L
    private var lastBlinkTapMs: Long = 0L
    private var lastWinkBackMs: Long = 0L
    private var lastSmileVoiceMs: Long = 0L
    private var edgeScrollHeldMs: Long = 0L
    private var lastEdgeScrollMs: Long = 0L
    private var lastNoFaceCheckMs: Long = 0L

    private val calibrationSamples = mutableListOf<HeadPoseSample>()

    fun applyConfig(config: HeadTrackingConfig, notifyPersistence: Boolean = false) {
        val clean = config.clamped()
        synchronized(stateLock) {
            val prevEnabled = _state.value.config.enabled
            _state.update { cur ->
                val nextStatus = when {
                    !clean.enabled -> HeadTrackingStatus.OFF
                    cur.status == HeadTrackingStatus.CALIBRATING -> HeadTrackingStatus.CALIBRATING
                    cur.status == HeadTrackingStatus.PAUSED -> HeadTrackingStatus.PAUSED
                    else -> HeadTrackingStatus.ACTIVE
                }
                cur.copy(
                    status = nextStatus,
                    config = clean,
                    dwellProgress = if (clean.enabled) cur.dwellProgress else 0f
                )
            }
            if (clean.enabled != prevEnabled) {
                if (clean.enabled) {
                    resetTransientDetectors()
                    sink.recenterCursor()
                    sink.setHeadTrackingState(true, 0f, "Head & Gaze Active")
                } else {
                    resetTransientDetectors()
                    sink.setHeadTrackingState(false, 0f, "Head & Gaze Standby")
                }
            }
        }
        if (notifyPersistence) {
            onConfigChanged(clean)
        }
    }

    fun updateEnvironmentReadiness(
        cameraPermissionGranted: Boolean? = null,
        accessibilityServiceEnabled: Boolean? = null
    ) {
        _state.update { cur ->
            cur.copy(
                cameraPermissionGranted = cameraPermissionGranted ?: cur.cameraPermissionGranted,
                accessibilityServiceEnabled = accessibilityServiceEnabled ?: cur.accessibilityServiceEnabled
            )
        }
    }

    fun setEnabled(enabled: Boolean, recenter: Boolean = true) {
        val updatedConfig: HeadTrackingConfig
        synchronized(stateLock) {
            resetTransientDetectors()
            updatedConfig = _state.value.config.copy(enabled = enabled).clamped()
            if (enabled) {
                if (recenter) sink.recenterCursor()
                sink.setHeadTrackingState(true, 0f, "Head & Gaze Active")
                _state.update {
                    it.copy(
                        status = HeadTrackingStatus.ACTIVE,
                        config = updatedConfig,
                        dwellProgress = 0f,
                        normalizedCursorX = 0.5f,
                        normalizedCursorY = 0.5f,
                        lastActionLabel = "Head Control Active"
                    )
                }
            } else {
                sink.setHeadTrackingState(false, 0f, "Head & Gaze Off")
                _state.update {
                    it.copy(
                        status = HeadTrackingStatus.OFF,
                        config = updatedConfig,
                        dwellProgress = 0f,
                        faceDetected = false,
                        lastActionLabel = "Standby"
                    )
                }
            }
        }
        onConfigChanged(updatedConfig)
    }

    fun startCalibration(enableAfterCalibration: Boolean = true) {
        val updatedConfig: HeadTrackingConfig
        synchronized(stateLock) {
            resetTransientDetectors()
            calibrationSamples.clear()
            updatedConfig = if (enableAfterCalibration) {
                _state.value.config.copy(enabled = true).clamped()
            } else {
                _state.value.config
            }
            sink.recenterCursor()
            sink.setHeadTrackingState(updatedConfig.enabled, 0f, "Hold center gaze…")
            _state.update {
                it.copy(
                    status = HeadTrackingStatus.CALIBRATING,
                    calibrationProgress = 0f,
                    calibrationSamplesCollected = 0,
                    dwellProgress = 0f,
                    normalizedCursorX = 0.5f,
                    normalizedCursorY = 0.5f,
                    config = updatedConfig,
                    lastActionLabel = "Look at screen center to calibrate"
                )
            }
        }
        if (enableAfterCalibration) {
            onConfigChanged(updatedConfig)
        }
    }

    fun resetCalibration() {
        val updatedConfig: HeadTrackingConfig
        synchronized(stateLock) {
            calibrationSamples.clear()
            resetTransientDetectors()
            updatedConfig = _state.value.config.copy(
                calibratedCenterYawDeg = 0f,
                calibratedCenterPitchDeg = 0f,
                calibratedGazeOffsetX = 0f,
                calibratedGazeOffsetY = 0f
            )
            sink.recenterCursor()
            _state.update {
                it.copy(
                    config = updatedConfig,
                    calibrationProgress = 0f,
                    calibrationSamplesCollected = 0,
                    status = if (updatedConfig.enabled) HeadTrackingStatus.ACTIVE else HeadTrackingStatus.OFF,
                    lastActionLabel = "Center calibration reset"
                )
            }
        }
        onConfigChanged(updatedConfig)
    }

    fun resumeFromPause() {
        synchronized(stateLock) {
            resetTransientDetectors()
            if (!_state.value.config.enabled) return
            sink.setHeadTrackingState(true, 0f, "Resumed")
            _state.update {
                it.copy(
                    status = HeadTrackingStatus.ACTIVE,
                    dwellProgress = 0f,
                    lastActionLabel = "Head Tracking Resumed"
                )
            }
        }
    }

    /**
     * Notifies the controller that a camera frame had no visible face.
     */
    fun onNoFaceFrame(timestampMs: Long = System.currentTimeMillis()) {
        synchronized(stateLock) {
            val cur = _state.value
            if (!cur.config.enabled && cur.status != HeadTrackingStatus.CALIBRATING) return
            if (lastNoFaceCheckMs == 0L) {
                lastNoFaceCheckMs = timestampMs
            }
            dwellAccumulatedMs = (dwellAccumulatedMs - 80f).coerceAtLeast(0f)
            bothEyesClosedStartMs = -1L
            leftWinkStartMs = -1L
            edgeScrollHeldMs = 0L

            val lostLong = (timestampMs - lastNoFaceCheckMs) >= NO_FACE_GRACE_MS
            val nextStatus = when {
                cur.status == HeadTrackingStatus.CALIBRATING -> HeadTrackingStatus.CALIBRATING
                cur.status == HeadTrackingStatus.PAUSED -> HeadTrackingStatus.PAUSED
                lostLong -> HeadTrackingStatus.NO_FACE
                else -> cur.status
            }
            if (lostLong) {
                sink.setHeadTrackingState(true, 0f, "Looking for face…")
            } else {
                sink.setHeadTrackingState(true, 0f, null)
            }
            _state.update {
                it.copy(
                    status = nextStatus,
                    faceDetected = false,
                    dwellProgress = 0f,
                    framesAnalyzed = it.framesAnalyzed + 1L,
                    lastActionLabel = if (lostLong) "Align face inside front camera" else it.lastActionLabel
                )
            }
        }
    }

    /**
     * Processes a detected [HeadPoseSample], updating cursor position, dwell-to-click progress,
     * blink/wink triggers, calibration progress, and edge scroll.
     */
    fun processPoseSample(sample: HeadPoseSample): HeadTrackingState {
        var configToPersist: HeadTrackingConfig? = null

        val resultState = synchronized(stateLock) {
            val cur = _state.value
            val cfg = cur.config
            if (!cfg.enabled && cur.status != HeadTrackingStatus.CALIBRATING) {
                return@synchronized cur
            }

            val nowMs = sample.timestampMs
            lastNoFaceCheckMs = nowMs
            val dtMs = if (lastSampleTimestampMs > 0L && nowMs > lastSampleTimestampMs) {
                (nowMs - lastSampleTimestampMs).toFloat().coerceIn(8f, 120f)
            } else {
                33f
            }
            lastSampleTimestampMs = nowMs
            val instantFps = (1000f / dtMs.coerceAtLeast(16f)).coerceIn(1f, 60f)

            // Calibration mode: collect neutral samples
            if (cur.status == HeadTrackingStatus.CALIBRATING) {
                calibrationSamples.add(sample)
                val collected = calibrationSamples.size
                val progress = (collected.toFloat() / CALIBRATION_SAMPLE_COUNT).coerceIn(0f, 1f)
                if (collected >= CALIBRATION_SAMPLE_COUNT) {
                    val avgYaw = calibrationSamples.map { it.yawDeg }.average().toFloat()
                    val avgPitch = calibrationSamples.map { it.pitchDeg }.average().toFloat()
                    val avgGazeX = calibrationSamples.map { it.gazeOffsetX }.average().toFloat()
                    val avgGazeY = calibrationSamples.map { it.gazeOffsetY }.average().toFloat()
                    val calibratedCfg = cfg.copy(
                        calibratedCenterYawDeg = avgYaw,
                        calibratedCenterPitchDeg = avgPitch,
                        calibratedGazeOffsetX = avgGazeX,
                        calibratedGazeOffsetY = avgGazeY
                    )
                    configToPersist = calibratedCfg
                    calibrationSamples.clear()
                    resetTransientDetectors()
                    smoothedYaw = 0f
                    smoothedPitch = 0f
                    sink.recenterCursor()
                    sink.setHeadTrackingState(true, 0f, "Center calibrated")
                    val next = cur.copy(
                        status = HeadTrackingStatus.ACTIVE,
                        faceDetected = true,
                        latestPose = sample,
                        smoothedYawDeg = 0f,
                        smoothedPitchDeg = 0f,
                        normalizedCursorX = 0.5f,
                        normalizedCursorY = 0.5f,
                        dwellProgress = 0f,
                        calibrationProgress = 1f,
                        calibrationSamplesCollected = CALIBRATION_SAMPLE_COUNT,
                        fps = instantFps,
                        framesAnalyzed = cur.framesAnalyzed + 1L,
                        detectorBackend = sample.detectorSource,
                        config = calibratedCfg,
                        lastActionLabel = "Center calibrated (yaw=${"%.1f".format(avgYaw)}°, pitch=${"%.1f".format(avgPitch)}°)"
                    )
                    _state.value = next
                    return@synchronized next
                } else {
                    val next = cur.copy(
                        faceDetected = true,
                        latestPose = sample,
                        calibrationProgress = progress,
                        calibrationSamplesCollected = collected,
                        fps = instantFps,
                        framesAnalyzed = cur.framesAnalyzed + 1L,
                        detectorBackend = sample.detectorSource,
                        lastActionLabel = "Hold still… $collected/$CALIBRATION_SAMPLE_COUNT"
                    )
                    _state.value = next
                    return@synchronized next
                }
            }

            // Sustained both-eyes-closed pause/resume gesture safety switch
            val bothEyesKnown = sample.leftEyeOpenProb >= 0f && sample.rightEyeOpenProb >= 0f
            val bothEyesClosed = bothEyesKnown &&
                sample.leftEyeOpenProb <= EYE_CLOSED_THRESHOLD &&
                sample.rightEyeOpenProb <= EYE_CLOSED_THRESHOLD

            var firedGesture: GazeTriggerGesture? = null
            var firedLabel: String? = null
            var nextStatus = if (cur.status == HeadTrackingStatus.PAUSED) {
                HeadTrackingStatus.PAUSED
            } else {
                HeadTrackingStatus.ACTIVE
            }

            if (bothEyesClosed) {
                if (bothEyesClosedStartMs < 0L) {
                    bothEyesClosedStartMs = nowMs
                    pauseToggledForClosure = false
                }
                val closedDuration = nowMs - bothEyesClosedStartMs
                if (cfg.eyesClosedPauseEnabled && !pauseToggledForClosure && closedDuration >= EYES_CLOSED_PAUSE_MS) {
                    pauseToggledForClosure = true
                    nextStatus = if (nextStatus == HeadTrackingStatus.PAUSED) {
                        HeadTrackingStatus.ACTIVE
                    } else {
                        HeadTrackingStatus.PAUSED
                    }
                    dwellAccumulatedMs = 0f
                    dwellAnchorX = null
                    dwellAnchorY = null
                    firedGesture = GazeTriggerGesture.EYES_CLOSED_PAUSE
                    firedLabel = if (nextStatus == HeadTrackingStatus.PAUSED) {
                        "Head Tracking Paused (Hold eyes closed 1.4s to resume)"
                    } else {
                        "Head Tracking Resumed"
                    }
                    sink.setHeadTrackingState(
                        active = nextStatus == HeadTrackingStatus.ACTIVE,
                        dwellProgress = 0f,
                        statusLabel = firedLabel
                    )
                }
            } else {
                // Eyes opened: check if intentional bilateral blink-to-click
                if (bothEyesClosedStartMs >= 0L && !pauseToggledForClosure && nextStatus == HeadTrackingStatus.ACTIVE && cfg.blinkClickEnabled) {
                    val blinkDuration = nowMs - bothEyesClosedStartMs
                    if (blinkDuration in BLINK_MIN_MS..BLINK_MAX_MS && (nowMs - lastBlinkTapMs) >= BLINK_COOLDOWN_MS) {
                        lastBlinkTapMs = nowMs
                        dwellAccumulatedMs = 0f
                        dwellCooldownUntilMs = nowMs + DWELL_COOLDOWN_MS
                        sink.dispatchAction(ControllerMappedAction.MOUSE_LEFT_CLICK, "Blink Click")
                        firedGesture = GazeTriggerGesture.BLINK_CLICK
                        firedLabel = "Blink Click"
                    }
                }
                bothEyesClosedStartMs = -1L
                pauseToggledForClosure = false
            }

            if (nextStatus == HeadTrackingStatus.PAUSED) {
                val next = cur.copy(
                    status = HeadTrackingStatus.PAUSED,
                    faceDetected = true,
                    latestPose = sample,
                    dwellProgress = 0f,
                    fps = instantFps,
                    framesAnalyzed = cur.framesAnalyzed + 1L,
                    triggersFired = cur.triggersFired + if (firedGesture != null) 1L else 0L,
                    lastGesture = firedGesture ?: cur.lastGesture,
                    lastActionLabel = firedLabel ?: "Paused — close eyes 1.4s or tap Resume",
                    detectorBackend = sample.detectorSource
                )
                _state.value = next
                return@synchronized next
            }

            // Left-eye wink -> Global Back (right eye stays clearly open)
            if (cfg.winkBackEnabled && bothEyesKnown && !bothEyesClosed) {
                val isLeftWink = sample.leftEyeOpenProb <= EYE_CLOSED_THRESHOLD &&
                    sample.rightEyeOpenProb >= EYE_OPEN_THRESHOLD
                if (isLeftWink) {
                    if (leftWinkStartMs < 0L) leftWinkStartMs = nowMs
                } else {
                    if (leftWinkStartMs >= 0L) {
                        val winkDur = nowMs - leftWinkStartMs
                        if (winkDur in WINK_MIN_MS..WINK_MAX_MS && (nowMs - lastWinkBackMs) >= WINK_COOLDOWN_MS) {
                            lastWinkBackMs = nowMs
                            dwellAccumulatedMs = 0f
                            sink.dispatchAction(ControllerMappedAction.BACK, "Wink Back")
                            firedGesture = GazeTriggerGesture.WINK_BACK
                            firedLabel = "Wink -> Back"
                        }
                    }
                    leftWinkStartMs = -1L
                }
            } else {
                leftWinkStartMs = -1L
            }

            // Optional Smile -> Sarah Voice Mic
            if (cfg.smileVoiceEnabled && sample.smileProb >= SMILE_TRIGGER_THRESHOLD &&
                (nowMs - lastSmileVoiceMs) >= SMILE_COOLDOWN_MS
            ) {
                lastSmileVoiceMs = nowMs
                sink.dispatchAction(ControllerMappedAction.SARAH_VOICE_TALK, "Smile -> Sarah Mic")
                firedGesture = GazeTriggerGesture.SMILE_VOICE
                firedLabel = "Smile -> Sarah Mic"
            }

            // Compute calibrated pose + subtle eye gaze blend
            val signX = if (cfg.invertX) -1f else 1f
            val signY = if (cfg.invertY) -1f else 1f
            val gazeDegX = (sample.gazeOffsetX - cfg.calibratedGazeOffsetX) * 6.5f
            val gazeDegY = (sample.gazeOffsetY - cfg.calibratedGazeOffsetY) * 5.0f

            val rawDeltaYaw = ((sample.yawDeg - cfg.calibratedCenterYawDeg) + gazeDegX * 0.25f) * signX
            val rawDeltaPitch = ((sample.pitchDeg - cfg.calibratedCenterPitchDeg) + gazeDegY * 0.25f) * signY

            val alpha = cfg.smoothingAlpha.coerceIn(0.10f, 0.75f)
            smoothedYaw = smoothedYaw + alpha * (rawDeltaYaw - smoothedYaw)
            smoothedPitch = smoothedPitch + alpha * (rawDeltaPitch - smoothedPitch)

            // Apply angular deadzone + precision power curve
            val effYaw = applyAngularDeadzone(smoothedYaw, cfg.deadzoneDeg)
            val effPitch = applyAngularDeadzone(smoothedPitch, cfg.deadzoneDeg)

            val (screenW, screenH) = sink.screenSizePx()
            val normScaleX = (screenW / 1080f).coerceIn(0.65f, 1.8f)
            val normScaleY = (screenH / 2400f).coerceIn(0.65f, 1.8f)

            // Note: Pitch > 0 = looking UP -> screen Y moves UP (negative dy)
            val speedFactor = 0.042f * dtMs.coerceIn(8f, 45f)
            val dx = shapedVelocity(effYaw) * cfg.sensitivityX * speedFactor * normScaleX
            val dy = -shapedVelocity(effPitch) * cfg.sensitivityY * speedFactor * normScaleY

            // Update cursor position first with previous dwell fraction, then evaluate dwell stability
            val (curX, curY) = sink.updateCursor(
                dx = dx,
                dy = dy,
                dtMs = dtMs.coerceIn(8f, 45f),
                dwellProgress = cur.dwellProgress,
                statusLabel = firedLabel ?: cur.lastActionLabel
            )

            // Dwell-to-Click state machine
            var nextDwellProgress = 0f
            if (cfg.dwellClickEnabled && !bothEyesClosed) {
                val ax = dwellAnchorX
                val ay = dwellAnchorY
                if (nowMs < dwellCooldownUntilMs) {
                    dwellAnchorX = curX
                    dwellAnchorY = curY
                    dwellAccumulatedMs = 0f
                    nextDwellProgress = 0f
                } else if (ax == null || ay == null || hypot(curX - ax, curY - ay) > cfg.dwellRadiusPx) {
                    dwellAnchorX = curX
                    dwellAnchorY = curY
                    dwellAccumulatedMs = 0f
                    nextDwellProgress = 0f
                } else {
                    dwellAccumulatedMs += dtMs
                    nextDwellProgress = (dwellAccumulatedMs / cfg.dwellTimeMs.toFloat()).coerceIn(0f, 1f)
                    if (nextDwellProgress >= 1f) {
                        dwellAccumulatedMs = 0f
                        dwellCooldownUntilMs = nowMs + DWELL_COOLDOWN_MS
                        dwellAnchorX = curX
                        dwellAnchorY = curY
                        nextDwellProgress = 0f
                        sink.dispatchAction(
                            ControllerMappedAction.MOUSE_LEFT_CLICK,
                            "Dwell Tap (${curX.toInt()}, ${curY.toInt()})"
                        )
                        firedGesture = GazeTriggerGesture.DWELL_TAP
                        firedLabel = "Dwell Tap (${curX.toInt()}, ${curY.toInt()})"
                    }
                }
            } else {
                dwellAccumulatedMs = 0f
                dwellAnchorX = curX
                dwellAnchorY = curY
                nextDwellProgress = 0f
            }

            sink.setHeadTrackingState(
                active = true,
                dwellProgress = nextDwellProgress,
                statusLabel = firedLabel
            )

            // Edge Tilt Scroll when cursor stays at top or bottom margin with sustained head pitch
            if (cfg.headTiltScrollEnabled && firedGesture == null) {
                val normY = (curY / screenH.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                val atTopEdge = normY <= 0.08f && effPitch > 4.5f
                val atBottomEdge = normY >= 0.92f && effPitch < -4.5f
                if (atTopEdge || atBottomEdge) {
                    edgeScrollHeldMs += dtMs.toLong()
                    if (edgeScrollHeldMs >= EDGE_SCROLL_HOLD_MS && (nowMs - lastEdgeScrollMs) >= EDGE_SCROLL_REPEAT_MS) {
                        lastEdgeScrollMs = nowMs
                        if (atTopEdge) {
                            sink.dispatchAction(ControllerMappedAction.SCROLL_UP, "Tilt Scroll Up")
                            firedGesture = GazeTriggerGesture.TILT_SCROLL_UP
                            firedLabel = "Tilt Scroll Up"
                        } else {
                            sink.dispatchAction(ControllerMappedAction.SCROLL_DOWN, "Tilt Scroll Down")
                            firedGesture = GazeTriggerGesture.TILT_SCROLL_DOWN
                            firedLabel = "Tilt Scroll Down"
                        }
                    }
                } else {
                    edgeScrollHeldMs = 0L
                }
            }

            val normX = (curX / screenW.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
            val normY = (curY / screenH.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)

            val updated = cur.copy(
                status = HeadTrackingStatus.ACTIVE,
                faceDetected = true,
                latestPose = sample,
                smoothedYawDeg = smoothedYaw,
                smoothedPitchDeg = smoothedPitch,
                normalizedCursorX = normX,
                normalizedCursorY = normY,
                dwellProgress = nextDwellProgress,
                fps = instantFps,
                framesAnalyzed = cur.framesAnalyzed + 1L,
                triggersFired = cur.triggersFired + if (firedGesture != null) 1L else 0L,
                lastGesture = firedGesture ?: cur.lastGesture,
                lastActionLabel = firedLabel ?: cur.lastActionLabel,
                detectorBackend = sample.detectorSource
            )
            _state.value = updated
            updated
        }

        configToPersist?.let { onConfigChanged(it) }
        return resultState
    }

    private fun applyAngularDeadzone(angleDeg: Float, deadzoneDeg: Float): Float {
        val dz = deadzoneDeg.coerceIn(0.5f, 8.0f)
        val mag = abs(angleDeg)
        if (mag <= dz) return 0f
        return angleDeg.sign * (mag - dz)
    }

    private fun shapedVelocity(effectiveDeg: Float): Float {
        if (effectiveDeg == 0f) return 0f
        val mag = abs(effectiveDeg).coerceIn(0f, 26f)
        // Smooth precision near center + comfortable sweep across screen edges
        val linear = mag * 2.1f
        val nonLinear = mag.pow(1.45f) * 0.95f
        return effectiveDeg.sign * (linear + nonLinear)
    }

    private fun resetTransientDetectors() {
        smoothedYaw = 0f
        smoothedPitch = 0f
        lastSampleTimestampMs = 0L
        dwellAnchorX = null
        dwellAnchorY = null
        dwellAccumulatedMs = 0f
        dwellCooldownUntilMs = 0L
        bothEyesClosedStartMs = -1L
        pauseToggledForClosure = false
        leftWinkStartMs = -1L
        edgeScrollHeldMs = 0L
        lastNoFaceCheckMs = 0L
    }

    companion object {
        const val CALIBRATION_SAMPLE_COUNT = 8
        private const val EYE_CLOSED_THRESHOLD = 0.28f
        private const val EYE_OPEN_THRESHOLD = 0.60f
        private const val SMILE_TRIGGER_THRESHOLD = 0.82f

        private const val BLINK_MIN_MS = 180L
        private const val BLINK_MAX_MS = 720L
        private const val BLINK_COOLDOWN_MS = 850L

        private const val WINK_MIN_MS = 210L
        private const val WINK_MAX_MS = 850L
        private const val WINK_COOLDOWN_MS = 1000L

        private const val SMILE_COOLDOWN_MS = 1800L
        private const val EYES_CLOSED_PAUSE_MS = 1400L
        private const val DWELL_COOLDOWN_MS = 950L
        private const val EDGE_SCROLL_HOLD_MS = 520L
        private const val EDGE_SCROLL_REPEAT_MS = 900L
        private const val NO_FACE_GRACE_MS = 1800L
    }
}
