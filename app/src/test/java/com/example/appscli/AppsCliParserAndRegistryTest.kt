package com.example.appscli

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppsCliParserAndRegistryTest {

    @Test
    fun registry_exposesAllRequiredCommandsAndVerbs() {
        val specs = AppsCliCommandRegistry.commands
        assertTrue(specs.any { it.domain == "apps" && it.verb == "list" })
        assertTrue(specs.any { it.domain == "apps" && it.verb == "info" })
        assertTrue(specs.any { it.domain == "apps" && it.verb == "open" })
        assertTrue(specs.any { it.domain == "apps" && it.verb == "search" })
        assertTrue(specs.any { it.domain == "apps" && it.verb == "intent" })
        assertTrue(specs.any { it.domain == "apps" && it.verb == "guide" })
        assertTrue(specs.any { it.domain == "screen" && it.verb == "read" })
        assertTrue(specs.any { it.domain == "screen" && it.verb == "tap" })
        assertTrue(specs.any { it.domain == "screen" && it.verb == "type" })
        assertTrue(specs.any { it.domain == "screen" && it.verb == "scroll" })
        assertTrue(specs.any { it.domain == "screen" && it.verb == "back" })
        assertTrue(specs.any { it.domain == "screen" && it.verb == "home" })
        assertTrue(specs.any { it.domain == "notifications" && it.verb == "list" })
        assertTrue(specs.any { it.domain == "notifications" && it.verb == "open" })
        assertTrue(specs.any { it.domain == "doctor" && it.verb == "doctor" })

        assertTrue(AppsCliCommandRegistry.isAppsCliCommand("apps list --json"))
        assertTrue(AppsCliCommandRegistry.isAppsCliCommand("screen tap \"Compose\""))
        assertTrue(AppsCliCommandRegistry.isAppsCliCommand("notifications open n1"))
        assertTrue(AppsCliCommandRegistry.isAppsCliCommand("doctor"))
        assertFalse(AppsCliCommandRegistry.isAppsCliCommand("model inspect"))
    }

    @Test
    fun parser_handlesQuotedArgsAndGlobalFlags() {
        val tapRes = AppsCliParser.parse("""screen tap "Send Email" --confirm --json""")
        assertTrue(tapRes is AppsCliParser.ParseResult.Success)
        val tap = (tapRes as AppsCliParser.ParseResult.Success).command as AppsCliCommand.ScreenTap
        assertEquals("Send Email", tap.target)
        assertTrue(tap.confirmed)
        assertTrue(tap.asJson)

        val typeRes = AppsCliParser.parse("""screen type "Hello friend, how are you?" --json""")
        assertTrue(typeRes is AppsCliParser.ParseResult.Success)
        val typeCmd = (typeRes as AppsCliParser.ParseResult.Success).command as AppsCliCommand.ScreenType
        assertEquals("Hello friend, how are you?", typeCmd.text)
        assertTrue(typeCmd.asJson)

        val intentRes = AppsCliParser.parse("""apps intent gmail send to=alex@example.com subject="Hi there" body="Test" --confirm --json""")
        assertTrue(intentRes is AppsCliParser.ParseResult.Success)
        val intentCmd = (intentRes as AppsCliParser.ParseResult.Success).command as AppsCliCommand.AppsIntent
        assertEquals("gmail", intentCmd.packageOrName)
        assertEquals("send", intentCmd.action)
        assertEquals(listOf("to=alex@example.com", "subject=Hi there", "body=Test"), intentCmd.extras)
        assertTrue(intentCmd.confirmed)
        assertTrue(intentCmd.asJson)

        val guideRes = AppsCliParser.parse("apps guide youtube --refresh --json")
        assertTrue(guideRes is AppsCliParser.ParseResult.Success)
        val guideCmd = (guideRes as AppsCliParser.ParseResult.Success).command as AppsCliCommand.AppsGuide
        assertEquals("youtube", guideCmd.packageOrName)
        assertTrue(guideCmd.refresh)
        assertTrue(guideCmd.asJson)
    }

    @Test
    fun parser_rejectsMissingArgumentsAndInvalidSubcommandsCleanly() {
        val badIntent = AppsCliParser.parse("apps intent gmail delete --json")
        assertTrue(badIntent is AppsCliParser.ParseResult.Error)
        assertTrue((badIntent as AppsCliParser.ParseResult.Error).asJson)

        val missingTap = AppsCliParser.parse("screen tap")
        assertTrue(missingTap is AppsCliParser.ParseResult.Error)

        val badNotif = AppsCliParser.parse("notifications open")
        assertTrue(badNotif is AppsCliParser.ParseResult.Error)

        val scrollDefault = AppsCliParser.parse("screen scroll")
        assertTrue(scrollDefault is AppsCliParser.ParseResult.Success)
        assertEquals("down", ((scrollDefault as AppsCliParser.ParseResult.Success).command as AppsCliCommand.ScreenScroll).direction)
    }

    @Test
    fun responseEnvelope_alwaysEmitsOkDataErrorJsonShape() {
        val okJson = AppsCliResponse(
            ok = true,
            data = mapOf("count" to 2, "items" to listOf("gmail", "maps")),
            error = null
        ).toJsonString()
        val okObj = JSONObject(okJson)
        assertTrue(okObj.has("ok"))
        assertTrue(okObj.has("data"))
        assertTrue(okObj.has("error"))
        assertTrue(okObj.getBoolean("ok"))
        assertTrue(okObj.isNull("error"))
        assertEquals(2, okObj.getJSONObject("data").getInt("count"))

        val errJson = AppsCliResponse(
            ok = false,
            data = null,
            error = "Blocked secure screen"
        ).toJsonString()
        val errObj = JSONObject(errJson)
        assertFalse(errObj.getBoolean("ok"))
        assertTrue(errObj.isNull("data"))
        assertEquals("Blocked secure screen", errObj.getString("error"))
    }
}
