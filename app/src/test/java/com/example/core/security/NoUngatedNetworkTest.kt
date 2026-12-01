package com.example.core.security

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Static enforcement test ensuring raw networking, Firestore, Gemini AI, and WebView loading
 * APIs only exist in the NetworkGate-enforced allowlist, and no external CDN scripts or
 * unprovisioned Firebase auth methods appear in production code/assets.
 */
class NoUngatedNetworkTest {

    private val allowedNetworkAndWebViewFiles = setOf(
        "NetworkGate.kt",
        "GitHubService.kt",
        "OnionResearchAgent.kt",
        "WebResearchTool.kt",
        "SarahCloudRepository.kt",
        "FirestoreErrorHandler.kt",
        "SarahGeminiHybridBrain.kt",
        "OfflineAssetWebView.kt",
        "NeuralMemoryD3Dashboard.kt",
        "D3MemoryGrowthTrendsCard.kt",
        "QuantumMetricsCard.kt",
        "WorkspaceScreen.kt"
    )

    private val networkApiRegex = Regex(
        """\b(OkHttpClient|HttpURLConnection|FirebaseFirestore)\b|Firebase\.ai\b|\bfirebase\.ai\b|\bURL\s*\(|\bloadUrl\s*\(|\bloadDataWithBaseURL\s*\("""
    )

    private fun resolveMainRoot(): File {
        val candidates = listOf(
            File("app/src/main"),
            File("src/main"),
            File("../app/src/main")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate src/main directory from ${File(".").absolutePath}")
    }

    @Test
    fun allRawNetworkFirestoreGeminiAndWebViewCallsStayInAllowlist() {
        val mainDir = resolveMainRoot()
        val javaDir = File(mainDir, "java")
        val violations = mutableListOf<String>()

        javaDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                if (file.name in allowedNetworkAndWebViewFiles) return@forEach
                val lines = file.readLines()
                lines.forEachIndexed { idx, line ->
                    if (networkApiRegex.containsMatchIn(line)) {
                        violations.add("${file.relativeTo(mainDir)}:${idx + 1}: ${line.trim()}")
                    }
                }
            }

        assertTrue(
            "Ungated network/Firebase/WebView usage detected outside allowlist:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun noExternalCdnLinksOrForbiddenAuthMethodsInMainSourcesOrAssets() {
        val mainDir = resolveMainRoot()
        // Anonymous sign-in stays forbidden (guest mode is intentionally omitted). Email/password was
        // allowed on request (see EmailAuth.kt); it needs the Email/Password provider enabled in
        // Firebase Authentication.
        val forbiddenRegex = Regex("""cdn\.jsdelivr\.net|signInAnonymously\s*\(""")
        val violations = mutableListOf<String>()

        mainDir.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "html", "js", "xml") }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    if (forbiddenRegex.containsMatchIn(line)) {
                        violations.add("${file.relativeTo(mainDir)}:${idx + 1}: ${line.trim()}")
                    }
                }
            }

        assertTrue(
            "Forbidden CDN or anonymous-auth calls detected:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }
}
