package com.example.integrations

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class FileModifyMode {
    APPEND,
    PREPEND,
    REPLACE_ALL,
    FIND_REPLACE
}

data class SarahFileArtifact(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String,
    val sourceUri: String? = null,
    val previewText: String = "",
    val formatBadge: String = fileName.substringAfterLast('.', "FILE").uppercase(Locale.US).take(6),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class FileReadSummary(
    val artifact: SarahFileArtifact,
    val fullText: String?,
    val summaryNarrative: String
)

/**
 * Universal zero-permission File Studio for Sarah AI.
 * Supports reading, generating, modifying, copying, exporting (SAF), and sharing
 * all kinds of files (TXT, MD, JSON, CSV, HTML, XML, Kotlin/Python/JS code, PDF, PNG/JPG, ZIP, and arbitrary binaries)
 * using Android Storage Access Framework & FileProvider.
 */
class SarahFileStudio(private val context: Context) {

    private val workspaceDir: File
        get() = File(context.filesDir, "sarah_files").apply { if (!exists()) mkdirs() }

    fun listWorkspaceFiles(): List<SarahFileArtifact> {
        val files = workspaceDir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }
            ?: return emptyList()
        return files.map { file ->
            val mime = guessMimeType(file.name)
            val preview = buildLocalFilePreview(file, mime)
            SarahFileArtifact(
                id = "file_${file.name.hashCode()}_${file.lastModified()}",
                fileName = file.name,
                mimeType = mime,
                sizeBytes = file.length(),
                localPath = file.absolutePath,
                previewText = preview,
                updatedAtMs = file.lastModified()
            )
        }
    }

    fun findWorkspaceFile(hint: String?): SarahFileArtifact? {
        val all = listWorkspaceFiles()
        if (all.isEmpty()) return null
        val cleanHint = hint?.trim()?.lowercase(Locale.US)
        if (cleanHint.isNullOrBlank()) return all.first()
        return all.firstOrNull { it.fileName.lowercase(Locale.US) == cleanHint }
            ?: all.firstOrNull { it.fileName.lowercase(Locale.US).contains(cleanHint) }
            ?: all.firstOrNull { it.formatBadge.lowercase(Locale.US) == cleanHint }
            ?: all.first()
    }

    suspend fun readFromUri(uri: Uri): Result<FileReadSummary> = withContext(Dispatchers.IO) {
        runCatching {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "imported_file"
            var sizeBytes = 0L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                }
            }

            val safeName = sanitizeFileName(displayName)
            val mime = context.contentResolver.getType(uri) ?: guessMimeType(safeName)
            val localCopy = File(workspaceDir, safeName)

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(localCopy).use { output ->
                    input.copyTo(output)
                }
            } ?: error("Unable to open file stream for $safeName")

            val actualSize = localCopy.length().coerceAtLeast(sizeBytes)
            val inspection = inspectLocalFile(localCopy, mime)
            val artifact = SarahFileArtifact(
                fileName = localCopy.name,
                mimeType = mime,
                sizeBytes = actualSize,
                localPath = localCopy.absolutePath,
                sourceUri = uri.toString(),
                previewText = inspection.preview,
                updatedAtMs = localCopy.lastModified()
            )
            FileReadSummary(
                artifact = artifact,
                fullText = inspection.fullText,
                summaryNarrative = inspection.narrative
            )
        }
    }

    suspend fun generateFile(
        requestedName: String,
        bodyContent: String,
        formatExt: String? = null
    ): Result<SarahFileArtifact> = withContext(Dispatchers.IO) {
        runCatching {
            val ext = (formatExt?.lowercase(Locale.US)?.removePrefix(".")
                ?: requestedName.substringAfterLast('.', "").lowercase(Locale.US))
                .ifBlank { "txt" }
            val base = requestedName.substringBeforeLast('.').ifBlank {
                "sarah_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}"
            }
            val safeName = sanitizeFileName("$base.$ext")
            val target = File(workspaceDir, safeName)

            when (ext) {
                "pdf" -> renderPdfFile(target, base, bodyContent)
                "png", "jpg", "jpeg" -> renderUhdImageFile(target, base, bodyContent, ext == "png")
                "zip" -> renderZipFile(target, base, bodyContent)
                else -> target.writeText(bodyContent, Charsets.UTF_8)
            }

            val mime = guessMimeType(target.name)
            SarahFileArtifact(
                fileName = target.name,
                mimeType = mime,
                sizeBytes = target.length(),
                localPath = target.absolutePath,
                previewText = buildLocalFilePreview(target, mime),
                updatedAtMs = target.lastModified()
            )
        }
    }

    suspend fun modifyFile(
        fileNameHint: String?,
        mode: FileModifyMode,
        newContent: String,
        findText: String = "",
        replaceText: String = ""
    ): Result<SarahFileArtifact> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = findWorkspaceFile(fileNameHint)
                ?: error("No file found matching '${fileNameHint ?: "latest"}'. Create or open a file first.")
            val file = File(existing.localPath)
            if (!file.exists()) error("File ${existing.fileName} is no longer on disk.")

            val ext = file.extension.lowercase(Locale.US)
            if (ext == "pdf") {
                val baseTitle = file.nameWithoutExtension
                val merged = if (mode == FileModifyMode.APPEND) {
                    "${existing.previewText}\n\n$newContent".trim()
                } else {
                    newContent
                }
                renderPdfFile(file, baseTitle, merged)
            } else if (isTextLike(existing.mimeType, existing.fileName)) {
                val current = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
                val updated = when (mode) {
                    FileModifyMode.APPEND -> if (current.isBlank()) newContent else "$current\n$newContent"
                    FileModifyMode.PREPEND -> if (current.isBlank()) newContent else "$newContent\n$current"
                    FileModifyMode.REPLACE_ALL -> newContent
                    FileModifyMode.FIND_REPLACE -> {
                        if (findText.isBlank()) "$current\n$newContent"
                        else current.replace(findText, replaceText, ignoreCase = true)
                    }
                }
                file.writeText(updated, Charsets.UTF_8)
            } else {
                // For binary/media files, create a companion metadata note or re-render if image
                if (ext == "png" || ext == "jpg" || ext == "jpeg") {
                    renderUhdImageFile(file, file.nameWithoutExtension, newContent, ext == "png")
                } else {
                    error("Direct text editing isn't supported for binary .${ext} files — ask me to copy, zip, or export it instead.")
                }
            }

            SarahFileArtifact(
                fileName = file.name,
                mimeType = existing.mimeType,
                sizeBytes = file.length(),
                localPath = file.absolutePath,
                previewText = buildLocalFilePreview(file, existing.mimeType),
                updatedAtMs = file.lastModified()
            )
        }
    }

    suspend fun copyFile(
        sourceHint: String?,
        newFileName: String? = null
    ): Result<SarahFileArtifact> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceArtifact = findWorkspaceFile(sourceHint)
                ?: error("No file found to copy.")
            val sourceFile = File(sourceArtifact.localPath)
            if (!sourceFile.exists()) error("Source file ${sourceArtifact.fileName} does not exist.")

            val targetName = if (!newFileName.isNullOrBlank()) {
                val clean = sanitizeFileName(newFileName)
                if (clean.contains('.')) clean else "$clean.${sourceFile.extension.ifBlank { "txt" }}"
            } else {
                val stem = sourceFile.nameWithoutExtension
                val ext = sourceFile.extension
                val suffix = "_copy_${(System.currentTimeMillis() % 10000)}"
                if (ext.isNotBlank()) "$stem$suffix.$ext" else "$stem$suffix"
            }

            val destFile = File(workspaceDir, targetName)
            sourceFile.copyTo(destFile, overwrite = true)

            val mime = guessMimeType(destFile.name)
            SarahFileArtifact(
                fileName = destFile.name,
                mimeType = mime,
                sizeBytes = destFile.length(),
                localPath = destFile.absolutePath,
                previewText = buildLocalFilePreview(destFile, mime),
                updatedAtMs = destFile.lastModified()
            )
        }
    }

    suspend fun renameFile(
        artifact: SarahFileArtifact,
        newName: String
    ): Result<SarahFileArtifact> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceFile = File(artifact.localPath)
            val sandboxRoot = workspaceDir.canonicalPath
            if (!sourceFile.exists() || !sourceFile.canonicalPath.startsWith(sandboxRoot)) {
                error("File ${artifact.fileName} is not accessible inside sandbox.")
            }
            val cleaned = sanitizeFileName(newName)
            val targetName = if (cleaned.contains('.') || sourceFile.extension.isBlank()) {
                cleaned
            } else {
                "$cleaned.${sourceFile.extension}"
            }
            val destFile = File(workspaceDir, targetName)
            if (!destFile.canonicalPath.startsWith(sandboxRoot)) {
                error("Invalid destination path outside sandbox.")
            }
            if (destFile.exists() && destFile.canonicalPath != sourceFile.canonicalPath) {
                error("A file named '$targetName' already exists.")
            }
            if (!sourceFile.renameTo(destFile)) {
                sourceFile.copyTo(destFile, overwrite = false)
                sourceFile.delete()
            }
            val mime = guessMimeType(destFile.name)
            SarahFileArtifact(
                id = artifact.id,
                fileName = destFile.name,
                mimeType = mime,
                sizeBytes = destFile.length(),
                localPath = destFile.absolutePath,
                sourceUri = artifact.sourceUri,
                previewText = buildLocalFilePreview(destFile, mime),
                updatedAtMs = destFile.lastModified()
            )
        }
    }

    suspend fun deleteFile(artifact: SarahFileArtifact): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val targetFile = File(artifact.localPath)
            val sandboxRoot = workspaceDir.canonicalPath
            if (!targetFile.canonicalPath.startsWith(sandboxRoot)) {
                error("Refusing to delete path outside sandbox.")
            }
            if (targetFile.exists() && !targetFile.delete()) {
                error("Could not delete ${artifact.fileName}.")
            }
            Unit
        }
    }

    fun readFullDocumentPreview(artifact: SarahFileArtifact): String {
        val file = File(artifact.localPath)
        if (!file.exists()) return "File no longer exists in sandbox."
        val inspection = inspectLocalFile(file, artifact.mimeType)
        return inspection.fullText?.takeIf { it.isNotBlank() } ?: inspection.narrative
    }

    suspend fun exportToSafUri(artifact: SarahFileArtifact, targetUri: Uri): Result<Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sourceFile = File(artifact.localPath)
                if (!sourceFile.exists()) error("File ${artifact.fileName} not found.")
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                } ?: error("Unable to open destination output stream.")
                sourceFile.length()
            }
        }

    fun buildShareIntent(artifact: SarahFileArtifact): Result<Intent> = runCatching {
        val file = File(artifact.localPath)
        if (!file.exists()) error("File ${artifact.fileName} is unavailable for sharing.")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        Intent(Intent.ACTION_SEND).apply {
            type = artifact.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, artifact.fileName)
            putExtra(Intent.EXTRA_TITLE, artifact.fileName)
            clipData = ClipData.newUri(context.contentResolver, artifact.fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun copyContentToClipboard(artifact: SarahFileArtifact): String {
        val file = File(artifact.localPath)
        val textToCopy = if (file.exists() && isTextLike(artifact.mimeType, artifact.fileName)) {
            runCatching { file.readText(Charsets.UTF_8).take(12_000) }.getOrDefault(artifact.previewText)
        } else {
            artifact.previewText.ifBlank { artifact.fileName }
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(artifact.fileName, textToCopy))
        return textToCopy
    }

    private fun renderPdfFile(target: File, title: String, content: String) {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 44f
        val maxCharsPerLine = 68

        val wrappedLines = mutableListOf<String>()
        content.lines().forEach { rawLine ->
            if (rawLine.length <= maxCharsPerLine) {
                wrappedLines.add(rawLine)
            } else {
                var remaining = rawLine
                while (remaining.length > maxCharsPerLine) {
                    val splitAt = remaining.lastIndexOf(' ', maxCharsPerLine).takeIf { it > 12 } ?: maxCharsPerLine
                    wrappedLines.add(remaining.substring(0, splitAt).trimEnd())
                    remaining = remaining.substring(splitAt).trimStart()
                }
                if (remaining.isNotEmpty()) wrappedLines.add(remaining)
            }
        }

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 26, 24)
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 108, 100)
            textSize = 10f
            typeface = Typeface.SANS_SERIF
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(42, 38, 36)
            textSize = 12f
            typeface = Typeface.SANS_SERIF
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 122, 89)
            strokeWidth = 2f
        }

        val linesPerPage = 38
        val chunks = if (wrappedLines.isEmpty()) listOf(listOf("(Empty document)")) else wrappedLines.chunked(linesPerPage)

        chunks.forEachIndexed { pageIdx, pageLines ->
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIdx + 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas
            var y = 58f
            if (pageIdx == 0) {
                canvas.drawText(title.replace('_', ' ').replaceFirstChar { it.uppercase() }, margin, y, titlePaint)
                y += 18f
                val dateLabel = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.US).format(Date())
                canvas.drawText("Created by Sarah AI  •  $dateLabel", margin, y, subPaint)
                y += 12f
                canvas.drawLine(margin, y, pageWidth - margin, y, accentPaint)
                y += 24f
            }
            pageLines.forEach { line ->
                canvas.drawText(line, margin, y, bodyPaint)
                y += 18f
            }
            doc.finishPage(page)
        }

        FileOutputStream(target).use { out -> doc.writeTo(out) }
        doc.close()
    }

    private fun renderUhdImageFile(target: File, title: String, subtitle: String, asPng: Boolean) {
        val width = 1440
        val height = 1080
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    Color.rgb(16, 13, 24),
                    Color.rgb(34, 24, 48),
                    Color.rgb(18, 32, 42)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Luminous UHD geometric rings
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            color = Color.argb(120, 255, 122, 89)
        }
        canvas.drawCircle(width * 0.72f, height * 0.36f, 260f, ringPaint)
        ringPaint.color = Color.argb(100, 109, 211, 181)
        ringPaint.strokeWidth = 4f
        canvas.drawCircle(width * 0.72f, height * 0.36f, 340f, ringPaint)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(185, 24, 20, 30)
        }
        canvas.drawRoundRect(RectF(96f, 160f, width - 96f, height - 160f), 48f, 48f, cardPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(250, 245, 240)
            textSize = 64f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(207, 195, 184)
            textSize = 34f
            typeface = Typeface.SANS_SERIF
        }
        canvas.drawText(title.replace('_', ' ').take(28), 160f, 340f, titlePaint)
        subtitle.lines().take(8).forEachIndexed { i, line ->
            canvas.drawText(line.take(48), 160f, 440f + i * 54f, bodyPaint)
        }

        FileOutputStream(target).use { out ->
            bitmap.compress(
                if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                95,
                out
            )
        }
        bitmap.recycle()
    }

    private fun renderZipFile(target: File, baseName: String, content: String) {
        ZipOutputStream(FileOutputStream(target)).use { zos ->
            val entry = ZipEntry("${baseName}.txt")
            zos.putNextEntry(entry)
            zos.write(content.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
    }

    private data class LocalInspection(
        val preview: String,
        val fullText: String?,
        val narrative: String
    )

    private fun inspectLocalFile(file: File, mime: String): LocalInspection {
        val ext = file.extension.lowercase(Locale.US)
        val sizeLabel = formatBytes(file.length())
        return when {
            isTextLike(mime, file.name) -> {
                val text = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
                val lines = text.lines().size
                val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
                val excerpt = text.take(1200)
                LocalInspection(
                    preview = text.take(180).replace("\n", " ").trim(),
                    fullText = text.take(8000),
                    narrative = "Read **${file.name}** ($sizeLabel, $lines lines, $words words).\n\nPreview:\n$excerpt"
                )
            }
            ext == "pdf" || mime == "application/pdf" -> {
                val pageCount = runCatching {
                    android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { it.pageCount }
                    }
                }.getOrDefault(0)
                val info = "PDF document • $pageCount page(s) • $sizeLabel"
                LocalInspection(
                    preview = info,
                    fullText = null,
                    narrative = "Opened **${file.name}** ($info). You can ask me to copy, modify/regenerate, export, or share it."
                )
            }
            mime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp") -> {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, opts)
                val dims = if (opts.outWidth > 0) "${opts.outWidth}×${opts.outHeight}px" else "image"
                val info = "Image ($dims) • $sizeLabel"
                LocalInspection(
                    preview = info,
                    fullText = null,
                    narrative = "Loaded **${file.name}** ($info). Ready to copy, share, or export."
                )
            }
            ext == "zip" || mime.contains("zip") -> {
                val entries = mutableListOf<String>()
                runCatching {
                    ZipInputStream(file.inputStream()).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null && entries.size < 25) {
                            entries.add(entry.name)
                            entry = zis.nextEntry
                        }
                    }
                }
                val info = "ZIP archive • ${entries.size} entries • $sizeLabel"
                LocalInspection(
                    preview = if (entries.isEmpty()) info else entries.take(4).joinToString(", "),
                    fullText = entries.joinToString("\n"),
                    narrative = "Inspected **${file.name}** ($info):\n${entries.joinToString("\n") { "• $it" }}"
                )
            }
            else -> {
                val shaShort = computeSha256Short(file)
                val info = "${mime.substringAfterLast('/')} binary • $sizeLabel • sha256:$shaShort"
                LocalInspection(
                    preview = info,
                    fullText = null,
                    narrative = "Loaded **${file.name}** ($info). Ready to copy, zip, export, or share."
                )
            }
        }
    }

    private fun buildLocalFilePreview(file: File, mime: String): String {
        return when {
            isTextLike(mime, file.name) -> runCatching {
                file.readText(Charsets.UTF_8).take(160).replace("\n", " ").trim()
            }.getOrDefault("")
            else -> "${mime.substringAfterLast('/').uppercase(Locale.US)} • ${formatBytes(file.length())}"
        }
    }

    private fun computeSha256Short(file: File): String = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            var read = input.read(buf)
            while (read > 0) {
                digest.update(buf, 0, read)
                read = input.read(buf)
            }
        }
        digest.digest().take(4).joinToString("") { "%02x".format(it) }
    }.getOrDefault("00000000")

    companion object {
        private val TEXT_EXTENSIONS = setOf(
            "txt", "md", "markdown", "json", "csv", "tsv", "xml", "html", "htm", "css",
            "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "h", "rs",
            "go", "rb", "php", "sql", "sh", "yaml", "yml", "toml", "ini", "gradle", "log", "svg"
        )

        fun isTextLike(mimeType: String, fileName: String): Boolean {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            return mimeType.startsWith("text/") ||
                mimeType.contains("json") ||
                mimeType.contains("xml") ||
                mimeType.contains("javascript") ||
                ext in TEXT_EXTENSIONS
        }

        fun guessMimeType(fileName: String): String {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            return when (ext) {
                "md", "markdown" -> "text/markdown"
                "json" -> "application/json"
                "csv" -> "text/csv"
                "html", "htm" -> "text/html"
                "xml" -> "application/xml"
                "pdf" -> "application/pdf"
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "zip" -> "application/zip"
                "kt", "py", "js", "ts", "java", "txt", "yaml", "yml", "sql", "sh" -> "text/plain"
                else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            }
        }

        fun sanitizeFileName(raw: String): String {
            val cleaned = raw.trim()
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .replace(Regex("_+"), "_")
                .trim('_')
            return cleaned.ifBlank { "sarah_file.txt" }
        }

        fun formatBytes(bytes: Long): String = when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${"%.1f".format(Locale.US, bytes / 1024.0)} KB"
            else -> "${"%.2f".format(Locale.US, bytes / (1024.0 * 1024.0))} MB"
        }
    }
}
