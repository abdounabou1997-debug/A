package com.example.integrations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnionResearchAgentTest {

    @Test
    fun normalizeAndValidateOnionUrl_allowsValidOnionAndRejectsClearnet() {
        val v3Host = "a".repeat(56) + ".onion"
        val normalized = OnionResearchAgent.normalizeAndValidateOnionUrl(v3Host)
        assertEquals("http://$v3Host", normalized)

        assertNotNull(
            OnionResearchAgent.normalizeAndValidateOnionUrl("https://$v3Host/research/crypto")
        )
        // Clearnet domains must be rejected in Shadow .onion mode
        assertNull(OnionResearchAgent.normalizeAndValidateOnionUrl("https://example.com"))
        assertNull(OnionResearchAgent.normalizeAndValidateOnionUrl("http://google.com/onion"))
        assertNull(OnionResearchAgent.normalizeAndValidateOnionUrl("not-a-valid-url"))
    }

    @Test
    fun sanitizeAndExtract_stripsScriptsAndExtractsSafeFactsAndSkills() {
        val html = """
            <html>
              <head>
                <title>Tor Cryptography Research Archive</title>
                <script>alert('xss')</script>
              </head>
              <body>
                <iframe src="http://tracker.example"></iframe>
                <h1>Zero-Knowledge Privacy Cryptography</h1>
                <p>Modern onion routing relies on layered encryption and Tor SOCKS5 circuits to preserve anonymity.</p>
                <p>Open source archive protocols enable decentralized research and Linux systems hardening.</p>
              </body>
            </html>
        """.trimIndent()

        val report = OnionResearchAgent.sanitizeAndExtract(
            url = "http://${"b".repeat(56)}.onion/archive",
            rawHtml = html,
            fetchMs = 42L,
            proxyUsed = "SOCKS5 127.0.0.1:9050"
        )

        assertTrue(report.safetyChecksPassed)
        assertEquals("Tor Cryptography Research Archive", report.title)
        assertFalse(report.summary.contains("alert"))
        assertTrue(report.extractedFacts.size >= 2)
        assertTrue(report.extractedSkills.any { it.name == "Privacy Cryptography" })
        assertTrue(report.extractedSkills.any { it.name == "Onion Routing Hygiene" })
    }

    @Test
    fun sanitizeAndExtract_blocksUnsafeContent() {
        val unsafeHtml = """
            <html>
              <head><title>Blocked Page</title></head>
              <body><p>Download this ransomware and exploit kit right now.</p></body>
            </html>
        """.trimIndent()

        val report = OnionResearchAgent.sanitizeAndExtract(
            url = "http://${"c".repeat(56)}.onion/bad",
            rawHtml = unsafeHtml,
            fetchMs = 15L,
            proxyUsed = "SOCKS5 127.0.0.1:9050"
        )

        assertFalse(report.safetyChecksPassed)
        assertTrue(report.extractedFacts.isEmpty())
        assertTrue(report.extractedSkills.isEmpty())
    }
}
