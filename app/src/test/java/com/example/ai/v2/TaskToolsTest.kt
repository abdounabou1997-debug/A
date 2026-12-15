package com.example.ai.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class SafeCalculatorTest {

    private fun calc(text: String): String = SafeCalculator.evaluate(text).fold(
        onSuccess = { SafeCalculator.format(it) },
        onFailure = { "ERR:${it.message}" }
    )

    @Test fun precedence() = assertEquals("14", calc("2+3*4"))
    @Test fun parentheses() = assertEquals("20", calc("(2+3)*4"))
    @Test fun unaryMinusBindsLooserThanPower() = assertEquals("-4", calc("-2^2"))
    @Test fun powerIsRightAssociative() = assertEquals("512", calc("2^3^2"))
    @Test fun decimals() = assertEquals("0.3", calc("0.1+0.2"))
    @Test fun division() = assertEquals("12.5", calc("100/8"))
    @Test fun percentOf() = assertEquals("12", calc("15% of 80"))
    @Test fun barePercent() = assertEquals("0.1", calc("10%"))
    @Test fun modulo() = assertEquals("1", calc("7 mod 3"))
    @Test fun functions() = assertEquals("12", calc("sqrt(144)"))
    @Test fun nestedFunctionAndConstant() = assertEquals("3.141592654", calc("pi"))
    @Test fun unicodeOperators() = assertEquals("6", calc("2 × 6 ÷ 2"))

    @Test
    fun divisionByZero_isAnErrorNotInfinity() {
        assertTrue(calc("1/0").startsWith("ERR:"))
        assertTrue(calc("5 mod 0").startsWith("ERR:"))
    }

    @Test
    fun malformedInput_isRejectedWithAMessage() {
        listOf("", "2+", "(1+2", "abc", "2 $ 3", "sqrt(-4)", "foo(3)", "1 2").forEach {
            assertTrue("expected error for '$it' but got ${calc(it)}", calc(it).startsWith("ERR:"))
        }
    }

    @Test
    fun hugeResultsUseScientificNotation() {
        assertEquals("1.267651e+30", calc("2^100"))
    }

    @Test
    fun overlyLongOrDeeplyNestedInput_isRefusedInsteadOfCrashing() {
        assertTrue(calc("1+".repeat(150) + "1").startsWith("ERR:"))
        assertTrue(calc("(".repeat(60) + "1" + ")".repeat(60)).startsWith("ERR:"))
    }
}

class UnitConverterTest {

    private fun conv(v: Double, a: String, b: String) = UnitConverter.convert(v, a, b)

    private fun assertClose(expected: Double, actual: Result<Double>) {
        val value = actual.getOrNull()
        assertNotNull("conversion failed: ${actual.exceptionOrNull()?.message}", value)
        assertEquals(expected, value!!, 1e-6)
    }

    @Test fun milesToKilometres() = assertClose(1.609344, conv(1.0, "mile", "km"))
    @Test fun kilometresToMetres() = assertClose(5000.0, conv(5.0, "km", "m"))
    @Test fun feetToInches() = assertClose(12.0, conv(1.0, "ft", "inches"))
    @Test fun kilogramsToPounds() = assertClose(2.2046226218, conv(1.0, "kg", "lb"))
    @Test fun gallonsToLitres() = assertClose(3.785411784, conv(1.0, "gallon", "liters"))
    @Test fun milesPerHourToKmPerHour() = assertClose(96.56064, conv(60.0, "mph", "km/h"))
    @Test fun gigabytesToMegabytes() = assertClose(1000.0, conv(1.0, "GB", "MB"))
    @Test fun hoursToMinutes() = assertClose(90.0, conv(1.5, "hours", "min"))

    @Test fun celsiusToFahrenheit() = assertClose(212.0, conv(100.0, "C", "F"))
    @Test fun fahrenheitToCelsius() = assertClose(0.0, conv(32.0, "°F", "°C"))
    @Test fun celsiusToKelvin() = assertClose(273.15, conv(0.0, "celsius", "kelvin"))

