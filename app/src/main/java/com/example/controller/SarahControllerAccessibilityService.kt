package com.example.controller

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Build
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Custom [AccessibilityService] acting as Sarah AI's system-wide controller cursor & touch driver.
 *
 * Capabilities:
 * - Self-bootstraps shared [DualShock4ControllerHub] so system-wide navigation works even before
 *   the app UI is opened.
 * - Captures controller analog sticks, triggers, and touchpad [MotionEvent]s system-wide on
 *   Android 14+ (API 34+) via `setMotionEventSources` + [onMotionEvent], alongside [onKeyEvent]
 *   across all API levels (`flagRequestFilterKeyEvents`).
 * - Translates analog stick & touchpad coordinates from [QuantumPredictiveCursorEngine] into
 *   sub-pixel floating reticle positioning (`TYPE_ACCESSIBILITY_OVERLAY`) and system-wide touch
 *   events (`Tap`, `LongPress`, `Swipe`, `DragStroke`, and continued `TouchHoldStart/Move/End`)
 *   via [dispatchGesture], plus global Back / Home / Recents and media controls.
 */
class SarahControllerAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private var cursorView: CursorReticleOverlayView? = null
    private var windowManager: WindowManager? = null
    private var displayManager: DisplayManager? = null
    private var activeHub: DualShock4ControllerHub? = null

    private var activeDragStroke: GestureDescription.StrokeDescription? = null
    private var lastDragX: Float = 0f
    private var lastDragY: Float = 0f
    private var lastDragDispatchMs: Long = 0L

    @VisibleForTesting
    internal val dispatchedDescriptionsForTest = mutableListOf<GestureDescription>()

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            activeHub?.refreshHardwareSpecs()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceActive = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

        configureMotionEventCaptureIfSupported()

        val hub = DualShock4ControllerHub.getOrCreate(applicationContext)
        activeHub = hub
        hub.setAccessibilityEnabled(true)
        hub.refreshHardwareSpecs()
        hub.startMonitoring()

        runCatching { displayManager?.registerDisplayListener(displayListener, null) }
        attachCursorOverlay()

        collectJob?.cancel()
        collectJob = serviceScope.launch {
            launch {
                hub.state.collect { snap ->
                    cursorView?.updateCursor(
                        x = snap.predictedX,
                        y = snap.predictedY,
                        visible = snap.cursorEnabled && (snap.connected || snap.overlayVisible || snap.isDragPressed),
                        dragPressed = snap.isDragPressed,
                        latencySavedMs = snap.predictedLatencySavedMs
                    )
                }
            }
            launch {
                hub.gestureEvents.collect { gesture ->
                    executeDispatchedGesture(gesture)
                }
            }
        }
    }

    private fun configureMotionEventCaptureIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                val info = serviceInfo ?: AccessibilityServiceInfo()
                info.flags = info.flags or
                    AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                info.setMotionEventSources(
                    InputDevice.SOURCE_JOYSTICK or
                        InputDevice.SOURCE_GAMEPAD or
                        InputDevice.SOURCE_TOUCHPAD or
                        InputDevice.SOURCE_MOUSE
                )
                serviceInfo = info
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Window state updates handled passively; gestures and cursor updates are controller-driven.
    }

    override fun onInterrupt() {
        finishActiveDragIfNeeded()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        activeHub?.refreshHardwareSpecs()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val hub = activeHub ?: DualShock4ControllerHub.activeInstance ?: return super.onKeyEvent(event)
        return if (hub.handleKeyEvent(event)) true else super.onKeyEvent(event)
    }

    override fun onMotionEvent(event: MotionEvent) {
        val hub = activeHub ?: DualShock4ControllerHub.activeInstance
        if (hub != null) {
            hub.handleMotionEvent(event)
        }
    }

    override fun onDestroy() {
        isServiceActive = false
        finishActiveDragIfNeeded()
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        (activeHub ?: DualShock4ControllerHub.activeInstance)?.setAccessibilityEnabled(false)
        activeHub = null
        detachCursorOverlay()
        collectJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    @VisibleForTesting
    internal fun connectForTest() = onServiceConnected()

    @VisibleForTesting
    internal fun disconnectForTest() = onDestroy()

    @VisibleForTesting
    internal fun injectKeyForTest(event: KeyEvent): Boolean = onKeyEvent(event)

    private fun dispatchSystemGesture(description: GestureDescription) {
        dispatchedDescriptionsForTest.add(description)
        if (dispatchedDescriptionsForTest.size > 64) {
            dispatchedDescriptionsForTest.removeAt(0)
        }
        dispatchGesture(description, null, null)
    }

    @VisibleForTesting
    internal fun executeDispatchedGesture(gesture: ControllerDispatchedGesture) {
        val specs = activeHub?.state?.value?.deviceSpecs ?: ControllerDeviceSpecs()
        val maxX = (specs.screenWidthPx.toFloat() - 2f).coerceAtLeast(2f)
        val maxY = (specs.screenHeightPx.toFloat() - 2f).coerceAtLeast(2f)

        when (gesture) {
            is ControllerDispatchedGesture.Tap -> {
                val description = buildTapGesture(gesture.x, gesture.y, maxX, maxY)
                dispatchSystemGesture(description)
            }

            is ControllerDispatchedGesture.LongPress -> {
                val description = buildLongPressGesture(gesture.x, gesture.y, gesture.durationMs, maxX, maxY)
                dispatchSystemGesture(description)
            }

            is ControllerDispatchedGesture.Swipe -> {
                val description = buildSwipeGesture(
                    gesture.startX,
                    gesture.startY,
                    gesture.endX,
                    gesture.endY,
                    gesture.durationMs,
                    maxX,
                    maxY
                )
                dispatchSystemGesture(description)
            }

            is ControllerDispatchedGesture.DragStroke -> {
                val description = buildSwipeGesture(
                    gesture.startX,
                    gesture.startY,
                    gesture.endX,
                    gesture.endY,
                    gesture.durationMs,
                    maxX,
                    maxY
                )
                dispatchSystemGesture(description)
            }

            is ControllerDispatchedGesture.TouchHoldStart -> {
                startTouchHoldGesture(gesture.x, gesture.y, maxX, maxY)
            }

            is ControllerDispatchedGesture.TouchHoldMove -> {
                continueTouchHoldGesture(gesture.x, gesture.y, maxX, maxY)
            }

            is ControllerDispatchedGesture.TouchHoldEnd -> {
                endTouchHoldGesture(gesture.x, gesture.y, maxX, maxY)
            }

            ControllerDispatchedGesture.GlobalBack -> performGlobalAction(GLOBAL_ACTION_BACK)
            ControllerDispatchedGesture.GlobalHome -> performGlobalAction(GLOBAL_ACTION_HOME)
            ControllerDispatchedGesture.GlobalRecents -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            ControllerDispatchedGesture.MediaPlayPause -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            }
        }
    }

    private fun startTouchHoldGesture(rawX: Float, rawY: Float, maxX: Float, maxY: Float) {
        val cx = rawX.coerceIn(1f, maxX)
        val cy = rawY.coerceIn(1f, maxY)
        lastDragX = cx
        lastDragY = cy
        lastDragDispatchMs = System.currentTimeMillis()

        val path = Path().apply { moveTo(cx, cy) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val stroke = GestureDescription.StrokeDescription(path, 0L, 48L, true)
            activeDragStroke = stroke
            dispatchSystemGesture(GestureDescription.Builder().addStroke(stroke).build())
        } else {
            val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
            dispatchSystemGesture(GestureDescription.Builder().addStroke(stroke).build())
        }
    }

    private fun continueTouchHoldGesture(rawX: Float, rawY: Float, maxX: Float, maxY: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val prev = activeDragStroke ?: return
        val cx = rawX.coerceIn(1f, maxX)
        val cy = rawY.coerceIn(1f, maxY)

        val nowMs = System.currentTimeMillis()
        val dx = kotlin.math.abs(cx - lastDragX)
        val dy = kotlin.math.abs(cy - lastDragY)
        if (dx < 2.5f && dy < 2.5f && (nowMs - lastDragDispatchMs) < 18L) return

        val path = Path().apply {
            moveTo(lastDragX, lastDragY)
            lineTo(cx, cy)
        }
        lastDragX = cx
        lastDragY = cy
        lastDragDispatchMs = nowMs

        runCatching {
            val next = prev.continueStroke(path, 0L, 24L, true)
            activeDragStroke = next
            dispatchSystemGesture(GestureDescription.Builder().addStroke(next).build())
        }
    }

    private fun endTouchHoldGesture(rawX: Float, rawY: Float, maxX: Float, maxY: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            activeDragStroke = null
            return
        }
        val prev = activeDragStroke ?: return
        activeDragStroke = null

        val cx = rawX.coerceIn(1f, maxX)
        val cy = rawY.coerceIn(1f, maxY)
        val path = Path().apply {
            moveTo(lastDragX, lastDragY)
            lineTo(cx, cy)
        }
        runCatching {
            val finalStroke = prev.continueStroke(path, 0L, 18L, false)
            dispatchSystemGesture(GestureDescription.Builder().addStroke(finalStroke).build())
        }
    }

    private fun finishActiveDragIfNeeded() {
        val prev = activeDragStroke ?: return
        activeDragStroke = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val path = Path().apply { moveTo(lastDragX.coerceAtLeast(1f), lastDragY.coerceAtLeast(1f)) }
                val finalStroke = prev.continueStroke(path, 0L, 16L, false)
                dispatchSystemGesture(GestureDescription.Builder().addStroke(finalStroke).build())
            }
        }
    }

    private fun attachCursorOverlay() {
        val wm = windowManager ?: return
        if (cursorView != null) return

        val view = CursorReticleOverlayView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        runCatching {
            wm.addView(view, params)
            cursorView = view
        }
    }

    private fun detachCursorOverlay() {
        val view = cursorView ?: return
        cursorView = null
        runCatching { windowManager?.removeView(view) }
    }

    companion object {
        @Volatile
        var isServiceActive: Boolean = false
            private set

        internal fun buildTapGesture(
            x: Float,
            y: Float,
            maxX: Float = 1078f,
            maxY: Float = 2398f
        ): GestureDescription {
            val cx = x.coerceIn(1f, maxX)
            val cy = y.coerceIn(1f, maxY)
            val path = Path().apply { moveTo(cx, cy) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 22L)
            return GestureDescription.Builder().addStroke(stroke).build()
        }

        internal fun buildLongPressGesture(
            x: Float,
            y: Float,
            durationMs: Long = 560L,
            maxX: Float = 1078f,
            maxY: Float = 2398f
        ): GestureDescription {
            val cx = x.coerceIn(1f, maxX)
            val cy = y.coerceIn(1f, maxY)
            val path = Path().apply { moveTo(cx, cy) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(300L, 2000L))
            return GestureDescription.Builder().addStroke(stroke).build()
        }

        internal fun buildSwipeGesture(
            startX: Float,
            startY: Float,
            endX: Float,
            endY: Float,
            durationMs: Long = 180L,
            maxX: Float = 1078f,
            maxY: Float = 2398f
        ): GestureDescription {
            val sx = startX.coerceIn(1f, maxX)
            val sy = startY.coerceIn(1f, maxY)
            val ex = endX.coerceIn(1f, maxX)
            val ey = endY.coerceIn(1f, maxY)
            val path = Path().apply {
                moveTo(sx, sy)
                lineTo(ex, ey)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(60L, 800L))
            return GestureDescription.Builder().addStroke(stroke).build()
        }

        fun openAccessibilitySettings(context: Context) {
            val intent = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }
}

