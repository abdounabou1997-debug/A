package com.example.ai.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskReflexesTest {

    private fun hit(text: String): TaskReflex {
        val r = TaskReflexes.match(text)
        assertNotNull("expected '$text' to match", r)
        return r!!
    }

    private fun miss(text: String) = assertNull("expected '$text' NOT to match", TaskReflexes.match(text))

    @Test
    fun flashlight() {
        assertEquals("on", hit("turn on the flashlight").args["enabled"])
        assertEquals("off", hit("Switch off my torch").args["enabled"])
        assertEquals("on", hit("flashlight on").args["enabled"])
        assertEquals("off", hit("please turn off the flash light").args["enabled"])
        miss("turn on the lights")
        miss("flashlight")
    }

    @Test
    fun navigate() {
        val r = hit("navigate to Casa Port station by bus")
        assertEquals("navigate", r.tool)
        assertEquals("Casa Port station", r.args["destination"])
        assertEquals("bus", r.args["mode"])
        assertEquals("the airport", hit("Hey Sarah, can you take me to the airport?").args["destination"])
        assertEquals("the train station", hit("how do I get to the train station").args["destination"])
        assertEquals("driving", hit("directions to Rabat").args["mode"])
    }

    @Test
    fun navigate_doesNotHijackOrdinarySentences() {
        miss("get me to understand recursion")
        miss("I want to navigate my feelings")
    }

    @Test
    fun email() {
        val r = hit("email bob@example.com about lunch saying see you at 1")
        assertEquals("compose_email", r.tool)
        assertEquals("bob@example.com", r.args["to"])
        assertEquals("lunch", r.args["subject"])
        assertEquals("see you at 1", r.args["body"])
        assertEquals("a@b.co", hit("send an email to a@b.co").args["to"])
        miss("write bob@example.com a poem")
    }

    @Test
    fun openUrl_andFilesAreNotUrls() {
        assertEquals("open_url", hit("open example.com").tool)
        assertEquals("https://x.org/a?b=1", hit("visit https://x.org/a?b=1").args["url"])
        miss("open report.pdf")
        miss("open gmail")
    }

    @Test
    fun settings() {
        assertEquals("wifi", hit("open wifi settings").args["page"])
        assertEquals("display", hit("show the display settings").args["page"])
        assertEquals("settings", hit("open settings").args["page"])
        miss("open gmail settings")
    }

    @Test
    fun calculator() {
        assertEquals("15% of 80", hit("what is 15% of 80").args["expression"])
        assertEquals("2+2", hit("what's 2+2?").args["expression"])
        assertEquals("3 * 4", hit("how much is 3 times 4").args["expression"])
        assertEquals("10 / 4", hit("what is 10 divided by 4").args["expression"])
        assertEquals("5 ^2", hit("what is 5 squared").args["expression"])
        miss("what is the capital of France")
        miss("what is pi")
        miss("what is 5")
    }

    @Test
    fun unitConversion() {
        val r = hit("convert 5 km to miles")
        assertEquals("convert_units", r.tool)
        assertEquals(mapOf("value" to "5", "from" to "km", "to" to "miles"), r.args)
        assertEquals("f", hit("100 f in c").args["from"])
        miss("5 days in Paris")
        miss("2 to 3")
    }

    @Test
    fun ciBuilds() {
        assertEquals("octo/app", hit("show me the latest builds for octo/app").args["repo"])
        assertEquals("github_runs", hit("build status for octo/app").tool)
        miss("check ci for my project")

        val ask = hit("start a build for octo/app")
        assertNotNull(ask.followUp)
        assertTrue(ask.followUp!!.contains("android.yml"))

        val go = hit("start a linux build on octo/app using android.yml on main")
        assertEquals("github_build", go.tool)
        assertEquals(mapOf("repo" to "octo/app", "workflow" to "android.yml", "ref" to "main"), go.args)
    }

    @Test
    fun calendarEvents() {
        val r = hit("schedule dentist tomorrow at 3pm for 1 hour")
        assertEquals("create_event", r.tool)
        assertEquals("dentist", r.args["title"])
        assertEquals("tomorrow at 3pm", r.args["when"])
        assertEquals("1 hour", r.args["duration"])

        val meeting = hit("add a meeting with Sam on friday at 2pm")
        assertEquals("with Sam", meeting.args["title"])
        assertEquals("on friday at 2pm", meeting.args["when"])

        assertEquals("dentist", hit("add dentist on 2026-12-20 14:00").args["title"])
        miss("schedule dentist")
        miss("add milk to my shopping list")
    }

    @Test
    fun ordinaryConversationFallsThroughToTheBrain() {
        listOf("tell me a joke", "how are you today", "what is the meaning of life", "good morning", "").forEach { miss(it) }
    }
}
