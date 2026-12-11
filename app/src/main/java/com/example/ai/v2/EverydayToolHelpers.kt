package com.example.ai.v2

import java.net.URI
import java.util.Locale

/** Pure helpers for the everyday system tools (navigate, compose_email, open_url). JVM-testable. */
object EverydayToolHelpers {

    private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    private val HAS_SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val BARE_DOMAIN = Regex("^[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+(:\\d+)?([/?#].*)?$")

    /** Splits "a@x.com, b@y.org; c@z.io" into valid addresses; anything that isn't an address is dropped. */
    fun parseEmailAddresses(raw: String?): List<String> =
        raw.orEmpty()
            .split(',', ';', ' ', '\n', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() && EMAIL.matches(it) }
            .distinct()

    /** Header values must be single-line. */
    fun singleLine(raw: String?): String =
        raw.orEmpty().replace('\r', ' ').replace('\n', ' ').trim()

    /**
     * Returns a safe http(s) URL, or null. A bare domain ("example.org/path") gets https://.
     * Any other scheme (javascript:, file:, intent:, content:, tel: ...) is rejected.
     */
    fun safeHttpUrl(raw: String?): String? {
        val text = raw.orEmpty().trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val candidate = when {
            HAS_SCHEME.containsMatchIn(text) -> {
                val scheme = text.substringBefore(':').lowercase(Locale.US)
                if (scheme != "http" && scheme != "https") return null
                text
            }
            BARE_DOMAIN.matches(text) -> "https://$text"
            else -> return null
        }
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US)
        if ((scheme != "http" && scheme != "https") || uri.host.isNullOrBlank()) return null
        return candidate
    }
}