private class CursorReticleOverlayView(context: Context) : View(context) {
    private var cursorX: Float = 540f
    private var cursorY: Float = 1100f
    private var drawCursor: Boolean = false
    private var isDragPressed: Boolean = false
    private var latencyMs: Float = 0f

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(68, 109, 211, 181)
        style = Paint.Style.FILL
    }
    private val dragHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 76, 201, 240)
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 255, 122, 89)
        style = Paint.Style.STROKE
        strokeWidth = 4.5f
    }
    private val dragRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(245, 76, 201, 240)
        style = Paint.Style.STROKE
        strokeWidth = 5.5f
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    fun updateCursor(
        x: Float,
        y: Float,
        visible: Boolean,
        dragPressed: Boolean,
        latencySavedMs: Float
    ) {
        cursorX = x
        cursorY = y
        drawCursor = visible
        isDragPressed = dragPressed
        latencyMs = latencySavedMs
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!drawCursor) return
        val radiusBoost = (latencyMs * 0.4f).coerceIn(0f, 8f)
        val activeHalo = if (isDragPressed) dragHaloPaint else haloPaint
        val activeRing = if (isDragPressed) dragRingPaint else ringPaint
        val ringRadius = if (isDragPressed) 13f else 15.5f

        canvas.drawCircle(cursorX, cursorY, 24f + radiusBoost, activeHalo)
        canvas.drawCircle(cursorX, cursorY, ringRadius, activeRing)
        // Minimal precision crosshair micro-ticks
        canvas.drawLine(cursorX - 21f, cursorY, cursorX - 16f, cursorY, tickPaint)
        canvas.drawLine(cursorX + 16f, cursorY, cursorX + 21f, cursorY, tickPaint)
        canvas.drawLine(cursorX, cursorY - 21f, cursorX, cursorY - 16f, tickPaint)
        canvas.drawLine(cursorX, cursorY + 16f, cursorX, cursorY + 21f, tickPaint)
        canvas.drawCircle(cursorX, cursorY, if (isDragPressed) 6.5f else 5.0f, corePaint)
    }
}
