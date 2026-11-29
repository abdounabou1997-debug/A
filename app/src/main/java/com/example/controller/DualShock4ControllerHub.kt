package com.example.controller

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Unified DualShock 4 Hardware Bridge, Predictive Cursor Driver & Battery Telemetry Hub.
 *
 * Bridges:
 * - Physical DualShock 4 Bluetooth / USB HID controllers via [InputManager] & [BluetoothManager]
 * - In-app [KeyEvent] / [MotionEvent] streams (from [MainActivity]) and system-wide key streams
 *   (from [SarahControllerAccessibilityService])
 * - Quantum-Kalman predictive cursor coordinate synthesis
 * - Customizable haptic feedback bursts
 * - Low-battery notifications (`<= 20%` by default)
 * - Direct DS4 -> Sarah AI voice activation events
 */
class DualShock4ControllerHub(
    context: Context
) {
    private val appContext = context.applicationContext
    private val inputManager = appContext.getSystemService(Context.INPUT_SERVICE) as? InputManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val cursorEngine = QuantumPredictiveCursorEngine()
    val hapticsEngine = DualShock4HapticsEngine(appContext)

    private val _activeProfile = MutableStateFlow(
        ControllerProfile.defaultPresets("local_offline_user").first()
    )
    val activeProfile: StateFlow<ControllerProfile> = _activeProfile.asStateFlow()

    private val _state = MutableStateFlow(DualShock4StateSnapshot())
    val state: StateFlow<DualShock4StateSnapshot> = _state.asStateFlow()

    private val _gestureEvents = MutableSharedFlow<ControllerDispatchedGesture>(extraBufferCapacity = 32)
    val gestureEvents: SharedFlow<ControllerDispatchedGesture> = _gestureEvents.asSharedFlow()

    private val _sarahVoiceEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val sarahVoiceEvents: SharedFlow<String> = _sarahVoiceEvents.asSharedFlow()

    @Volatile
    private var activeInputDeviceId: Int? = null

    @Volatile
    private var lowBatteryAlertSentForSession: Boolean = false

    @Volatile
    private var lastMotionNs: Long = 0L

    @Volatile
    private var heldLeftStickX: Float = 0f

    @Volatile
    private var heldLeftStickY: Float = 0f

    @Volatile
    private var heldRightStickX: Float = 0f

    @Volatile
    private var heldRightStickY: Float = 0f

    @Volatile
    private var l2TriggerPressed: Boolean = false

    @Volatile
    private var r2TriggerPressed: Boolean = false

    @Volatile
    private var lastRightStickScrollMs: Long = 0L

    @Volatile
    private var leftClickHoldPending: Boolean = false

    private var monitorJob: Job? = null
    private var analogTickJob: Job? = null
    private var holdDragPendingJob: Job? = null

    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) {
            refreshHardwareStatus()
        }

        override fun onInputDeviceRemoved(deviceId: Int) {
            if (activeInputDeviceId == deviceId) {
                activeInputDeviceId = null
                lowBatteryAlertSentForSession = false
            }
            refreshHardwareStatus()
        }

        override fun onInputDeviceChanged(deviceId: Int) {
            refreshHardwareStatus()
        }
    }

    init {
        setActiveInstance(this)
        refreshHardwareSpecs()
        refreshHardwareStatus()
    }

    fun startMonitoring() {
        inputManager?.registerInputDeviceListener(deviceListener, null)
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            while (isActive) {
                refreshHardwareStatus()
                val pollIntervalMs = if (_state.value.connected) 5000L else 12000L
                delay(pollIntervalMs)
            }
        }
    }

    fun stopMonitoring() {
        runCatching { inputManager?.unregisterInputDeviceListener(deviceListener) }
        monitorJob?.cancel()
        monitorJob = null
        analogTickJob?.cancel()
        analogTickJob = null
        holdDragPendingJob?.cancel()
        holdDragPendingJob = null
        leftClickHoldPending = false
    }

    fun recenterCursor(widthPx: Int? = null, heightPx: Int? = null) {
        if (widthPx != null && heightPx != null && widthPx > 100 && heightPx > 100) {
            cursorEngine.setScreenBounds(widthPx, heightPx)
            _state.update { cur ->
                cur.copy(
                    deviceSpecs = cur.deviceSpecs.copy(
                        screenWidthPx = widthPx,
                        screenHeightPx = heightPx
                    )
                )
            }
        }
        cursorEngine.resetCenter()
        val (cx, cy) = cursorEngine.currentPosition()
        _state.update {
            it.copy(
                cursorX = cx,
                cursorY = cy,
                predictedX = cx,
                predictedY = cy,
                velocityX = 0f,
                velocityY = 0f
            )
        }
    }

    fun updateProfile(profile: ControllerProfile) {
        _activeProfile.value = profile
        val specs = _state.value.deviceSpecs
        val (effectiveHz, thermalGuard) = QuantumPredictiveCursorEngine.resolveGovernorPolling(
            profile.pollingCapHz,
            specs
        )
        _state.update {
            it.copy(
                effectivePollingHz = effectiveHz,
                thermalGovernorActive = thermalGuard
            )
        }
    }

    fun setOfflineMode(offline: Boolean) {
        _state.update {
            it.copy(
                isOfflineMode = offline,
                cloudSyncNote = if (offline) "Offline Travel Mode (Room)" else "Cloud Sync Ready"
            )
        }
    }

    fun setCloudSyncStatus(isSyncing: Boolean, note: String) {
        _state.update {
            it.copy(isSyncingCloud = isSyncing, cloudSyncNote = note)
        }
    }

    fun setOverlayVisible(visible: Boolean) {
        _state.update { it.copy(overlayVisible = visible) }
    }

    fun setCursorEnabled(enabled: Boolean) {
        _state.update { it.copy(cursorEnabled = enabled) }
    }

    fun setAccessibilityEnabled(enabled: Boolean) {
        _state.update { it.copy(accessibilityEnabled = enabled) }
    }

    fun setLowBatteryThreshold(thresholdPct: Int) {
        val clamped = thresholdPct.coerceIn(5, 50)
        _state.update { cur ->
            cur.copy(
                lowBatteryThresholdPct = clamped,
                lowBatteryAlert = cur.connected && cur.controllerBatteryPct <= clamped && !cur.isBatteryCharging
            )
        }
    }

    fun refreshHardwareSpecs(): ControllerDeviceSpecs {
        val specs = ControllerHardwareProfiler.inspectDeviceSpecs(appContext)
        cursorEngine.setScreenBounds(specs.screenWidthPx, specs.screenHeightPx)
        val (effectiveHz, thermalGuard) = QuantumPredictiveCursorEngine.resolveGovernorPolling(
            _activeProfile.value.pollingCapHz,
            specs
        )
        _state.update {
            it.copy(
                deviceSpecs = specs,
                effectivePollingHz = effectiveHz,
                thermalGovernorActive = thermalGuard
            )
        }
        return specs
    }

    fun autoTuneForCurrentDevice(): ControllerProfile {
        val specs = refreshHardwareSpecs()
        val tuned = ControllerHardwareProfiler.applyAutoTunedSettings(_activeProfile.value, specs)
        updateProfile(tuned)
        hapticsEngine.trigger(tuned.hapticPreset, ControllerHapticEvent.PROFILE_SWITCH, activeInputDeviceId)
        _state.update {
            it.copy(
                lastDispatchedAction = "Sarah Auto-Tuned: ${tuned.pollingCapHz}Hz • ${tuned.predictionHorizonMs.toInt()}ms"
            )
        }
        return tuned
    }

    fun refreshHardwareStatus() {
        val btGranted = hasBluetoothConnectPermission()
        var foundDevice: InputDevice? = null

        val ids = inputManager?.inputDeviceIds ?: IntArray(0)
        for (id in ids) {
            val dev = inputManager?.getInputDevice(id) ?: continue
            if (isSonyDualShockDevice(dev)) {
                foundDevice = dev
                break
            }
        }

        if (foundDevice != null) {
            activeInputDeviceId = foundDevice.id
            val batteryPct = readInputDeviceBatteryPct(foundDevice) ?: readBluetoothBatteryPct() ?: _state.value.controllerBatteryPct
            val charging = isInputDeviceCharging(foundDevice)
            val threshold = _state.value.lowBatteryThresholdPct
            val lowAlert = batteryPct <= threshold && !charging

            _state.update { cur ->
                cur.copy(
                    connected = true,
                    connectionTransport = if (foundDevice.isExternalCompat()) "Bluetooth / HID Connected" else "USB-C OTG HID",
                    deviceName = foundDevice.name.ifBlank { "DualShock 4 Wireless Controller" },
                    vendorId = foundDevice.vendorId,
                    productId = foundDevice.productId,
                    controllerBatteryPct = batteryPct,
                    isBatteryCharging = charging,
                    lowBatteryAlert = lowAlert,
                    bluetoothPermissionGranted = btGranted
                )
            }
            maybeTriggerLowBatteryNotification(batteryPct, charging)
            return
        }

        // Check paired Bluetooth controller even before HID frames arrive
        val pairedDs4Name = findPairedBluetoothDualShockName()
        val btBattery = readBluetoothBatteryPct()
        val connectedViaBt = pairedDs4Name != null && btBattery != null && btBattery in 1..100
        _state.update { cur ->
            cur.copy(
                connected = connectedViaBt,
                connectionTransport = when {
                    connectedViaBt -> "Bluetooth LE / Classic Link"
                    pairedDs4Name != null -> "Paired Standby ($pairedDs4Name)"
                    else -> "Standby • Touchpad & HID Ready"
                },
                deviceName = pairedDs4Name ?: "DualShock 4 Wireless Controller",
                controllerBatteryPct = btBattery ?: cur.controllerBatteryPct,
                lowBatteryAlert = connectedViaBt && (btBattery ?: 100) <= cur.lowBatteryThresholdPct,
                bluetoothPermissionGranted = btGranted
            )
        }
        if (connectedViaBt && btBattery != null) {
            maybeTriggerLowBatteryNotification(btBattery, isCharging = false)
        }
    }

    /**
     * Processes physical DualShock 4 [MotionEvent] analog sticks, touchpad pointer moves, and triggers.
     * Supports both in-app [MainActivity] and system-wide [SarahControllerAccessibilityService] (API 34+).
     */
    fun handleMotionEvent(event: MotionEvent): Boolean {
        val src = event.source
        if ((src and InputDevice.SOURCE_TOUCHSCREEN) != 0 &&
            (src and InputDevice.SOURCE_GAMEPAD) == 0 &&
            (src and InputDevice.SOURCE_JOYSTICK) == 0
        ) {
            return false
        }
        val dev = event.device
        if (dev != null && !isSonyDualShockDevice(dev) &&
            (src and InputDevice.SOURCE_GAMEPAD) == 0 &&
            (src and InputDevice.SOURCE_JOYSTICK) == 0 &&
            (src and InputDevice.SOURCE_TOUCHPAD) == 0 &&
            (src and InputDevice.SOURCE_MOUSE) == 0
        ) {
            return false
        }
        if (dev != null) {
            activeInputDeviceId = dev.id
            if (!_state.value.connected) {
                _state.update {
                    it.copy(
                        connected = true,
                        deviceName = dev.name.ifBlank { "DualShock 4 Wireless Controller" },
                        vendorId = dev.vendorId,
                        productId = dev.productId
                    )
                }
            }
        }

        val nowNs = System.nanoTime()
        val dtMs = if (lastMotionNs == 0L) 16f else ((nowNs - lastMotionNs) / 1_000_000f).coerceIn(4f, 45f)
        lastMotionNs = nowNs

        val profile = _activeProfile.value
        val specs = _state.value.deviceSpecs

        // Touchpad / relative pointer motion
        val isTouchpadSource = (src and InputDevice.SOURCE_TOUCHPAD) != 0 ||
            (src and InputDevice.SOURCE_MOUSE) != 0

        if (isTouchpadSource &&
            (event.actionMasked == MotionEvent.ACTION_MOVE || event.actionMasked == MotionEvent.ACTION_HOVER_MOVE) &&
            event.historySize > 0
        ) {
            val dx = event.x - event.getHistoricalX(0)
            val dy = event.y - event.getHistoricalY(0)
            if (_state.value.cursorEnabled) {
                val sample = cursorEngine.stepTouchpadDelta(dx, dy, dtMs, profile, specs)
                publishCursorSample(sample)
                emitTouchMoveIfDragging(sample)
            }
            return true
        }

        val stickX = event.getAxisValue(MotionEvent.AXIS_X)
        val stickY = event.getAxisValue(MotionEvent.AXIS_Y)
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val rightStickX = event.getAxisValue(MotionEvent.AXIS_Z)
        val rightStickY = event.getAxisValue(MotionEvent.AXIS_RZ)
        val l2Trigger = maxOf(
            event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_BRAKE)
        )
        val r2Trigger = maxOf(
            event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_GAS)
        )

        // Blend left stick and HAT D-Pad axes when left stick is centered
        val effectiveAxisX = if (abs(stickX) > profile.deadzone) stickX else hatX * 0.65f
        val effectiveAxisY = if (abs(stickY) > profile.deadzone) stickY else hatY * 0.65f

        var handled = false
        val stickActive = abs(effectiveAxisX) > profile.deadzone || abs(effectiveAxisY) > profile.deadzone
        val rightStickActive = abs(rightStickX) > 0.35f || abs(rightStickY) > 0.35f

        updateAnalogAxes(
            leftStickX = effectiveAxisX,
            leftStickY = effectiveAxisY,
            rightStickX = rightStickX,
            rightStickY = rightStickY,
            stepNow = stickActive,
            dtMs = dtMs
        )
        if (stickActive) handled = true
        if (rightStickActive) handled = true

        // Edge-triggered analog triggers with hysteresis to avoid spamming rapid clicks
        if (r2Trigger > 0.72f && !r2TriggerPressed) {
            r2TriggerPressed = true
            val mapped = profile.buttonMappings[DualShock4Button.R2]
            if (mapped != null) {
                dispatchMappedAction(mapped, sourceButton = DualShock4Button.R2)
                handled = true
            }
        } else if (r2Trigger < 0.35f) {
            r2TriggerPressed = false
        }

        if (l2Trigger > 0.72f && !l2TriggerPressed) {
            l2TriggerPressed = true
            val mapped = profile.buttonMappings[DualShock4Button.L2]
            if (mapped != null) {
                dispatchMappedAction(mapped, sourceButton = DualShock4Button.L2)
                handled = true
            }
        } else if (l2Trigger < 0.35f) {
            l2TriggerPressed = false
        }

        return handled
    }

    /**
     * Updates held analog stick deflections in [-1f, 1f], runs a predictive cursor step immediately
     * when deflected, and sustains a frame-paced coroutine tick loop while sticks remain tilted.
     */
    fun updateAnalogAxes(
        leftStickX: Float,
        leftStickY: Float,
        rightStickX: Float = 0f,
        rightStickY: Float = 0f,
        stepNow: Boolean = true,
        dtMs: Float = 16f
    ): PredictiveCursorSample? {
        heldLeftStickX = leftStickX.coerceIn(-1f, 1f)
        heldLeftStickY = leftStickY.coerceIn(-1f, 1f)
        heldRightStickX = rightStickX.coerceIn(-1f, 1f)
        heldRightStickY = rightStickY.coerceIn(-1f, 1f)

        val profile = _activeProfile.value
        val specs = _state.value.deviceSpecs
        var latestSample: PredictiveCursorSample? = null

        val leftActive = abs(heldLeftStickX) > profile.deadzone || abs(heldLeftStickY) > profile.deadzone
        val rightActive = abs(heldRightStickX) > 0.35f || abs(heldRightStickY) > 0.35f

        if (stepNow && leftActive && _state.value.cursorEnabled) {
            latestSample = cursorEngine.stepAnalogInput(
                axisX = heldLeftStickX,
                axisY = heldLeftStickY,
                dtMs = dtMs,
                profile = profile,
                specs = specs
            )
            publishCursorSample(latestSample)
            emitTouchMoveIfDragging(latestSample)
        }

        if (leftActive || rightActive) {
            ensureAnalogTickLoop()
        } else {
            analogTickJob?.cancel()
            analogTickJob = null
        }

        return latestSample
    }

    private fun ensureAnalogTickLoop() {
        if (analogTickJob?.isActive == true) return
        analogTickJob = scope.launch {
            var lastTickNs = System.nanoTime()
            while (isActive) {
                val profile = _activeProfile.value
                val specs = _state.value.deviceSpecs
                val (hz, _) = QuantumPredictiveCursorEngine.resolveGovernorPolling(profile.pollingCapHz, specs)
                val stepPeriodMs = (1000L / hz.coerceIn(60, 250)).coerceIn(4L, 16L)
                delay(stepPeriodMs)

                val lx = heldLeftStickX
                val ly = heldLeftStickY
                val rx = heldRightStickX
                val ry = heldRightStickY
                val leftActive = abs(lx) > profile.deadzone || abs(ly) > profile.deadzone
                val rightActive = abs(rx) > 0.35f || abs(ry) > 0.35f
                if (!leftActive && !rightActive) break

                val nowNs = System.nanoTime()
                val elapsedMs = ((nowNs - lastTickNs) / 1_000_000f).coerceIn(4f, 45f)
                lastTickNs = nowNs

                if (leftActive && _state.value.cursorEnabled) {
                    val sample = cursorEngine.stepAnalogInput(lx, ly, elapsedMs, profile, specs)
                    publishCursorSample(sample)
                    emitTouchMoveIfDragging(sample)
                }

                if (rightActive) {
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastRightStickScrollMs >= 165L) {
                        lastRightStickScrollMs = nowMs
                        val scrollAction = when {
                            abs(ry) >= abs(rx) && ry < -0.35f -> ControllerMappedAction.SCROLL_UP
                            abs(ry) >= abs(rx) && ry > 0.35f -> ControllerMappedAction.SCROLL_DOWN
                            rx < -0.35f -> ControllerMappedAction.SWIPE_RIGHT
                            else -> ControllerMappedAction.SWIPE_LEFT
                        }
                        dispatchMappedAction(scrollAction)
                    }
                }
            }
            analogTickJob = null
        }
    }

    private fun emitTouchMoveIfDragging(sample: PredictiveCursorSample) {
        if (_state.value.isDragPressed) {
            _gestureEvents.tryEmit(
                ControllerDispatchedGesture.TouchHoldMove(sample.predictedX, sample.predictedY)
            )
        }
    }

    /**
     * Explicitly starts a sustained touch-hold / drag stroke at the current cursor coordinates.
     */
    fun beginTouchDrag() {
        if (_state.value.isDragPressed) return
        val snap = _state.value
        _state.update {
            it.copy(
                isDragPressed = true,
                lastDispatchedAction = "Drag Hold Start (${snap.predictedX.toInt()}, ${snap.predictedY.toInt()})"
            )
        }
        hapticsEngine.trigger(_activeProfile.value.hapticPreset, ControllerHapticEvent.CURSOR_CLICK, activeInputDeviceId)
        _gestureEvents.tryEmit(ControllerDispatchedGesture.TouchHoldStart(snap.predictedX, snap.predictedY))
    }

    /**
     * Completes an active touch-hold / drag stroke at the current cursor coordinates.
     */
    fun endTouchDrag() {
        if (!_state.value.isDragPressed) return
        val snap = _state.value
        _state.update {
            it.copy(
                isDragPressed = false,
                lastDispatchedAction = "Drag Released (${snap.predictedX.toInt()}, ${snap.predictedY.toInt()})"
            )
        }
        hapticsEngine.trigger(_activeProfile.value.hapticPreset, ControllerHapticEvent.CURSOR_CLICK, activeInputDeviceId)
        _gestureEvents.tryEmit(ControllerDispatchedGesture.TouchHoldEnd(snap.predictedX, snap.predictedY))
    }

    /**
     * Processes physical DualShock 4 [KeyEvent] presses (both in-app and via AccessibilityService).
     */
    fun handleKeyEvent(event: KeyEvent): Boolean {
        val button = DualShock4Button.fromKeyCode(event.keyCode) ?: return false
        val dev = event.device
        if (dev != null && !isSonyDualShockDevice(dev) &&
            (dev.sources and InputDevice.SOURCE_GAMEPAD) == 0 &&
            (dev.sources and InputDevice.SOURCE_JOYSTICK) == 0 &&
            (dev.sources and InputDevice.SOURCE_DPAD) == 0
        ) {
            return false
        }
        if (dev != null) activeInputDeviceId = dev.id

        return when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                _state.update { it.copy(activeButtons = it.activeButtons + button) }
                val mapped = _activeProfile.value.buttonMappings[button]

                if (mapped == ControllerMappedAction.MOUSE_LEFT_CLICK) {
                    if (event.repeatCount == 0) {
                        holdDragPendingJob?.cancel()
                        leftClickHoldPending = true
                        holdDragPendingJob = scope.launch {
                            delay(260L)
                            leftClickHoldPending = false
                            beginTouchDrag()
                        }
                    }
                    return true
                }

                // Precision D-Pad cursor nudging when D-Pad is not overridden by a profile mapping
                if (mapped == null && _state.value.cursorEnabled && isDirectionalButton(button)) {
                    nudgeCursorByDpad(button, repeat = event.repeatCount > 0)
                    return true
                }

                if (event.repeatCount == 0 && mapped != null) {
                    dispatchMappedAction(mapped, sourceButton = button)
                }
                true
            }

            KeyEvent.ACTION_UP -> {
                _state.update { it.copy(activeButtons = it.activeButtons - button) }
                val mapped = _activeProfile.value.buttonMappings[button]
                if (mapped == ControllerMappedAction.MOUSE_LEFT_CLICK) {
                    val wasPending = leftClickHoldPending || holdDragPendingJob?.isActive == true
                    leftClickHoldPending = false
                    holdDragPendingJob?.cancel()
                    holdDragPendingJob = null
                    if (_state.value.isDragPressed) {
                        endTouchDrag()
                    } else if (wasPending) {
                        dispatchMappedAction(ControllerMappedAction.MOUSE_LEFT_CLICK, sourceButton = button)
                    }
                    return true
                }
                true
            }

            else -> false
        }
    }

    private fun isDirectionalButton(button: DualShock4Button): Boolean {
        return button == DualShock4Button.DPAD_UP ||
            button == DualShock4Button.DPAD_DOWN ||
            button == DualShock4Button.DPAD_LEFT ||
            button == DualShock4Button.DPAD_RIGHT
    }

    private fun nudgeCursorByDpad(button: DualShock4Button, repeat: Boolean) {
        val profile = _activeProfile.value
        val specs = _state.value.deviceSpecs
        val stepPx = (if (repeat) 28f else 18f) * profile.cursorSensitivity
        val (dx, dy) = when (button) {
            DualShock4Button.DPAD_UP -> 0f to -stepPx
            DualShock4Button.DPAD_DOWN -> 0f to stepPx
            DualShock4Button.DPAD_LEFT -> -stepPx to 0f
            DualShock4Button.DPAD_RIGHT -> stepPx to 0f
            else -> 0f to 0f
        }
        val sample = cursorEngine.stepDeltaPixels(dx, dy, 16f, profile, specs)
        publishCursorSample(sample)
        emitTouchMoveIfDragging(sample)
        _state.update { it.copy(lastDispatchedAction = "${button.shortLabel} → Cursor (${sample.predictedX.toInt()}, ${sample.predictedY.toInt()})") }
    }

    /**
     * Drives the predictive cursor directly from the in-app UHD Touchpad calibration surface
     * or automated verification harness.
     */
    fun simulateTouchpadDelta(deltaX: Float, deltaY: Float, dtMs: Float = 16f): PredictiveCursorSample {
        val profile = _activeProfile.value
        val specs = _state.value.deviceSpecs
        val sample = cursorEngine.stepTouchpadDelta(deltaX, deltaY, dtMs, profile, specs)
        publishCursorSample(sample)
        return sample
    }

    fun simulateButtonPress(button: DualShock4Button): ControllerMappedAction? {
        val action = _activeProfile.value.buttonMappings[button] ?: return null
        _state.update { it.copy(activeButtons = it.activeButtons + button) }
        dispatchMappedAction(action, sourceButton = button)
        scope.launch {
            delay(140L)
            _state.update { it.copy(activeButtons = it.activeButtons - button) }
        }
        return action
    }

    /**
     * Simulates low controller battery telemetry for verification / user alert testing.
     */
    fun reportControllerBatteryLevel(percent: Int, isCharging: Boolean = false) {
        val clamped = percent.coerceIn(0, 100)
        val alert = clamped <= _state.value.lowBatteryThresholdPct && !isCharging
        _state.update {
            it.copy(
                controllerBatteryPct = clamped,
                isBatteryCharging = isCharging,
                lowBatteryAlert = alert
            )
        }
        if (alert) {
            maybeTriggerLowBatteryNotification(clamped, isCharging)
        } else {
            lowBatteryAlertSentForSession = false
        }
    }

    fun dispatchMappedAction(action: ControllerMappedAction, sourceButton: DualShock4Button? = null) {
        val snap = _state.value
        val preset = _activeProfile.value.hapticPreset
        val targetX = snap.predictedX
        val targetY = snap.predictedY
        val w = snap.deviceSpecs.screenWidthPx.toFloat().coerceAtLeast(720f)
        val h = snap.deviceSpecs.screenHeightPx.toFloat().coerceAtLeast(1280f)

        when (action) {
            ControllerMappedAction.MOUSE_LEFT_CLICK,
            ControllerMappedAction.DPAD_SELECT -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.CURSOR_CLICK, activeInputDeviceId)
                _gestureEvents.tryEmit(ControllerDispatchedGesture.Tap(targetX, targetY))
            }

            ControllerMappedAction.MOUSE_RIGHT_BACK,
            ControllerMappedAction.BACK -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.BACK_NAVIGATION, activeInputDeviceId)
                _gestureEvents.tryEmit(ControllerDispatchedGesture.GlobalBack)
            }

            ControllerMappedAction.HOME -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.CURSOR_CLICK, activeInputDeviceId)
                _gestureEvents.tryEmit(ControllerDispatchedGesture.GlobalHome)
            }

            ControllerMappedAction.RECENTS -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.CURSOR_CLICK, activeInputDeviceId)
                _gestureEvents.tryEmit(ControllerDispatchedGesture.GlobalRecents)
            }

            ControllerMappedAction.SCROLL_UP -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.SCROLL_TICK, activeInputDeviceId)
                _gestureEvents.tryEmit(
                    ControllerDispatchedGesture.Swipe(
                        startX = targetX.coerceIn(w * 0.2f, w * 0.8f),
                        startY = h * 0.36f,
                        endX = targetX.coerceIn(w * 0.2f, w * 0.8f),
                        endY = h * 0.68f,
                        durationMs = 150L
                    )
                )
            }

            ControllerMappedAction.SCROLL_DOWN -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.SCROLL_TICK, activeInputDeviceId)
                _gestureEvents.tryEmit(
                    ControllerDispatchedGesture.Swipe(
                        startX = targetX.coerceIn(w * 0.2f, w * 0.8f),
                        startY = h * 0.68f,
                        endX = targetX.coerceIn(w * 0.2f, w * 0.8f),
                        endY = h * 0.36f,
                        durationMs = 150L
                    )
                )
            }

            ControllerMappedAction.SWIPE_LEFT -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.SCROLL_TICK, activeInputDeviceId)
                _gestureEvents.tryEmit(
                    ControllerDispatchedGesture.Swipe(
                        startX = w * 0.78f,
                        startY = targetY.coerceIn(h * 0.25f, h * 0.75f),
                        endX = w * 0.22f,
                        endY = targetY.coerceIn(h * 0.25f, h * 0.75f),
                        durationMs = 160L
                    )
                )
            }

            ControllerMappedAction.SWIPE_RIGHT -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.SCROLL_TICK, activeInputDeviceId)
                _gestureEvents.tryEmit(
                    ControllerDispatchedGesture.Swipe(
                        startX = w * 0.22f,
                        startY = targetY.coerceIn(h * 0.25f, h * 0.75f),
                        endX = w * 0.78f,
                        endY = targetY.coerceIn(h * 0.25f, h * 0.75f),
                        durationMs = 160L
                    )
                )
            }

            ControllerMappedAction.SARAH_VOICE_TALK -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.SARAH_VOICE_READY, activeInputDeviceId)
                _sarahVoiceEvents.tryEmit(sourceButton?.displayName ?: "DualShock 4 Mic")
            }

            ControllerMappedAction.TOGGLE_CURSOR -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.PROFILE_SWITCH, activeInputDeviceId)
                _state.update { it.copy(cursorEnabled = !it.cursorEnabled) }
            }

            ControllerMappedAction.TOGGLE_OVERLAY -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.PROFILE_SWITCH, activeInputDeviceId)
                _state.update { it.copy(overlayVisible = !it.overlayVisible) }
            }

            ControllerMappedAction.MEDIA_PLAY_PAUSE -> {
                hapticsEngine.trigger(preset, ControllerHapticEvent.CURSOR_CLICK, activeInputDeviceId)
                _gestureEvents.tryEmit(ControllerDispatchedGesture.MediaPlayPause)
            }
        }

        val prefix = sourceButton?.let { "${it.shortLabel} → " }.orEmpty()
        _state.update {
            it.copy(lastDispatchedAction = "$prefix${action.displayName}")
        }
    }

    fun setHeadTrackingActive(active: Boolean, statusLabel: String? = null) {
        _state.update { cur ->
            cur.copy(
                headTrackingActive = active,
                dwellProgress = if (active) cur.dwellProgress else 0f,
                lastDispatchedAction = statusLabel ?: cur.lastDispatchedAction
            )
        }
    }

    fun setDwellProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        _state.update { cur ->
            if (kotlin.math.abs(cur.dwellProgress - clamped) < 0.01f) cur
            else cur.copy(dwellProgress = clamped)
        }
    }

    fun driveHeadGazeDelta(
        dx: Float,
        dy: Float,
        dtMs: Float,
        dwellProgress: Float,
        statusLabel: String? = null
    ): PredictiveCursorSample {
        val profile = _activeProfile.value
        val specs = _state.value.deviceSpecs
        val sample = cursorEngine.stepDeltaPixels(
            dx = dx,
            dy = dy,
            dtMs = dtMs.coerceIn(4f, 45f),
            profile = profile,
            specs = specs
        )
        publishCursorSample(
            sample = sample,
            headTrackingActive = true,
            dwellProgress = dwellProgress.coerceIn(0f, 1f),
            actionLabel = statusLabel
        )
        emitTouchMoveIfDragging(sample)
        return sample
    }

    private fun publishCursorSample(
        sample: PredictiveCursorSample,
        headTrackingActive: Boolean? = null,
        dwellProgress: Float? = null,
        actionLabel: String? = null
    ) {
        _state.update {
            it.copy(
                cursorX = sample.cursorX,
                cursorY = sample.cursorY,
                predictedX = sample.predictedX,
                predictedY = sample.predictedY,
                velocityX = sample.velocityX,
                velocityY = sample.velocityY,
                predictedLatencySavedMs = sample.latencySavedMs,
                quantumCoherence = sample.quantumCoherence,
                effectivePollingHz = sample.effectivePollingHz,
                thermalGovernorActive = sample.thermalGovernorActive,
                headTrackingActive = headTrackingActive ?: it.headTrackingActive,
                dwellProgress = dwellProgress ?: it.dwellProgress,
                lastDispatchedAction = actionLabel ?: it.lastDispatchedAction
            )
        }
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    private fun findPairedBluetoothDualShockName(): String? {
        if (!hasBluetoothConnectPermission()) return null
        return runCatching {
            val bm = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val bonded = bm?.adapter?.bondedDevices ?: emptySet()
            bonded.firstOrNull { dev ->
                val name = dev.name.orEmpty()
                name.contains("Wireless Controller", ignoreCase = true) ||
                    name.contains("DualShock", ignoreCase = true) ||
                    name.contains("DualSense", ignoreCase = true) ||
                    name.contains("PS4", ignoreCase = true)
            }?.name
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun readBluetoothBatteryPct(): Int? {
        if (!hasBluetoothConnectPermission()) return null
        return runCatching {
            val bm = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val bonded = bm?.adapter?.bondedDevices ?: return@runCatching null
            val ds4 = bonded.firstOrNull { dev ->
                val name = dev.name.orEmpty()
                name.contains("Wireless Controller", ignoreCase = true) ||
                    name.contains("DualShock", ignoreCase = true) ||
                    name.contains("DualSense", ignoreCase = true)
            } ?: return@runCatching null
            val method = BluetoothDevice::class.java.getMethod("getBatteryLevel")
            val raw = method.invoke(ds4) as? Int ?: -1
            if (raw in 0..100) raw else null
        }.getOrNull()
    }

    private fun readInputDeviceBatteryPct(device: InputDevice): Int? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val battery = device.batteryState
            if (battery.isPresent && !battery.capacity.isNaN() && battery.capacity > 0f) {
                return (battery.capacity * 100f).toInt().coerceIn(0, 100)
            }
        }
        return null
    }

    private fun isInputDeviceCharging(device: InputDevice): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val status = device.batteryState.status
            return status == android.hardware.BatteryState.STATUS_CHARGING ||
                status == android.hardware.BatteryState.STATUS_FULL
        }
        return false
    }

    private fun maybeTriggerLowBatteryNotification(batteryPct: Int, isCharging: Boolean) {
        if (isCharging || batteryPct > _state.value.lowBatteryThresholdPct) {
            lowBatteryAlertSentForSession = false
            return
        }
        if (lowBatteryAlertSentForSession) return
        lowBatteryAlertSentForSession = true

        hapticsEngine.trigger(_activeProfile.value.hapticPreset, ControllerHapticEvent.LOW_BATTERY_ALERT, activeInputDeviceId)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_BATTERY_ID,
                "DualShock 4 Battery Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when your DualShock 4 controller battery drops below threshold"
            }
            nm.createNotificationChannel(channel)
        }

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            appContext,
            4042,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(appContext, CHANNEL_BATTERY_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("DualShock 4 Battery Low ($batteryPct%)")
            .setContentText("Connect USB-C/Micro-USB soon. Predictive eco throttling engaged to preserve charge.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching { nm.notify(NOTIF_LOW_BATTERY_ID, notif) }
    }

    private fun InputDevice.isExternalCompat(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isExternal else true
    }

    companion object {
        private const val SONY_VENDOR_ID = 0x054C
        private val SONY_CONTROLLER_PIDS = setOf(0x05C4, 0x09CC, 0x0BA0, 0x0CE6, 0x0DF2)
        private const val CHANNEL_BATTERY_ID = "sarah_controller_battery"
        private const val NOTIF_LOW_BATTERY_ID = 4041

        @Volatile
        var activeInstance: DualShock4ControllerHub? = null
            private set

        fun setActiveInstance(hub: DualShock4ControllerHub) {
            activeInstance = hub
        }

        fun getOrCreate(context: Context): DualShock4ControllerHub {
            return activeInstance ?: synchronized(this) {
                activeInstance ?: DualShock4ControllerHub(context.applicationContext).also {
                    activeInstance = it
                }
            }
        }

        fun isSonyDualShockDevice(device: InputDevice): Boolean {
            if (device.vendorId == SONY_VENDOR_ID && device.productId in SONY_CONTROLLER_PIDS) {
                return true
            }
            val n = device.name.orEmpty()
            return n.contains("Wireless Controller", ignoreCase = true) ||
                n.contains("DualShock", ignoreCase = true) ||
                n.contains("DualSense", ignoreCase = true)
        }
    }
}
