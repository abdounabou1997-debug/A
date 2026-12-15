package com.example.ai.v2

import java.net.URLEncoder
import java.util.Locale

/** Pure helpers that build or validate the links the everyday task tools hand to Android. */
object TaskLinks {

    private val EXPLICIT_SCHEME = Regex("""^([a-zA-Z][a-zA-Z0-9+.\-]*):""")
    private val BARE_HOST = Regex("""^(?:[A-Za-z0-9](?:[A-Za-z0-9\-]*[A-Za-z0-9])?\.)+[A-Za-z]{2,}(?::\d{1,5})?(?:[/?#].*)?$""")
    private val EMAIL = Regex("""^[^@\s,;]+@[^@\s,;]+\.[^@\s,;]+$""")

    /**
     * Returns an http(s) URL for open_url, or null when the text is not a plain web link. Anything
     * with another scheme (javascript:, file:, intent:, content:, tel:, ...) is rejected.
     */
    fun normalizeWebUrl(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() } || text.length > 2000) return null
        val scheme = EXPLICIT_SCHEME.find(text)?.groupValues?.get(1)?.lowercase(Locale.US)
        if (scheme != null && !text.contains("://")) {
            // "example.com:8080/path" parses as a scheme; treat it as a bare host instead.
            return if (BARE_HOST.matches(text)) "https://$text" else null
        }
        if (scheme != null) {
            if (scheme != "http" && scheme != "https") return null
            val host = text.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
            return if (host.isNotEmpty() && !host.startsWith("@")) text else null
        }
        return if (BARE_HOST.matches(text)) "https://$text" else null
    }

    private fun travelMode(raw: String?): String = when (raw?.trim()?.lowercase(Locale.US)) {
        "walk", "walking", "foot", "on foot" -> "walking"
        "bike", "bicycle", "bicycling", "cycling" -> "bicycling"
        "transit", "bus", "train", "public transport", "public transit", "metro" -> "transit"
        else -> "driving"
    }

    /** Google Maps directions link; opens the Maps app when installed, or the browser otherwise. */
    fun navigationUrl(destination: String, mode: String?): String {
        val encoded = URLEncoder.encode(destination.trim(), "UTF-8")
        return "https://www.google.com/maps/dir/?api=1&destination=$encoded&travelmode=${travelMode(mode)}"
    }

    /** Splits "a@x.com, b@y.org" and returns the clean list, or null if any address looks invalid. */
    fun parseEmailAddresses(raw: String): List<String>? {
        val parts = raw.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty() || parts.size > 10) return null
        return if (parts.all { EMAIL.matches(it) }) parts else null
    }

    private val settingsActions = mapOf(
        "wifi" to "android.settings.WIFI_SETTINGS",
        "bluetooth" to "android.settings.BLUETOOTH_SETTINGS",
        "display" to "android.settings.DISPLAY_SETTINGS",
        "sound" to "android.settings.SOUND_SETTINGS",
        "battery" to "android.settings.BATTERY_SAVER_SETTINGS",
        "location" to "android.settings.LOCATION_SOURCE_SETTINGS",
        "accessibility" to "android.settings.ACCESSIBILITY_SETTINGS",
        "apps" to "android.settings.APPLICATION_SETTINGS",
        "storage" to "android.settings.INTERNAL_STORAGE_SETTINGS",
        "date" to "android.settings.DATE_SETTINGS",
        "language" to "android.settings.LOCALE_SETTINGS",
        "nfc" to "android.settings.NFC_SETTINGS",
        "airplane" to "android.settings.AIRPLANE_MODE_SETTINGS",
        "security" to "android.settings.SECURITY_SETTINGS",
        "settings" to "android.settings.SETTINGS"
    )

    private val settingsAliases = mapOf(
        "wi-fi" to "wifi", "internet" to "wifi", "network" to "wifi",
        "screen" to "display", "brightness" to "display",
        "volume" to "sound", "audio" to "sound",
        "battery saver" to "battery", "power" to "battery",
        "gps" to "location",
        "applications" to "apps", "app" to "apps",
        "time" to "date", "date and time" to "date", "clock" to "date",
        "languages" to "language", "locale" to "language",
        "airplane mode" to "airplane", "flight mode" to "airplane",
        "privacy" to "security", "lock screen" to "security",
        "main" to "settings", "general" to "settings"
    )

    /** "on"/"true"/"yes"/"1" -> true, "off"/"false"/"no"/"0" -> false, anything else -> null. */
    fun parseOnOff(raw: String?): Boolean? = when (raw?.trim()?.lowercase(Locale.US)) {
        "on", "true", "yes", "1", "enable", "enabled" -> true
        "off", "false", "no", "0", "disable", "disabled" -> false
        else -> null
    }

    /** Android settings action string for a spoken page name, or null if unsupported. */
    fun settingsAction(page: String): String? {
        val key = page.trim().lowercase(Locale.US)
        return settingsActions[settingsAliases[key] ?: key]
    }

    val supportedSettingsPages: Set<String> get() = settingsActions.keys
}
