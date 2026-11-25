package com.example.integrations

import com.example.ai.CognitiveExpert
import com.example.ai.InferenceResult
import com.example.ai.ModelWorkspaceMetrics
import com.example.ai.SarahNeuralEngine
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class CodeSymbolSummary(
    val language: String,
    val packageOrModule: String,
    val imports: List<String>,
    val types: List<String>,
    val functions: List<String>,
    val totalLines: Int,
    val nonBlankLines: Int,
    val todoCount: Int,
    val complexityHints: List<String>
)

data class RepositoryBrowseSnapshot(
    val owner: String,
    val repo: String,
    val path: String,
    val repoMetadata: GitHubRepoDto?,
    val entries: List<GitHubContentDto>,
    val triplesLearned: Int,
    val summaryText: String,
    val latencyMs: Long
)

data class RepositoryFileAnalysis(
    val owner: String,
    val repo: String,
    val path: String,
    val branch: String,
    val content: String,
    val symbols: CodeSymbolSummary,
    val contextNotes: List<String>,
    val inference: InferenceResult,
    val triplesLearned: Int,
    val hebbianStepsAfter: Long,
    val lossBefore: Float,
    val lossAfter: Float,
    val metricsAfter: ModelWorkspaceMetrics?,
    val summaryReport: String,
    val latencyMs: Long
)

/**
 * Context-aware GitHub repository browser, retriever, and structural code analyzer
 * feeding repository architecture, symbol dependencies, and source context into [SarahNeuralEngine].
 */
