package com.example.headtracking

enum class HeadTrackingStatus(val label: String) {
    OFF("Standby"),
    CALIBRATING("Calibrating Center"),
    ACTIVE("Tracking Active"),
    PAUSED("Paused (Eyes Rest)"),
    NO_FACE("Searching Face")
}

enum class GazeTriggerGesture(val label: String) {
    DWELL_TAP("Dwell Tap"),
    BLINK_CLICK("Blink Click"),
    WINK_BACK("Wink Back"),
    SMILE_VOICE("Smile -> Sarah Mic"),
    TILT_SCROLL_UP("Tilt Scroll Up"),
    TILT_SCROLL_DOWN("Tilt Scroll Down"),
    EYES_CLOSED_PAUSE("Eyes-Closed Toggle")
}

data class HeadTrackingConfig(
    val enabled: Boolean = false,
    val sensitivityX: Float = 1.45f,
    val sensitivityY: Float = 1.45f,
    val deadzoneDeg: Float = 2.6f,
    val smoothingAlpha: Float = 0.32f,
    val dwellClickEnabled: Boolean = true,
    val dwellTimeMs: Long = 1100L,
    val dwellRadiusPx: Float = 42f,
    val blinkClickEnabled: Boolean = true,
    val winkBackEnabled: Boolean = true,
    val smileVoiceEnabled: Boolean = false,
    val headTiltScrollEnabled: Boolean = true,
    val eyesClosedPauseEnabled: Boolean = true,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    val calibratedCenterYawDeg: Float = 0f,
    val calibratedCenterPitchDeg: Float = 0f,
    val calibratedGazeOffsetX: Float = 0f,
    val calibratedGazeOffsetY: Float = 0f
) {
    fun clamped(): HeadTrackingConfig = copy(
        sensitivityX = sensitivityX.coerceIn(0.5f, 3.0f),
        sensitivityY = sensitivityY.coerceIn(0.5f, 3.0f),
        deadzoneDeg = deadzoneDeg.coerceIn(0.5f, 8.0f),
        smoothingAlpha = smoothingAlpha.coerceIn(0.10f, 0.75f),
        dwellTimeMs = dwellTimeMs.coerceIn(450L, 2200L),
        dwellRadiusPx = dwellRadiusPx.coerceIn(20f, 90f)
    )
}

data class HeadPoseSample(
    val yawDeg: Float,
    val pitchDeg: Float,
    val rollDeg: Float = 0f,
    val gazeOffsetX: Float = 0f,
    val gazeOffsetY: Float = 0f,
    val leftEyeOpenProb: Float = 1f,
    val rightEyeOpenProb: Float = 1f,
    val smileProb: Float = 0f,
    val faceConfidence: Float = 1f,
    val faceBoundsNorm: List<Float> = emptyList(),
    val detectorSource: String = "ML Kit Face",
    val timestampMs: Long = System.currentTimeMillis()
)

data class HeadTrackingState(
    val status: HeadTrackingStatus = HeadTrackingStatus.OFF,
    val faceDetected: Boolean = false,
    val latestPose: HeadPoseSample? = null,
    val smoothedYawDeg: Float = 0f,
    val smoothedPitchDeg: Float = 0f,
    val normalizedCursorX: Float = 0.5f,
    val normalizedCursorY: Float = 0.5f,
    val dwellProgress: Float = 0f,
    val calibrationProgress: Float = 0f,
    val calibrationSamplesCollected: Int = 0,
    val fps: Float = 0f,
    val framesAnalyzed: Long = 0L,
    val triggersFired: Long = 0L,
    val lastActionLabel: String = "Standby",
    val lastGesture: GazeTriggerGesture? = null,
    val detectorBackend: String = "ML Kit FaceDetection",
    val cameraPermissionGranted: Boolean = false,
    val accessibilityServiceEnabled: Boolean = false,
    val config: HeadTrackingConfig = HeadTrackingConfig()
)
