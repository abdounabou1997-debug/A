package com.example.ai

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.sqrt

data class AcousticBargeInState(
    val isMonitoring: Boolean = false,
    val liveMicRmsDb: Float = -60f,
    val bargeInTriggeredCount: Int = 0
)

/**
 * Full-duplex Voice Activity Detection (VAD) monitor for automatic acoustic barge-in:
 * while Sarah is speaking via TTS, detects sustained user vocal onset via [AudioRecord]
 * and immediately invokes [onBargeInDetected] so speech pauses seamlessly and listening begins.
 */
class AcousticBargeInMonitor(
    private val context: Context,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default),
    private val energyThresholdDb: Float = -18f,
    private val requiredConsecutiveFrames: Int = 3
) {
    private val _state = MutableStateFlow(AcousticBargeInState())
    val state: StateFlow<AcousticBargeInState> = _state.asStateFlow()

    private var monitorJob: Job? = null
    private var consecutiveHotFrames: Int = 0

    fun evaluateEnergySample(rmsDb: Float, isSarahSpeaking: Boolean, onBargeIn: () -> Unit): Boolean {
        _state.value = _state.value.copy(liveMicRmsDb = rmsDb)
        if (!isSarahSpeaking) {
            consecutiveHotFrames = 0
            return false
        }
        if (rmsDb >= energyThresholdDb) {
            consecutiveHotFrames += 1
            if (consecutiveHotFrames >= requiredConsecutiveFrames) {
                consecutiveHotFrames = 0
                _state.value = _state.value.copy(
                    bargeInTriggeredCount = _state.value.bargeInTriggeredCount + 1
                )
                onBargeIn()
                return true
            }
        } else {
            consecutiveHotFrames = (consecutiveHotFrames - 1).coerceAtLeast(0)
        }
        return false
    }

    @SuppressLint("MissingPermission")
    fun startMonitoring(
        isSarahSpeakingProvider: () -> Boolean,
        onBargeInDetected: () -> Unit
    ) {
        if (monitorJob?.isActive == true) return
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return

        monitorJob = scope.launch(Dispatchers.IO) {
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return@launch

            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
            }.getOrNull() ?: return@launch

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder.release() }
                return@launch
            }

            try {
                recorder.startRecording()
                _state.value = _state.value.copy(isMonitoring = true)
                val buffer = ShortArray(minBuf / 2)
                while (isActive) {
                    if (!isSarahSpeakingProvider()) {
                        consecutiveHotFrames = 0
                        delay(120L)
                        continue
                    }
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        for (i in 0 until read) {
                            val norm = buffer[i] / 32768.0
                            sumSq += norm * norm
                        }
                        val rms = sqrt(sumSq / read).coerceAtLeast(1e-6)
                        val db = (20.0 * log10(rms)).toFloat()
                        val tripped = evaluateEnergySample(db, true) {
                            onBargeInDetected()
                        }
                        if (tripped) break
                    }
                    delay(45L)
                }
            } catch (_: Throwable) {
                // Gracefully exit if emulator/device audio mic closes
            } finally {
                _state.value = _state.value.copy(isMonitoring = false)
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }
        }
    }

    fun stopMonitoring() {
        monitorJob?.cancel()
        monitorJob = null
        consecutiveHotFrames = 0
        _state.value = _state.value.copy(isMonitoring = false)
    }
}