    @Test
    fun differentKinds_areRejected() {
        assertTrue(conv(1.0, "km", "kg").isFailure)
    }

    @Test
    fun unknownUnits_areRejectedByName() {
        assertTrue(conv(1.0, "parsecs", "km").exceptionOrNull()!!.message!!.contains("parsecs"))
    }
}

class TaskLinksTest {

    @Test
    fun webUrls_areAcceptedOrUpgradedToHttps() {
        assertEquals("https://example.com/a?b=1", TaskLinks.normalizeWebUrl("https://example.com/a?b=1"))
        assertEquals("http://example.com", TaskLinks.normalizeWebUrl("http://example.com"))
        assertEquals("https://www.example.com", TaskLinks.normalizeWebUrl("www.example.com"))
        assertEquals("https://example.com:8080/x", TaskLinks.normalizeWebUrl("example.com:8080/x"))
    }

    @Test
    fun nonWebSchemes_areRejected() {
        listOf(
            "javascript:alert(1)", "file:///etc/passwd", "content://contacts/people", "intent://scan/#Intent;end",
            "tel:123456", "mailto:a@b.com", "ftp://example.com", "data:text/html,hi", "market://details?id=x"
        ).forEach { assertNull("expected '$it' to be rejected", TaskLinks.normalizeWebUrl(it)) }
    }

    @Test
    fun junkInput_isRejected() {
        listOf("", "   ", "not a url", "example", "http:///", "https://").forEach {
            assertNull("expected '$it' to be rejected", TaskLinks.normalizeWebUrl(it))
        }
    }

