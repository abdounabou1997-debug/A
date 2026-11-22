package com.example.core.security

import com.example.ai.PersonalityContextMode
import com.example.ai.SarahConversationalAction
import com.example.ai.SarahConversationalRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminAccessAndRouterTest {

    @Test
    fun adminAccessPolicy_allowsOnlyAbdessamadNaboulsi() {
        assertTrue(AdminAccessPolicy.isOwnerAdmin("Abdou.nabou.1997@gmail.com"))
        assertTrue(AdminAccessPolicy.isOwnerAdmin("abdou.nabou.1997@gmail.com"))
        assertTrue(AdminAccessPolicy.isOwnerAdmin("  ABDOU.NABOU.1997@GMAIL.COM  "))

        assertFalse(AdminAccessPolicy.isOwnerAdmin(null))
        assertFalse(AdminAccessPolicy.isOwnerAdmin(""))
        assertFalse(AdminAccessPolicy.isOwnerAdmin("guest@example.com"))
        assertFalse(AdminAccessPolicy.isOwnerAdmin("abdou.nabou.1997@gmail.com.evil.org"))
    }

    @Test
    fun conversationalRouter_routesNaturalLanguageAppControls() {
        assertEquals(SarahConversationalAction.OpenAdmin, SarahConversationalRouter.detectAction("open admin panel"))
        assertEquals(SarahConversationalAction.OpenMemory(5), SarahConversationalRouter.detectAction("Show my memory & D3 growth"))
        assertEquals(SarahConversationalAction.OpenCamera, SarahConversationalRouter.detectAction("Look around with camera"))
        assertEquals(SarahConversationalAction.OpenVoice, SarahConversationalRouter.detectAction("Talk to me"))
        assertEquals(
            SarahConversationalAction.SwitchContextMode(PersonalityContextMode.TECHNICAL_CODING),
            SarahConversationalRouter.detectAction("Switch to Technical Coding mode")
        )
        assertEquals(
            SarahConversationalAction.SetLocalOnlyMode(true),
            SarahConversationalRouter.detectAction("Enable Local-Only privacy mode")
        )
        assertEquals(
            SarahConversationalAction.SetLocalOnlyMode(false),
            SarahConversationalRouter.detectAction("Turn off local-only mode")
        )
        assertEquals(
            SarahConversationalAction.ExportKnowledgeGraph,
            SarahConversationalRouter.detectAction("Backup my knowledge graph")
        )
        assertEquals(
            SarahConversationalAction.ShareLastResponse,
            SarahConversationalRouter.detectAction("Share this")
        )
        // Normal questions and !terminal commands fall through to Sarah's brain
        assertNull(SarahConversationalRouter.detectAction("Explain Kotlin coroutines"))
        assertNull(SarahConversationalRouter.detectAction("!uname -a"))
    }
}
