package com.example.ai.v2

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EverydayToolsExecutorTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun run(json: String): ToolExecutionOutcome {
        val validated = SarahToolRegistry.validateJsonCall(json)
        assertTrue("expected valid call: $json", validated is ToolValidationResult.Valid)
        return SarahToolExecutor.executeSystemTool(context, (validated as ToolValidationResult.Valid).call)
    }

    @Test
    fun navigate_opensGeoQueryForTheDestination() {
        val outcome = run("""{"tool":"navigate","args":{"destination":"Eiffel Tower, Paris"}}""")
        val intent = outcome.androidIntent
        assertNotNull(intent)
        assertEquals(Intent.ACTION_VIEW, intent!!.action)
        assertEquals("geo", intent.data?.scheme)
        assertTrue(intent.data.toString().startsWith("geo:0,0?q=Eiffel"))
    }

    @Test
    fun composeEmail_prefillsButNeverSends() {
        val outcome = run(
            """{"tool":"compose_email","args":{"to":"a@x.com, b@y.org","subject":"Hello","body":"See you soon"}}"""
        )
        val intent = outcome.androidIntent
        assertNotNull(intent)
        assertEquals(Intent.ACTION_SENDTO, intent!!.action)
        assertEquals("mailto", intent.data?.scheme)
        assertArrayEquals(arrayOf("a@x.com", "b@y.org"), intent.getStringArrayExtra(Intent.EXTRA_EMAIL))
        assertEquals("Hello", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("See you soon", intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun composeEmail_withoutAValidAddress_draftsNothing() {
        val outcome = run("""{"tool":"compose_email","args":{"to":"my boss","subject":"Hi"}}""")
        assertNull(outcome.androidIntent)
        assertTrue(outcome.summary.contains("didn't draft"))
    }

    @Test
    fun openUrl_opensHttpsLinks() {
        val outcome = run("""{"tool":"open_url","args":{"url":"example.org/docs"}}""")
        val intent = outcome.androidIntent
        assertNotNull(intent)
        assertEquals(Intent.ACTION_VIEW, intent!!.action)
        assertEquals("https://example.org/docs", intent.data.toString())
    }

    @Test
    fun openUrl_refusesOtherSchemes() {
        val outcome = run("""{"tool":"open_url","args":{"url":"javascript:alert(1)"}}""")
        assertNull(outcome.androidIntent)
        assertTrue(outcome.summary.contains("http"))
    }

    @Test
    fun flashlight_neverCrashesAndNeverLaunchesAnIntent() {
        val outcome = run("""{"tool":"flashlight","args":{"enabled":"true"}}""")
        assertNull(outcome.androidIntent)
        assertTrue(outcome.summary.isNotBlank())
    }

    @Test
    fun registry_tiersAndRequiredArgs() {
        listOf("navigate", "compose_email", "open_url").forEach {
            assertEquals(ToolPermissionTier.TIER_B_CONFIRM, SarahToolRegistry.find(it)?.tier)
        }
        assertEquals(ToolPermissionTier.TIER_A_AUTO, SarahToolRegistry.find("flashlight")?.tier)
        assertTrue(SarahToolRegistry.validateJsonCall("""{"tool":"open_url","args":{}}""") is ToolValidationResult.Invalid)
        assertTrue(SarahToolRegistry.validateJsonCall("""{"tool":"navigate","args":{}}""") is ToolValidationResult.Invalid)
        assertTrue(SarahToolRegistry.validateJsonCall("""{"tool":"compose_email","args":{"to":"a@x.com"}}""") is ToolValidationResult.Invalid)
    }
}
