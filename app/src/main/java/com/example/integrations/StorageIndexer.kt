package com.example.integrations

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class IndexedStorageFile(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val excerpt: String
)

class StorageIndexer(private val context: Context) {

    suspend fun indexSingleDocument(uri: Uri): Result<IndexedStorageFile> = withContext(Dispatchers.IO) {
        runCatching {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            readDocumentMetadataAndText(uri)
        }
    }

    suspend fun indexDirectoryTree(treeUri: Uri, maxFiles: Int = 15): Result<List<IndexedStorageFile>> =
        withContext(Dispatchers.IO) {
            runCatching {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                val results = mutableListOf<IndexedStorageFile>()

                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext() && results.size < maxFiles) {
                        val childId = cursor.getString(0)
                        val name = cursor.getString(1) ?: "file"
                        val mime = cursor.getString(2) ?: "application/octet-stream"
                        val size = cursor.getLong(3)
                        if (mime != DocumentsContract.Document.MIME_TYPE_DIR) {
                            val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            val excerpt = readTextSafely(childUri, mime, name)
                            results.add(
                                IndexedStorageFile(
                                    uriString = childUri.toString(),
                                    displayName = name,
                                    mimeType = mime,
                                    sizeBytes = size,
                                    excerpt = excerpt
                                )
                            )
                        }
                    }
                }
                results
            }
        }

    private fun readDocumentMetadataAndText(uri: Uri): IndexedStorageFile {
        var name = uri.lastPathSegment ?: "document"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        val mime = context.contentResolver.getType(uri) ?: "text/plain"
        val excerpt = readTextSafely(uri, mime, name)
        return IndexedStorageFile(
            uriString = uri.toString(),
            displayName = name,
            mimeType = mime,
            sizeBytes = size,
            excerpt = excerpt
        )
    }

    private fun readTextSafely(uri: Uri, mimeType: String, fileName: String): String {
        val textExtensions = setOf("txt", "md", "kt", "java", "py", "js", "ts", "json", "xml", "yml", "yaml", "csv", "gradle", "kts", "sh", "html")
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val isText = mimeType.startsWith("text/") ||
            mimeType.contains("json") ||
            mimeType.contains("xml") ||
            ext in textExtensions

        if (!isText) {
            return "Binary or media file ($mimeType) indexed by metadata."
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val buffer = CharArray(5500)
                val read = reader.read(buffer)
                if (read > 0) String(buffer, 0, read) else "Empty text file."
            } ?: "Unable to open input stream."
        }.getOrElse { "Metadata indexed (${it.localizedMessage ?: "unreadable stream"})." }
    }
}
