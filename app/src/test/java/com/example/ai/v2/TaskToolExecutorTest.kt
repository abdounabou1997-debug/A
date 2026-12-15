package com.example.ai.v2

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TaskToolExecutorTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun exec(json: String): ToolExecutionOutcome {
        val validated = SarahToolRegistry.validateJsonCall(json)
        assertTrue("tool call should validate: $json -> $validated", validated is ToolValidationResult.Valid)
        return SarahToolExecutor.executeSystemTool(context, (validated as ToolValidationResult.Valid).call)
    }

    @Test
    fun navigate_opensMapsDirectionsLink() {
        val out = exec("""{"tool":"navigate","args":{"destination":"Casa Port station","mode":"transit"}}""")
        val intent = out.androidIntent!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        val url = intent.data.toString()
        assertTrue(url.startsWith("https://www.google.com/maps/dir/"))
        assertTrue(url.contains("travelmode=transit"))
    }

    @Test
    fun composeEmail_buildsADraftAndNeverSends() {
        val out = exec("""{"tool":"compose_email","args":{"to":"a@x.com, b@y.org","subject":"Hello","body":"Hi there"}}""")
        val intent = out.androidIntent!!
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("mailto", intent.data?.scheme)
        assertEquals(listOf("a@x.com", "b@y.org"), intent.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList())
        assertEquals("Hello", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("Hi there", intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun composeEmail_withBadAddress_opensNothing() {
        val out = exec("""{"tool":"compose_email","args":{"to":"definitely not an email"}}""")
        assertNull(out.androidIntent)
        assertTrue(out.summary.contains("valid email"))
    }

    @Test
    fun openUrl_onlyOpensWebLinks() {
        val ok = exec("""{"tool":"open_url","args":{"url":"example.com/docs"}}""")
        assertEquals("https://example.com/docs", ok.androidIntent?.data.toString())
        val blocked = exec("""{"tool":"open_url","args":{"url":"javascript:alert(1)"}}""")
        assertNull(blocked.androidIntent)
        val file = exec("""{"tool":"open_url","args":{"url":"file:///data/data/x"}}""")
        assertNull(file.androidIntent)
    }

    @Test
    fun openSettings_mapsKnownPages_andListsOptionsForUnknownOnes() {
        val wifi = exec("""{"tool":"open_settings","args":{"page":"wifi"}}""")
        assertEquals("android.settings.WIFI_SETTINGS", wifi.androidIntent?.action)
        val unknown = exec("""{"tool":"open_settings","args":{"page":"nuclear codes"}}""")
        assertNull(unknown.androidIntent)
        assertTrue(unknown.summary.contains("wifi"))
    }

    @Test
    fun flashlight_reportsGracefullyWhenThePhoneHasNoTorch_andRejectsUnclearRequests() {
        // Robolectric reports no cameras, so this exercises the "no torch" path without crashing.
        val on = exec("""{"tool":"flashlight","args":{"enabled":"on"}}""")
        assertNull(on.androidIntent)
        assertTrue(on.summary, on.summary.contains("flashlight", ignoreCase = true))
        val unclear = exec("""{"tool":"flashlight","args":{"enabled":"maybe"}}""")
        assertTrue(unclear.summary.contains("turn the flashlight on"))
    }

    @Test
    fun calculate_andConvertUnits_answerInTheSummary() {
        assertEquals("15% of 80 = 12", exec("""{"tool":"calculate","args":{"expression":"15% of 80"}}""").summary)
        assertTrue(exec("""{"tool":"calculate","args":{"expression":"1/0"}}""").summary.contains("couldn't calculate"))
        val converted = exec("""{"tool":"convert_units","args":{"value":"100","from":"C","to":"F"}}""").summary
        assertEquals("100 C = 212 F", converted)
        assertTrue(exec("""{"tool":"convert_units","args":{"value":"1","from":"km","to":"kg"}}""").summary.contains("couldn't convert"))
    }

    @Test
    fun createEvent_usesTheRequestedTime() {
        val out = exec("""{"tool":"create_event","args":{"title":"Dentist","when":"2026-12-20 15:00","duration":"1 hour"}}""")
        val intent = out.androidIntent!!
        val begin = intent.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0L)
        val end = intent.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, 0L)
        assertEquals(60 * 60_000L, end - begin)
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = begin }
        assertEquals(2026, cal.get(java.util.Calendar.YEAR))
        assertEquals(java.util.Calendar.DECEMBER, cal.get(java.util.Calendar.MONTH))
        assertEquals(20, cal.get(java.util.Calendar.DAY_OF_MONTH))
        assertEquals(15, cal.get(java.util.Calendar.HOUR_OF_DAY))
    }
}
