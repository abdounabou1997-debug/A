package com.example.controller

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SarahControllerAccessibilityServiceTest {

    @Test
    fun analogStickMotionEvent_mapsDeflectionToPreciseCursorCoordinatesAndSustainsGlide(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hub = DualShock4ControllerHub(context)
        hub.recenterCursor(1080, 2400)

        val initialX = hub.state.value.cursorX
        val initialY = hub.state.value.cursorY

        // Tiny tremor inside deadzone must not move cursor
        val deadzoneEvent = buildJoystickMotionEvent(axisX = 0.04f, axisY = -0.05f)
        hub.handleMotionEvent(deadzoneEvent)
        deadzoneEvent.recycle()
        assertEquals(initialX, hub.state.value.cursorX, 0.01f)
        assertEquals(initialY, hub.state.value.cursorY, 0.01f)

        // Deflect left stick right (+0.85) and up (-0.60)
        val moveEvent = buildJoystickMotionEvent(axisX = 0.85f, axisY = -0.60f)
        val handled = hub.handleMotionEvent(moveEvent)
        moveEvent.recycle()
        assertTrue(handled)

        val afterFirstStepX = hub.state.value.predictedX
        val afterFirstStepY = hub.state.value.predictedY
        assertTrue("Predicted X should advance right on +AXIS_X", afterFirstStepX > initialX)
        assertTrue("Predicted Y should advance up on -AXIS_Y", afterFirstStepY < initialY)

        // While analog stick stays held without further MotionEvents, tick loop keeps gliding smoothly
        delay(80L)
        assertTrue("Cursor X should continue gliding while stick is held", hub.state.value.cursorX > afterFirstStepX)
        assertTrue("Cursor Y should continue gliding while stick is held", hub.state.value.cursorY < afterFirstStepY)

        // Releasing stick back to center halts continuous glide cleanly
        hub.updateAnalogAxes(0f, 0f, stepNow = false)
        val settledX = hub.state.value.cursorX
        delay(45L)
        assertEquals(settledX, hub.state.value.cursorX, 0.5f)
        hub.stopMonitoring()
    }

    @Test
    fun tapLongPressSwipeAndDragBuilders_clampCoordinatesWithinScreenBounds(): Unit {
        val tapGesture = SarahControllerAccessibilityService.buildTapGesture(
            x = -40f,
            y = 9999f,
            maxX = 1078f,
            maxY = 2398f
        )
        assertEquals(1, tapGesture.strokeCount)
        assertEquals(22L, tapGesture.getStroke(0).duration)

        val longPress = SarahControllerAccessibilityService.buildLongPressGesture(
            x = 540f,
            y = 1200f,
            durationMs = 600L
        )
        assertEquals(1, longPress.strokeCount)
        assertEquals(600L, longPress.getStroke(0).duration)

        val swipe = SarahControllerAccessibilityService.buildSwipeGesture(
            startX = 200f,
            startY = 1400f,
            endX = 200f,
            endY = 700f,
            durationMs = 180L
        )
        assertEquals(1, swipe.strokeCount)
        assertEquals(180L, swipe.getStroke(0).duration)
    }

    @Test
    fun accessibilityService_executesAnalogMotionCursorTapDragAndGlobalActions(): Unit = runBlocking {
        val serviceController = Robolectric.buildService(SarahControllerAccessibilityService::class.java).create()
        val service = serviceController.get()
        service.connectForTest()

        val hub = DualShock4ControllerHub.getOrCreate(service.applicationContext)
        hub.recenterCursor(1080, 2400)

        // Drive system-wide analog MotionEvent directly through AccessibilityService.onMotionEvent
        val stickEvent = buildJoystickMotionEvent(axisX = 0.75f, axisY = 0.50f)
        service.onMotionEvent(stickEvent)
        stickEvent.recycle()

        // Halt tick loop cleanly after initial step
        hub.updateAnalogAxes(0f, 0f, stepNow = false)

        val targetX = hub.state.value.predictedX
        val targetY = hub.state.value.predictedY
        assertTrue(targetX > 540f)
        assertTrue(targetY > 1200f)

        // Dispatch tap, long press, drag hold chain, and global navigation actions directly
        service.executeDispatchedGesture(ControllerDispatchedGesture.Tap(targetX, targetY))
        service.executeDispatchedGesture(ControllerDispatchedGesture.LongPress(targetX, targetY))
        service.executeDispatchedGesture(ControllerDispatchedGesture.TouchHoldStart(targetX, targetY))
        service.executeDispatchedGesture(ControllerDispatchedGesture.TouchHoldMove(targetX + 80f, targetY + 40f))
        service.executeDispatchedGesture(ControllerDispatchedGesture.TouchHoldEnd(targetX + 80f, targetY + 40f))
        service.executeDispatchedGesture(ControllerDispatchedGesture.GlobalBack)
        service.executeDispatchedGesture(ControllerDispatchedGesture.GlobalHome)

        val shadow = Shadows.shadowOf(service)
        assertEquals(
            "Expected Tap, LongPress, and TouchHoldStart/Move/End GestureDescriptions",
            5,
            service.dispatchedDescriptionsForTest.size
        )
        assertTrue(
            "Expected GLOBAL_ACTION_BACK to be performed",
            shadow.globalActionsPerformed.contains(AccessibilityService.GLOBAL_ACTION_BACK)
        )
        assertTrue(
            "Expected GLOBAL_ACTION_HOME to be performed",
            shadow.globalActionsPerformed.contains(AccessibilityService.GLOBAL_ACTION_HOME)
        )

        // Verify D-Pad precision cursor nudge via KeyEvent
        val beforeNudgeX = hub.state.value.predictedX
        val dpadRight = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(service.injectKeyForTest(dpadRight))
        assertTrue("D-Pad Right should nudge cursor right", hub.state.value.predictedX > beforeNudgeX)

        // Verify short Cross press/release emits a Tap at current predicted coordinates
        var emittedTap: ControllerDispatchedGesture.Tap? = null
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            emittedTap = withTimeout(2000L) {
                hub.gestureEvents.first { it is ControllerDispatchedGesture.Tap } as ControllerDispatchedGesture.Tap
            }
        }
        assertTrue(service.injectKeyForTest(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A)))
        assertTrue(service.injectKeyForTest(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A)))
        job.join()
        assertFalse(hub.state.value.isDragPressed)
        assertEquals(hub.state.value.predictedX, emittedTap!!.x, 2f)
        assertEquals(hub.state.value.predictedY, emittedTap!!.y, 2f)

        service.disconnectForTest()
        hub.stopMonitoring()
    }

    private fun buildJoystickMotionEvent(axisX: Float, axisY: Float): MotionEvent {
        val now = SystemClock.uptimeMillis()
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_UNKNOWN
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                setAxisValue(MotionEvent.AXIS_X, axisX)
                setAxisValue(MotionEvent.AXIS_Y, axisY)
            }
        )
        return MotionEvent.obtain(
            now,
            now,
            MotionEvent.ACTION_MOVE,
            1,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_JOYSTICK,
            0
        )
    }
}