class GitHubIntegrationTool(
    private val gitHubService: GitHubService = GitHubService()
) {

    suspend fun verifyToken(token: String): Result<GitHubUserDto> {
        if (!NetworkGate.shared.checkAllowed(NetworkFeature.GITHUB)) {
            return Result.failure(NetworkGate.LocalOnlyBlockedException("GitHub API blocked: Local-Only Privacy Mode is active."))
        }
        return gitHubService.verifyToken(token)
    }

    suspend fun listMyRepos(token: String): Result<List<GitHubRepoDto>> {
        if (!NetworkGate.shared.checkAllowed(NetworkFeature.GITHUB)) {
            return Result.failure(NetworkGate.LocalOnlyBlockedException("GitHub API blocked: Local-Only Privacy Mode is active."))
        }
        return gitHubService.listMyRepos(token)
    }

    suspend fun searchRepositories(query: String, token: String? = null): Result<List<GitHubRepoDto>> {
        if (!NetworkGate.shared.checkAllowed(NetworkFeature.GITHUB)) {
            return Result.failure(NetworkGate.LocalOnlyBlockedException("GitHub API blocked: Local-Only Privacy Mode is active."))
        }
        return gitHubService.searchRepos(query, token)
    }

    /**
     * Browses a GitHub repository directory, fetches optional repo metadata, builds a
     * tree manifest, and optionally distills repository architecture facts into [neuralEngine].
     */
    suspend fun browseRepositoryTree(
        owner: String,
        repo: String,
        path: String = "",
        token: String? = null,
        neuralEngine: SarahNeuralEngine? = null
    ): Result<RepositoryBrowseSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            NetworkGate.shared.requireAllowed(NetworkFeature.GITHUB)
            val startMs = System.currentTimeMillis()
            val cleanOwner = owner.trim()
            val cleanRepo = repo.trim()
            require(cleanOwner.isNotBlank() && cleanRepo.isNotBlank()) {
                "Repository owner and name must not be blank."
            }

            val metadata = gitHubService.getRepoMetadata(cleanOwner, cleanRepo, token).getOrNull()
            val entries = gitHubService.listDirectory(cleanOwner, cleanRepo, path.trim('/'), token).getOrThrow()

            val dirCount = entries.count { it.type == "dir" }
            val fileCount = entries.count { it.type != "dir" }
            val topEntries = entries.take(12).joinToString(", ") {
                if (it.type == "dir") "${it.name}/" else it.name
            }

            val summaryText = buildString {
                appendLine("Repository `$cleanOwner/$cleanRepo` @ /${path.trim('/')}")
                metadata?.let { meta ->
                    val lang = meta.language ?: "Multi-language"
                    appendLine("Language: $lang • ★ ${meta.stars} • Branch: ${meta.defaultBranch}")
                    if (!meta.description.isNullOrBlank()) {
                        appendLine("Description: ${meta.description}")
                    }
                }
                appendLine("Directory snapshot: $dirCount folders, $fileCount files ($topEntries)")
            }.trim()

            var triplesLearned = 0
            if (neuralEngine != null) {
                neuralEngine.ensureInitialized()
                val subject = sanitizeSubject(cleanRepo)
                val primaryLang = metadata?.language ?: inferLanguageFromEntries(entries)
                val manifestCorpus = buildString {
                    if (primaryLang.isNotBlank()) {
                        appendLine("$subject uses $primaryLang source architecture.")
                    }
                    if (topEntries.isNotBlank()) {
                        appendLine("$subject stores ${truncateAtWordBoundary(topEntries, 78)}.")
                    }
                    metadata?.description?.takeIf { it.isNotBlank() }?.let { desc ->
                        appendLine("$subject builds ${truncateAtWordBoundary(desc.replace(Regex("[.!?\\n]+"), " "), 78)}.")
                    }
                }.trim()
                if (manifestCorpus.isNotBlank()) {
                    triplesLearned = neuralEngine.learnFromText(manifestCorpus, source = "github")
                    neuralEngine.triggerHebbianLearning(
                        text = "github repository $cleanOwner/$cleanRepo $primaryLang $topEntries".take(360),
                        expert = CognitiveExpert.CODING_GITHUB,
                        reward = 0.78f
                    )
                }
            }

            RepositoryBrowseSnapshot(
                owner = cleanOwner,
                repo = cleanRepo,
                path = path.trim('/'),
                repoMetadata = metadata,
                entries = entries,
                triplesLearned = triplesLearned,
                summaryText = summaryText,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            )
        }
    }

    /**
     * Retrieves a specific file from [owner]/[repo], inspects sibling files in the parent
     * directory for cross-file architectural context, extracts code symbols/dependencies,
     * and runs context-aware inference + Knowledge Graph + Hebbian/MLP refinement in [neuralEngine].
     */
    suspend fun retrieveAndAnalyzeFile(
        owner: String,
        repo: String,
        path: String,
        token: String? = null,
        neuralEngine: SarahNeuralEngine,
        siblingContext: List<String> = emptyList(),
        queryContext: String? = null,
        branch: String = "main",
        triggerTraining: Boolean = true
    ): Result<RepositoryFileAnalysis> = withContext(Dispatchers.IO) {
        runCatching {
            NetworkGate.shared.requireAllowed(NetworkFeature.GITHUB)
            val startMs = System.currentTimeMillis()
            val cleanOwner = owner.trim()
            val cleanRepo = repo.trim()
            val cleanPath = path.trim('/')
            require(cleanOwner.isNotBlank() && cleanRepo.isNotBlank() && cleanPath.isNotBlank()) {
                "Repository owner, repo, and file path are required."
            }

            val (_, decodedContent) = gitHubService.readFile(cleanOwner, cleanRepo, cleanPath, token).getOrThrow()
            val symbols = extractCodeSymbols(cleanPath, decodedContent)

            val resolvedContext = if (siblingContext.isNotEmpty()) {
                siblingContext
            } else {
                val parentDir = cleanPath.substringBeforeLast('/', "")
                gitHubService.listDirectory(cleanOwner, cleanRepo, parentDir, token)
                    .getOrNull()
                    ?.filter { it.path != cleanPath }
                    ?.take(8)
                    ?.map { entry -> if (entry.type == "dir") "${entry.name}/" else entry.name }
                    .orEmpty()
            }

            neuralEngine.ensureInitialized()
            val metricsBefore = runCatching { neuralEngine.getMetrics() }.getOrNull()
            val lossBefore = metricsBefore?.lastTrainingLoss ?: 0f

            val corpus = buildKnowledgeCorpus(
                repo = cleanRepo,
                path = cleanPath,
                symbols = symbols,
                siblingContext = resolvedContext,
                sourceCode = decodedContent
            )
            val triplesLearned = neuralEngine.learnFromText(corpus, source = "github")

            val neuralPrompt = buildNeuralAnalysisPrompt(
                owner = cleanOwner,
                repo = cleanRepo,
                path = cleanPath,
                symbols = symbols,
                siblingContext = resolvedContext,
                queryContext = queryContext,
                codeExcerpt = decodedContent.take(1200)
            )
            val inference = neuralEngine.processInput(neuralPrompt)

            val hebbTelemetry = neuralEngine.triggerHebbianLearning(
                text = neuralPrompt.take(400),
                expert = CognitiveExpert.CODING_GITHUB,
                reward = 0.90f
            )

            var lossAfter = lossBefore
            if (triggerTraining) {
                lossAfter = neuralEngine.updateWeights(
                    input = neuralPrompt.take(280),
                    targetExpert = CognitiveExpert.CODING_GITHUB,
                    positive = true
                )
            }
            val metricsAfter = runCatching { neuralEngine.getMetrics() }.getOrNull()
            val latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

            val summaryReport = buildSummaryReport(
                owner = cleanOwner,
                repo = cleanRepo,
                path = cleanPath,
                symbols = symbols,
                contextNotes = resolvedContext,
                inference = inference,
                triplesLearned = triplesLearned,
                hebbianSteps = hebbTelemetry.stepsTotal
            )

            RepositoryFileAnalysis(
                owner = cleanOwner,
                repo = cleanRepo,
                path = cleanPath,
                branch = branch,
                content = decodedContent,
                symbols = symbols,
                contextNotes = resolvedContext,
                inference = inference,
                triplesLearned = triplesLearned,
                hebbianStepsAfter = hebbTelemetry.stepsTotal,
                lossBefore = lossBefore,
                lossAfter = lossAfter,
                metricsAfter = metricsAfter,
                summaryReport = summaryReport,
                latencyMs = latencyMs
            )
        }
    }

    /**
     * Browses [owner]/[repo] root directory, selects the highest-signal source or specification file
     * matching [queryContext], and feeds full context-aware analysis into [neuralEngine].
     */
    suspend fun analyzeRepositoryContext(
        owner: String,
        repo: String,
        token: String? = null,
        queryContext: String? = null,
        neuralEngine: SarahNeuralEngine
    ): Result<RepositoryFileAnalysis> = withContext(Dispatchers.IO) {
        runCatching {
            NetworkGate.shared.requireAllowed(NetworkFeature.GITHUB)
            val browse = browseRepositoryTree(
                owner = owner,
                repo = repo,
                path = "",
                token = token,
                neuralEngine = neuralEngine
            ).getOrThrow()

            val targetFile = pickRepresentativeFile(browse.entries, queryContext)
                ?: error("No readable files found in $owner/$repo root directory.")

            val siblingLabels = browse.entries
                .filter { it.path != targetFile.path }
                .take(8)
                .map { if (it.type == "dir") "${it.name}/" else it.name }

            retrieveAndAnalyzeFile(
                owner = owner,
                repo = repo,
                path = targetFile.path,
                token = token,
                neuralEngine = neuralEngine,
                siblingContext = siblingLabels,
                queryContext = queryContext,
                branch = browse.repoMetadata?.defaultBranch ?: "main"
            ).getOrThrow()
        }
    }

    internal fun extractCodeSymbols(fileName: String, sourceCode: String): CodeSymbolSummary {
        val lines = sourceCode.lines()
        val nonBlank = lines.count { it.isNotBlank() }
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val language = when (ext) {
            "kt", "kts" -> "Kotlin"
            "java" -> "Java"
            "py" -> "Python"
            "ts", "tsx" -> "TypeScript"
            "js", "jsx", "mjs" -> "JavaScript"
            "rs" -> "Rust"
            "go" -> "Go"
            "xml" -> "XML"
            "md" -> "Markdown"
            "json" -> "JSON"
            "yaml", "yml" -> "YAML"
            else -> "Source"
        }

        val packageMatch = Regex("^\\s*(?:package|module|namespace)\\s+([A-Za-z0-9_.:]+)", RegexOption.MULTILINE)
            .find(sourceCode)
        val packageOrModule = packageMatch?.groupValues?.get(1).orEmpty()

        val imports = Regex("^\\s*(?:import|from|use|require)\\s+([^\\n;]+)", RegexOption.MULTILINE)
            .findAll(sourceCode)
            .map { it.groupValues[1].trim().removeSuffix(";").substringBefore(" as ").trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(12)
            .toList()

        val types = Regex("\\b(?:data\\s+class|sealed\\s+interface|sealed\\s+class|enum\\s+class|class|interface|object|struct|trait|protocol)\\s+([A-Za-z0-9_]+)")
            .findAll(sourceCode)
            .map { it.groupValues[1] }
            .distinct()
            .take(14)
            .toList()

        val functions = Regex("\\b(?:suspend\\s+)?(?:fun|def|fn|func|function)\\s+([A-Za-z0-9_]+)")
            .findAll(sourceCode)
            .map { it.groupValues[1] }
            .distinct()
            .take(18)
            .toList()

        val todos = lines.count {
            it.contains("TODO", ignoreCase = true) || it.contains("FIXME", ignoreCase = true)
        }

        val hints = mutableListOf<String>()
        if (sourceCode.contains("suspend fun") || sourceCode.contains("CoroutineScope") || sourceCode.contains("async def")) {
            hints.add("Coroutines/Async")
        }
        if (sourceCode.contains("StateFlow") || sourceCode.contains("Flow<") || sourceCode.contains("MutableStateFlow")) {
            hints.add("Reactive Flow")
        }
        if (sourceCode.contains("@Composable") || sourceCode.contains("Modifier.")) {
            hints.add("Jetpack Compose UI")
        }
        if (sourceCode.contains("@Entity") || sourceCode.contains("@Dao") ||
            sourceCode.contains("androidx.room.") || sourceCode.contains("RoomDatabase") ||
            sourceCode.contains("SELECT ")
        ) {
            hints.add("SQLite/Persistence")
        }
        if (sourceCode.contains("Retrofit") || sourceCode.contains("OkHttp") || sourceCode.contains("@GET") || sourceCode.contains("fetch(")) {
            hints.add("Network/HTTP API")
        }
        if (sourceCode.contains("@Test") || fileName.contains("Test.", ignoreCase = true)) {
            hints.add("Test Suite")
        }

        return CodeSymbolSummary(
            language = language,
            packageOrModule = packageOrModule,
            imports = imports,
            types = types,
            functions = functions,
            totalLines = lines.size,
            nonBlankLines = nonBlank,
            todoCount = todos,
            complexityHints = hints.distinct()
        )
    }

    private fun pickRepresentativeFile(
        entries: List<GitHubContentDto>,
        queryContext: String?
    ): GitHubContentDto? {
        val files = entries.filter { it.type != "dir" && it.size in 1L..120_000L }
        if (files.isEmpty()) return null
        val queryTokens = queryContext.orEmpty()
            .lowercase(Locale.US)
            .split(Regex("[^a-z0-9_]+"))
            .filter { it.length >= 3 }

        return files.maxByOrNull { f ->
            val lower = f.name.lowercase(Locale.US)
            var score = 0
            if (queryTokens.any { tok -> lower.contains(tok) }) score += 50
            when {
                lower.endsWith(".kt") || lower.endsWith(".java") || lower.endsWith(".py") ||
                    lower.endsWith(".ts") || lower.endsWith(".rs") || lower.endsWith(".go") -> score += 30
                lower == "readme.md" -> score += 20
                lower.endsWith(".gradle.kts") || lower == "package.json" || lower == "cargo.toml" -> score += 15
            }
            score
        }
    }

    private fun buildKnowledgeCorpus(
        repo: String,
        path: String,
        symbols: CodeSymbolSummary,
        siblingContext: List<String>,
        sourceCode: String
    ): String = buildString {
        val fileStem = path.substringAfterLast('/').substringBeforeLast('.')
        val subject = sanitizeSubject(fileStem.ifBlank { repo })
        val primaryDep = symbols.imports.take(2).joinToString(", ")
            .ifBlank { symbols.complexityHints.firstOrNull().orEmpty() }
            .ifBlank { symbols.language }
        if (subject.length >= 2 && primaryDep.length >= 4) {
            appendLine("$subject uses ${truncateAtWordBoundary(primaryDep, 78)}.")
        }
        val repoSubj = sanitizeSubject(repo)
        if (repoSubj.length >= 2) {
            appendLine("$repoSubj stores ${truncateAtWordBoundary(path, 78)}.")
        }
        val primaryType = symbols.types.firstOrNull()?.let { sanitizeSubject(it) }
        val fnNames = symbols.functions.take(4).joinToString(", ")
        if (!primaryType.isNullOrBlank() && primaryType.length >= 2 && fnNames.length >= 4) {
            appendLine("$primaryType implements ${truncateAtWordBoundary(fnNames, 78)}.")
        }
        if (siblingContext.isNotEmpty() && subject.length >= 2) {
            appendLine("$subject connects ${truncateAtWordBoundary(siblingContext.take(4).joinToString(", "), 78)}.")
        }
        // Also pass comment lines & prose so natural statements extract cleanly
        sourceCode.lines()
            .asSequence()
            .map { it.trim().removePrefix("//").removePrefix("*").removePrefix("#").trim() }
            .filter { it.length >= 16 }
            .take(18)
            .forEach { appendLine(it) }
    }.trim().take(4800)

    private fun buildNeuralAnalysisPrompt(
        owner: String,
        repo: String,
        path: String,
        symbols: CodeSymbolSummary,
        siblingContext: List<String>,
        queryContext: String?,
        codeExcerpt: String
    ): String = buildString {
        if (!queryContext.isNullOrBlank()) {
            append(queryContext.trim())
            append(" | ")
        }
        append("github repo code analysis $owner/$repo $path ${symbols.language} ")
        if (symbols.packageOrModule.isNotBlank()) append("package ${symbols.packageOrModule} ")
        if (symbols.types.isNotEmpty()) append("classes ${symbols.types.joinToString(" ")} ")
        if (symbols.functions.isNotEmpty()) append("functions ${symbols.functions.joinToString(" ")} ")
        if (symbols.imports.isNotEmpty()) append("imports ${symbols.imports.take(6).joinToString(" ")} ")
        if (symbols.complexityHints.isNotEmpty()) append("patterns ${symbols.complexityHints.joinToString(" ")} ")
        if (siblingContext.isNotEmpty()) append("siblings ${siblingContext.take(6).joinToString(" ")} ")
        append(codeExcerpt.replace(Regex("\\s+"), " ").take(750))
    }.trim()

    private fun buildSummaryReport(
        owner: String,
        repo: String,
        path: String,
        symbols: CodeSymbolSummary,
        contextNotes: List<String>,
        inference: InferenceResult,
        triplesLearned: Int,
        hebbianSteps: Long
    ): String = buildString {
        appendLine("Context-Aware Analysis — `$owner/$repo/$path` (${symbols.language}):")
        appendLine("• Lines: ${symbols.totalLines} total (${symbols.nonBlankLines} active) | Expert: ${inference.expert.label} (${(inference.confidence * 100).toInt()}%)")
        if (symbols.packageOrModule.isNotBlank()) appendLine("• Module/Pkg: ${symbols.packageOrModule}")
        if (symbols.types.isNotEmpty()) appendLine("• Types: ${symbols.types.joinToString(", ")}")
        if (symbols.functions.isNotEmpty()) appendLine("• Functions: ${symbols.functions.take(10).joinToString(", ")}")
        if (symbols.imports.isNotEmpty()) appendLine("• Dependencies: ${symbols.imports.take(6).joinToString(", ")}")
        if (symbols.complexityHints.isNotEmpty()) appendLine("• Architectural Signals: ${symbols.complexityHints.joinToString(" • ")}")
        if (contextNotes.isNotEmpty()) appendLine("• Sibling Context: ${contextNotes.take(6).joinToString(", ")}")
        if (symbols.todoCount > 0) appendLine("• Pending TODO/FIXME markers: ${symbols.todoCount}")
        append("• Neural Refinement: +$triplesLearned KG triples | Hebbian step #$hebbianSteps")
    }.trim()

    private fun inferLanguageFromEntries(entries: List<GitHubContentDto>): String {
        val names = entries.map { it.name.lowercase(Locale.US) }
        return when {
            names.any { it.endsWith(".kt") || it.endsWith(".kts") } -> "Kotlin"
            names.any { it.endsWith(".java") } -> "Java"
            names.any { it.endsWith(".py") } -> "Python"
            names.any { it.endsWith(".ts") || it.endsWith(".tsx") } -> "TypeScript"
            names.any { it.endsWith(".rs") } -> "Rust"
            names.any { it.endsWith(".go") } -> "Go"
            else -> "Software"
        }
    }

    private fun sanitizeSubject(raw: String): String {
        val cleaned = raw
            .replace(Regex("[^A-Za-z0-9_\\- ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val bounded = truncateAtWordBoundary(cleaned, 26)
        return if (bounded.length >= 2) bounded else "Code module"
    }

    private fun truncateAtWordBoundary(input: String, maxLen: Int): String {
        val trimmed = input.trim()
        if (trimmed.length <= maxLen) return trimmed
        val cut = trimmed.substring(0, maxLen)
        val lastSpace = cut.lastIndexOf(' ')
        return if (lastSpace >= 4) cut.substring(0, lastSpace).trim() else cut.trim()
    }
}