    @Test
    fun navigationUrl_encodesDestinationAndMapsModes() {
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&destination=Caf%C3%A9+de+Paris%2C+Casablanca&travelmode=driving",
            TaskLinks.navigationUrl("Café de Paris, Casablanca", null)
        )
        assertTrue(TaskLinks.navigationUrl("x", "on foot").endsWith("travelmode=walking"))
        assertTrue(TaskLinks.navigationUrl("x", "Cycling").endsWith("travelmode=bicycling"))
        assertTrue(TaskLinks.navigationUrl("x", "bus").endsWith("travelmode=transit"))
        assertTrue(TaskLinks.navigationUrl("x", "banana").endsWith("travelmode=driving"))
    }

    @Test
    fun emailAddresses_areValidatedAndSplit() {
        assertEquals(listOf("a@x.com", "b@y.org"), TaskLinks.parseEmailAddresses("a@x.com, b@y.org"))
        assertEquals(listOf("a@x.com"), TaskLinks.parseEmailAddresses("a@x.com;"))
        assertNull(TaskLinks.parseEmailAddresses(""))
        assertNull(TaskLinks.parseEmailAddresses("not-an-email"))
        assertNull(TaskLinks.parseEmailAddresses("a@x.com, oops"))
        assertNull(TaskLinks.parseEmailAddresses((1..11).joinToString(",") { "u$it@x.com" }))
    }

    @Test
    fun onOffWords_areParsedStrictly() {
        listOf("on", "ON", "true", "yes", "1", "enable").forEach { assertEquals("'$it'", true, TaskLinks.parseOnOff(it)) }
        listOf("off", "Off", "false", "no", "0", "disabled").forEach { assertEquals("'$it'", false, TaskLinks.parseOnOff(it)) }
        assertNull(TaskLinks.parseOnOff("maybe"))
        assertNull(TaskLinks.parseOnOff(null))
    }

    @Test
    fun settingsPages_resolveWithAliases() {
        assertEquals("android.settings.WIFI_SETTINGS", TaskLinks.settingsAction("Wi-Fi"))
        assertEquals("android.settings.WIFI_SETTINGS", TaskLinks.settingsAction("internet"))
        assertEquals("android.settings.BLUETOOTH_SETTINGS", TaskLinks.settingsAction("bluetooth"))
        assertEquals("android.settings.DISPLAY_SETTINGS", TaskLinks.settingsAction("brightness"))
        assertEquals("android.settings.AIRPLANE_MODE_SETTINGS", TaskLinks.settingsAction("flight mode"))
        assertNull(TaskLinks.settingsAction("format my phone"))
        assertFalse(TaskLinks.supportedSettingsPages.isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ToolRegistryContractTest {

    @Test
    fun everyRegisteredToolIsInTheGrammar_soTheModelCanActuallyCallIt() {
        SarahToolRegistry.registeredTools.forEach { tool ->
            assertTrue("grammar is missing '${tool.name}'", SarahToolRegistry.TOOL_CALL_GBNF.contains("\\\"${tool.name}\\\""))
        }
    }

    @Test
    fun toolNamesAreUnique_andNoBlockedToolIsRegistered() {
        val names = SarahToolRegistry.registeredTools.map { it.name }
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.none { it in SarahToolRegistry.blockedToolNames })
    }

    @Test
    fun newTaskToolTiers_matchTheirRisk() {
        fun tier(name: String) = SarahToolRegistry.find(name)!!.tier
        assertEquals(ToolPermissionTier.TIER_B_CONFIRM, tier("navigate"))
        assertEquals(ToolPermissionTier.TIER_B_CONFIRM, tier("open_url"))
        assertEquals(ToolPermissionTier.TIER_B_CONFIRM, tier("open_settings"))
        assertEquals(ToolPermissionTier.TIER_A_AUTO, tier("compose_email"))
        assertEquals(ToolPermissionTier.TIER_A_AUTO, tier("calculate"))
        assertEquals(ToolPermissionTier.TIER_A_AUTO, tier("convert_units"))
    }

    @Test
    fun shellExec_isUnblocked_butAlwaysNeedsConfirmation() {
        assertEquals(ToolPermissionTier.TIER_B_CONFIRM, SarahToolRegistry.find("shell_exec")!!.tier)
        assertTrue(SarahToolRegistry.validateJsonCall("""{"tool":"shell_exec","args":{"command":"ls -la"}}""") is ToolValidationResult.Valid)
        // Genuinely dangerous capabilities stay blocked.
        listOf("payment", "send_sms", "install_app", "accessibility_control").forEach {
            assertTrue("$it should stay blocked", it in SarahToolRegistry.blockedToolNames)
        }
    }

    @Test
    fun flashlight_isAutoTier_andRequiresTheEnabledArgument() {
        assertEquals(ToolPermissionTier.TIER_A_AUTO, SarahToolRegistry.find("flashlight")!!.tier)
        assertTrue(SarahToolRegistry.validateJsonCall("""{"tool":"flashlight","args":{"enabled":"on"}}""") is ToolValidationResult.Valid)
        assertTrue(SarahToolRegistry.validateJsonCall("""{"tool":"flashlight","args":{}}""") is ToolValidationResult.Invalid)
    }

    @Test
    fun linuxBuildTools_dispatchNeedsConfirmation_statusIsReadOnly() {
        assertEquals(ToolPermissionTier.TIER_B_CONFIRM, SarahToolRegistry.find("github_build")!!.tier)
        assertEquals(ToolPermissionTier.TIER_A_AUTO, SarahToolRegistry.find("github_runs")!!.tier)
        val valid = SarahToolRegistry.validateJsonCall(
            """{"tool":"github_build","args":{"repo":"octo/app","workflow":"android.yml","ref":"main"}}"""
        )
        assertTrue(valid is ToolValidationResult.Valid)
        val missingWorkflow = SarahToolRegistry.validateJsonCall(
            """{"tool":"github_build","args":{"repo":"octo/app"}}"""
        )
        assertTrue(missingWorkflow is ToolValidationResult.Invalid)
    }

    @Test
    fun schemaVersionWasBumpedForTheNewTools() {
        assertEquals("2.4.0", SarahToolRegistry.SCHEMA_VERSION)
    }
}
