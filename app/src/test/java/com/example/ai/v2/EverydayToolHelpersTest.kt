package com.example.ai.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EverydayToolHelpersTest {

    @Test
    fun emailAddresses_areSplitValidatedAndDeduplicated() {
        assertEquals(
            listOf("a@x.com", "b@y.org", "c@z.io"),
            EverydayToolHelpers.parseEmailAddresses("a@x.com, b@y.org; c@z.io a@x.com")
        )
    }

    @Test
    fun emailAddresses_dropAnythingThatIsNotAnAddress() {
        assertTrue(EverydayToolHelpers.parseEmailAddresses("not an email").isEmpty())
        assertTrue(EverydayToolHelpers.parseEmailAddresses("a@b").isEmpty())
        assertTrue(EverydayToolHelpers.parseEmailAddresses(null).isEmpty())
        assertTrue(EverydayToolHelpers.parseEmailAddresses("").isEmpty())
    }

    @Test
    fun singleLine_removesLineBreaksSoHeadersCannotBeInjected() {
        val cleaned = EverydayToolHelpers.singleLine("Re: hi\r\nBcc: evil@x.com")
        assertFalse(cleaned.contains('\n'))
        assertFalse(cleaned.contains('\r'))
        assertEquals("", EverydayToolHelpers.singleLine(null))
    }

    @Test
    fun safeHttpUrl_acceptsHttpAndHttps() {
        assertEquals("https://example.org/a?b=1", EverydayToolHelpers.safeHttpUrl("https://example.org/a?b=1"))
        assertEquals("http://example.org", EverydayToolHelpers.safeHttpUrl("http://example.org"))
        assertEquals("HTTP://Example.org", EverydayToolHelpers.safeHttpUrl("HTTP://Example.org"))
    }

    @Test
    fun safeHttpUrl_addsHttpsToBareDomains() {
        assertEquals("https://example.org", EverydayToolHelpers.safeHttpUrl("example.org"))
        assertEquals("https://example.org/path?q=1", EverydayToolHelpers.safeHttpUrl("example.org/path?q=1"))
    }

    @Test
    fun safeHttpUrl_rejectsEveryOtherScheme() {
        listOf(
            "javascript:alert(1)", "file:///etc/passwd", "intent://x#Intent;end", "tel:+15551234",
            "content://media/1", "ftp://example.org", "data:text/html,hi"
        ).forEach { assertNull("expected '$it' to be rejected", EverydayToolHelpers.safeHttpUrl(it)) }
    }

    @Test
    fun safeHttpUrl_rejectsJunk() {
        listOf("", "   ", "localhost", "not a url", "http://exa mple.org", "https://").forEach {
            assertNull("expected '$it' to be rejected", EverydayToolHelpers.safeHttpUrl(it))
        }
        assertNull(EverydayToolHelpers.safeHttpUrl(null))
    }
}
