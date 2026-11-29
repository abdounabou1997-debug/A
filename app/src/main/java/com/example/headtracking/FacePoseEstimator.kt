package com.example.headtracking

import android.graphics.Bitmap
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Extracts real-time head Euler angles (yaw/pitch/roll), eye landmarks, eye openness, and smile
 * probability from upright CameraX bitmaps.
 */
interface FacePoseEstimator {
    suspend fun estimatePose(bitmap: Bitmap, mirrorFrontCamera: Boolean = true): HeadPoseSample?
    fun close() = Unit
}

/**
 * On-device [FaceDetector] powered by Google ML Kit Face Detection.
 *
 * Gracefully marks itself unavailable when native ML Kit binaries are not loaded (e.g., headless JVM
 * test environments) so callers fail cleanly without crashing.
 */
class MlKitFacePoseEstimator(
    private val enableMlKit: Boolean = true
) : FacePoseEstimator {

    private val clientLock = Any()

    @Volatile
    private var mlKitUnavailable: Boolean = false

    @Volatile
    private var faceDetector: FaceDetector? = null

    private fun ensureClient(): FaceDetector? {
        if (!enableMlKit || mlKitUnavailable) return null
        faceDetector?.let { return it }
        return synchronized(clientLock) {
            if (mlKitUnavailable) return null
            faceDetector ?: runCatching {
                val options = FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                    .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                    .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                    .setMinFaceSize(0.18f)
                    .enableTracking()
                    .build()
                FaceDetection.getClient(options)
            }.onFailure { err ->
                if (err is UnsatisfiedLinkError || err is NoClassDefFoundError) {
                    mlKitUnavailable = true
                }
            }.getOrNull()?.also { faceDetector = it }
        }
    }

    override suspend fun estimatePose(
        bitmap: Bitmap,
        mirrorFrontCamera: Boolean
    ): HeadPoseSample? {
        if (bitmap.isRecycled || bitmap.width <= 16 || bitmap.height <= 16) return null
        val detector = ensureClient() ?: return null
        val inputImage = runCatching { InputImage.fromBitmap(bitmap, 0) }.getOrNull() ?: return null

        val faces = runCatching { detector.process(inputImage).awaitSafe() }
            .onFailure { err ->
                if (err is UnsatisfiedLinkError || err is NoClassDefFoundError) {
                    mlKitUnavailable = true
                }
            }
            .getOrNull()
            .orEmpty()

        val primary = faces.maxByOrNull { face ->
            face.boundingBox.width().coerceAtLeast(1) * face.boundingBox.height().coerceAtLeast(1)
        } ?: return null

        return extractSampleFromFace(
            face = primary,
            frameWidth = bitmap.width,
            frameHeight = bitmap.height,
            mirrorFrontCamera = mirrorFrontCamera
        )
    }

    override fun close() {
        synchronized(clientLock) {
            runCatching { faceDetector?.close() }
            faceDetector = null
        }
    }

    private suspend fun <T> Task<T>.awaitSafe(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { err ->
            if (cont.isActive) cont.resumeWith(Result.failure(err))
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }

    companion object {
        internal fun extractSampleFromFace(
            face: Face,
            frameWidth: Int,
            frameHeight: Int,
            mirrorFrontCamera: Boolean
        ): HeadPoseSample {
            val w = frameWidth.coerceAtLeast(1).toFloat()
            val h = frameHeight.coerceAtLeast(1).toFloat()
            val rect = face.boundingBox
            val left = (rect.left / w).coerceIn(0f, 0.96f)
            val top = (rect.top / h).coerceIn(0f, 0.96f)
            val right = (rect.right / w).coerceIn(left + 0.04f, 1f)
            val bottom = (rect.bottom / h).coerceIn(top + 0.04f, 1f)

            // Front-camera preview mirrors horizontally; turning user's head right moves screen cursor right.
            val rawYaw = if (mirrorFrontCamera) -face.headEulerAngleY else face.headEulerAngleY
            val rawPitch = face.headEulerAngleX
            val rawRoll = face.headEulerAngleZ

            // Estimate subtle gaze alignment offset from eye + nose landmark centroid inside face box.
            val boxW = rect.width().coerceAtLeast(1).toFloat()
            val boxH = rect.height().coerceAtLeast(1).toFloat()
            val boxCenterX = rect.centerX().toFloat()
            val boxCenterY = rect.centerY().toFloat()

            val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
            val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
            val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position

            val eyeAnchorX = when {
                leftEye != null && rightEye != null -> (leftEye.x + rightEye.x) * 0.5f
                nose != null -> nose.x
                else -> boxCenterX
            }
            val eyeAnchorY = when {
                leftEye != null && rightEye != null -> (leftEye.y + rightEye.y) * 0.5f
                else -> boxCenterY - boxH * 0.14f
            }

            val rawGazeOffsetX = (((eyeAnchorX - boxCenterX) / (boxW * 0.35f)) *
                if (mirrorFrontCamera) -1f else 1f).coerceIn(-1f, 1f)
            // Expected upper-third eye anchor baseline (-0.16 * boxH)
            val expectedEyeY = boxCenterY - boxH * 0.16f
            val rawGazeOffsetY = ((expectedEyeY - eyeAnchorY) / (boxH * 0.25f)).coerceIn(-1f, 1f)

            val rawLeftOpen = face.leftEyeOpenProbability ?: -1f
            val rawRightOpen = face.rightEyeOpenProbability ?: -1f
            // On mirrored front camera, ML Kit's anatomical LEFT_EYE/RIGHT_EYE corresponds to user's eye.
            val leftOpen = if (mirrorFrontCamera) rawRightOpen else rawLeftOpen
            val rightOpen = if (mirrorFrontCamera) rawLeftOpen else rawRightOpen

            return HeadPoseSample(
                yawDeg = rawYaw,
                pitchDeg = rawPitch,
                rollDeg = rawRoll,
                gazeOffsetX = rawGazeOffsetX,
                gazeOffsetY = rawGazeOffsetY,
                leftEyeOpenProb = leftOpen,
                rightEyeOpenProb = rightOpen,
                smileProb = (face.smilingProbability ?: 0f).coerceIn(0f, 1f),
                faceConfidence = 0.94f,
                faceBoundsNorm = listOf(left, top, right, bottom),
                detectorSource = "ML Kit FaceDetection",
                timestampMs = System.currentTimeMillis()
            )
        }
    }
}
