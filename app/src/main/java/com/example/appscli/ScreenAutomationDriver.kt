package com.example.appscli

import com.example.controller.SarahControllerAccessibilityService
import java.util.Locale

data class DriverActionResult(
    val success: Boolean,
    val detail: String,
    val matchedNode: ScreenNodeInfo? = null
)

/**
 * Abstraction over Android AccessibilityService window inspection and touch/text actions
 * so Sarah Apps CLI can drive real device UI on phone and deterministic fakes in Robolectric tests.
 */
interface ScreenAutomationDriver {
    fun isServiceActive(): Boolean
    fun readScreen(): ScreenSnapshot?
    fun findTapTarget(selector: String, snapshot: ScreenSnapshot): ScreenNodeInfo?
    fun tap(selector: String, snapshot: ScreenSnapshot?): DriverActionResult
    fun typeText(text: String): DriverActionResult
    fun scroll(direction: String): DriverActionResult
    fun pressBack(): Boolean
    fun pressHome(): Boolean
}

object AccessibilityScreenAutomationDriver : ScreenAutomationDriver {

    override fun isServiceActive(): Boolean = SarahControllerAccessibilityService.isServiceActive

    override fun readScreen(): ScreenSnapshot? =
        SarahControllerAccessibilityService.activeInstance?.dumpActiveScreenSnapshot()

    override fun findTapTarget(selector: String, snapshot: ScreenSnapshot): ScreenNodeInfo? {
        val clean = selector.trim()
        if (clean.isEmpty()) return null

        // 1. Explicit node index (#3)
        if (clean.startsWith("#")) {
            val idx = clean.removePrefix("#").toIntOrNull()
            if (idx != null) return snapshot.nodes.firstOrNull { it.index == idx }
        }

        // 2. Explicit id:<viewId>
        if (clean.startsWith("id:", ignoreCase = true)) {
            val idQuery = clean.substring(3).trim()
            return snapshot.nodes.firstOrNull {
                val vid = it.viewId.orEmpty()
                vid.equals(idQuery, ignoreCase = true) ||
                    vid.substringAfterLast('/').equals(idQuery, ignoreCase = true) ||
                    vid.contains(idQuery, ignoreCase = true)
            }
        }

        // 3. Coordinate pair x,y -> locate enclosing node if any for safety inspection
        val coords = parseCoordinates(clean)
        if (coords != null) {
            val (x, y) = coords
            return snapshot.nodes.lastOrNull { n ->
                x in n.boundsLeft..n.boundsRight && y in n.boundsTop..n.boundsBottom
            }
        }

        val lower = clean.lowercase(Locale.US)
        // 4. Exact text / contentDescription match
        snapshot.nodes.firstOrNull { node ->
            node.text?.trim()?.lowercase(Locale.US) == lower ||
                node.contentDescription?.trim()?.lowercase(Locale.US) == lower
        }?.let { return it }

        // 5. Partial match prioritizing clickable nodes
        val clickableMatch = snapshot.nodes.firstOrNull { node ->
            node.clickable && (
                node.text?.contains(clean, ignoreCase = true) == true ||
                    node.contentDescription?.contains(clean, ignoreCase = true) == true
                )
        }
        if (clickableMatch != null) return clickableMatch

        return snapshot.nodes.firstOrNull { node ->
            node.text?.contains(clean, ignoreCase = true) == true ||
                node.contentDescription?.contains(clean, ignoreCase = true) == true ||
                node.viewId?.substringAfterLast('/')?.contains(clean, ignoreCase = true) == true
        }
    }

    override fun tap(selector: String, snapshot: ScreenSnapshot?): DriverActionResult {
        val service = SarahControllerAccessibilityService.activeInstance
            ?: return DriverActionResult(false, "Sarah Accessibility Service is not enabled.")
        return service.performCliTap(selector, snapshot)
    }

    override fun typeText(text: String): DriverActionResult {
        val service = SarahControllerAccessibilityService.activeInstance
            ?: return DriverActionResult(false, "Sarah Accessibility Service is not enabled.")
        return service.performCliType(text)
    }

    override fun scroll(direction: String): DriverActionResult {
        val service = SarahControllerAccessibilityService.activeInstance
            ?: return DriverActionResult(false, "Sarah Accessibility Service is not enabled.")
        return service.performCliScroll(direction)
    }

    override fun pressBack(): Boolean =
        SarahControllerAccessibilityService.activeInstance?.performCliBack() ?: false

    override fun pressHome(): Boolean =
        SarahControllerAccessibilityService.activeInstance?.performCliHome() ?: false

    fun parseCoordinates(raw: String): Pair<Int, Int>? {
        val match = Regex("""^\s*(\d{1,5})\s*,\s*(\d{1,5})\s*$""").matchEntire(raw) ?: return null
        val x = match.groupValues[1].toIntOrNull() ?: return null
        val y = match.groupValues[2].toIntOrNull() ?: return null
        return x to y
    }
}
