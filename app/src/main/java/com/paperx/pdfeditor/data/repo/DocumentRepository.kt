package com.paperx.pdfeditor.data.repo

import android.content.Context
import android.net.Uri
import com.paperx.pdfeditor.data.local.BookmarkDao
import com.paperx.pdfeditor.data.local.DocumentDao
import com.paperx.pdfeditor.data.local.SignatureDao
import com.paperx.pdfeditor.data.model.BookmarkEntity
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import com.paperx.pdfeditor.data.model.SavedSignatureEntity
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.util.FormatUtils
import com.paperx.pdfeditor.util.ShareExportUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class DocumentRepository(
    private val context: Context,
    private val documentDao: DocumentDao,
    private val bookmarkDao: BookmarkDao,
    private val signatureDao: SignatureDao,
) {
    val allDocuments: Flow<List<PdfDocumentEntity>> = documentDao.getAllDocuments()
    val recentDocuments: Flow<List<PdfDocumentEntity>> = documentDao.getRecentDocuments()
    val favoriteDocuments: Flow<List<PdfDocumentEntity>> = documentDao.getFavoriteDocuments()
    val savedSignatures: Flow<List<SavedSignatureEntity>> = signatureDao.getAllSignatures()

    val documentsDir: File
        get() = File(context.filesDir, "documents").apply { mkdirs() }

    val signaturesDir: File
        get() = File(context.filesDir, "signatures").apply { mkdirs() }

    val tempDir: File
        get() = File(context.cacheDir, "temp").apply { mkdirs() }

    val scansDir: File
        get() = File(context.cacheDir, "scans").apply { mkdirs() }

    fun allocateOutputFile(desiredName: String): File {
        val safe = FormatUtils.sanitizePdfFileName(desiredName)
        var candidate = File(documentsDir, safe)
        if (!candidate.exists()) return candidate
        val stem = safe.removeSuffix(".pdf")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(documentsDir, "${stem}_$counter.pdf")
            counter++
        }
        return candidate
    }

    internal fun hasPdfHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 5L) return false
        return runCatching {
            val headerBytes = ByteArray(minOf(1024L, file.length()).toInt())
            file.inputStream().use { input ->
                var readTotal = 0
                while (readTotal < headerBytes.size) {
                    val n = input.read(headerBytes, readTotal, headerBytes.size - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                val text = String(headerBytes, 0, readTotal, Charsets.ISO_8859_1)
                text.contains("%PDF-")
            }
        }.getOrDefault(false)
    }

    suspend fun importFromUri(uri: Uri): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        var destFile: File? = null
        var inserted = false
        try {
            val displayName = ShareExportUtils.queryDisplayName(context, uri, "Imported.pdf")
            val staged = File.createTempFile(".import_", ".tmp", tempDir)
            tempFile = staged

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(staged).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            } ?: error("Could not read selected file.")

            if (staged.length() <= 0L) {
                error("Selected PDF file is empty.")
            }
            if (!hasPdfHeader(staged)) {
                error("Selected file is not a valid PDF document.")
            }

            val meta = PdfBoxProcessor.inspect(staged)
            val target = allocateOutputFile(displayName)
            destFile = target
            PdfBoxProcessor.atomicReplace(staged, target)
            tempFile = null

            val now = System.currentTimeMillis()
            val entity = PdfDocumentEntity(
                displayName = target.name,
                filePath = target.absolutePath,
                sizeBytes = target.length(),
                pageCount = meta.pageCount,
                createdAt = now,
                lastOpenedAt = now,
                isPasswordProtected = meta.isPasswordProtected,
            )
            val id = documentDao.insert(entity)
            inserted = true
            Result.success(entity.copy(id = id))
        } catch (t: Throwable) {
            tempFile?.let { if (it.exists()) runCatching { it.delete() } }
            if (!inserted) {
                destFile?.let { if (it.exists()) runCatching { it.delete() } }
            }
            Result.failure(t)
        }
    }

    suspend fun registerFile(file: File, displayName: String? = null, openNow: Boolean = false): PdfDocumentEntity =
        withContext(Dispatchers.IO) {
            val meta = PdfBoxProcessor.inspect(file)
            val now = System.currentTimeMillis()
            val entity = PdfDocumentEntity(
                displayName = FormatUtils.sanitizePdfFileName(displayName ?: file.name),
                filePath = file.absolutePath,
                sizeBytes = file.length(),
                pageCount = meta.pageCount,
                createdAt = now,
                lastOpenedAt = if (openNow) now else 0L,
                isPasswordProtected = meta.isPasswordProtected,
            )
            val id = documentDao.insert(entity)
            entity.copy(id = id)
        }

    suspend fun getById(id: Long): PdfDocumentEntity? = documentDao.getById(id)

    fun observeById(id: Long): Flow<PdfDocumentEntity?> = documentDao.observeById(id)

    suspend fun markOpened(id: Long) = documentDao.markOpened(id, System.currentTimeMillis())

    suspend fun toggleFavorite(doc: PdfDocumentEntity) =
        documentDao.setFavorite(doc.id, !doc.isFavorite)

    suspend fun rename(doc: PdfDocumentEntity, newName: String) {
        val safe = FormatUtils.sanitizePdfFileName(newName)
        documentDao.rename(doc.id, safe)
    }

    suspend fun duplicate(doc: PdfDocumentEntity): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(doc.filePath)
            require(src.exists()) { "Source file no longer exists." }
            val stem = doc.displayName.removeSuffix(".pdf")
            val copyFile = allocateOutputFile("${stem}_copy.pdf")
            src.copyTo(copyFile, overwrite = true)
            registerFile(copyFile, copyFile.name)
        }
    }

    fun generateDefaultPdfName(prefix: String = "PaperX_Document"): String {
        val cleanPrefix = prefix.trim().ifEmpty { "PaperX_Document" }
        var index = 1
        while (true) {
            val candidate = "${cleanPrefix}_${index.toString().padStart(3, '0')}.pdf"
            if (!File(documentsDir, candidate).exists()) {
                return candidate
            }
            index++
        }
    }

    suspend fun renameFileAndRecord(doc: PdfDocumentEntity, desiredName: String): Result<PdfDocumentEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safe = FormatUtils.sanitizePdfFileName(desiredName, "PaperX_Document_001")
                if (safe == doc.displayName) return@runCatching doc
                val currentFile = File(doc.filePath)
                if (!currentFile.exists()) error("PDF file not found on device.")
                val targetFile = if (File(documentsDir, safe).absolutePath == currentFile.absolutePath) {
                    currentFile
                } else {
                    allocateOutputFile(safe)
                }
                if (targetFile.absolutePath != currentFile.absolutePath) {
                    if (!currentFile.renameTo(targetFile)) {
                        currentFile.copyTo(targetFile, overwrite = true)
                        currentFile.delete()
                    }
                }
                val updated = doc.copy(
                    displayName = targetFile.name,
                    filePath = targetFile.absolutePath,
                    sizeBytes = targetFile.length(),
                )
                documentDao.update(updated)
                updated
            }
        }

    suspend fun refreshDocumentFile(doc: PdfDocumentEntity): PdfDocumentEntity = withContext(Dispatchers.IO) {
        val file = File(doc.filePath)
        val meta = PdfBoxProcessor.inspect(file)
        val updated = doc.copy(
            sizeBytes = file.length(),
            pageCount = meta.pageCount,
            isPasswordProtected = meta.isPasswordProtected,
        )
        documentDao.update(updated)
        updated
    }

    /**
     * Returns true strictly when [file]'s canonical path resolves inside [allowedDir]'s canonical
     * directory boundary (with trailing separator guard to prevent prefix bypass like
     * `documents_other/` matching `documents/`).
     */
    internal fun isInsideDirectory(file: File, allowedDir: File): Boolean = runCatching {
        val dirCanonical = allowedDir.canonicalFile
        val fileCanonical = file.canonicalFile
        val dirPrefix = dirCanonical.path.let {
            if (it.endsWith(File.separator)) it else "$it${File.separator}"
        }
        fileCanonical.path.startsWith(dirPrefix)
    }.getOrDefault(false)

    internal fun deleteIfContained(file: File, allowedDir: File): Boolean {
        if (!isInsideDirectory(file, allowedDir)) return false
        return runCatching { file.exists() && file.delete() }.getOrDefault(false)
    }

    suspend fun delete(doc: PdfDocumentEntity) = withContext(Dispatchers.IO) {
        deleteIfContained(File(doc.filePath), documentsDir)
        documentDao.delete(doc)
    }

    fun cleanupScanFiles(paths: Collection<String>) {
        paths.forEach { path ->
            deleteIfContained(File(path), scansDir)
        }
    }

    /**
     * Removes stale decrypted PDF copies (`unlocked_*.pdf`) and leftover temp files inside
     * [tempDir] (`cache/temp/`). When [removeAllUnlocked] is true (e.g., on cold app startup),
     * every decrypted copy is removed immediately regardless of age.
     */
    fun cleanupStaleTempFiles(
        removeAllUnlocked: Boolean = true,
        maxAgeMs: Long = 60 * 60 * 1000L,
    ): Int {
        val dir = File(context.cacheDir, "temp")
        if (!dir.exists()) return 0
        val cutoff = System.currentTimeMillis() - maxAgeMs
        var deletedCount = 0
        dir.listFiles()?.forEach { file ->
            if (!file.isFile || !isInsideDirectory(file, dir)) return@forEach
            val isUnlockedCopy = file.name.startsWith("unlocked_") && file.name.endsWith(".pdf")
            val isTempArtifact = file.name.endsWith(".tmp") ||
                file.name.startsWith("append_") ||
                file.name.startsWith(".import_") ||
                file.name.startsWith(".paperx_")
            val shouldDelete = (isUnlockedCopy && (removeAllUnlocked || file.lastModified() < cutoff)) ||
                (isTempArtifact && file.lastModified() < cutoff)
            if (shouldDelete && runCatching { file.delete() }.getOrDefault(false)) {
                deletedCount++
            }
        }
        return deletedCount
    }

    fun getBookmarks(documentId: Long): Flow<List<BookmarkEntity>> =
        bookmarkDao.getBookmarksForDocument(documentId)

    suspend fun toggleBookmark(documentId: Long, pageIndex: Int) {
        val existing = bookmarkDao.find(documentId, pageIndex)
        if (existing != null) {
            bookmarkDao.deleteByPage(documentId, pageIndex)
        } else {
            bookmarkDao.insert(
                BookmarkEntity(
                    documentId = documentId,
                    pageIndex = pageIndex,
                    label = "Page ${pageIndex + 1}",
                ),
            )
        }
    }

    suspend fun saveSignature(name: String, pngFile: File): SavedSignatureEntity {
        val entity = SavedSignatureEntity(
            name = name.trim().ifEmpty { "Signature" },
            pngPath = pngFile.absolutePath,
        )
        val id = signatureDao.insert(entity)
        return entity.copy(id = id)
    }

    suspend fun deleteSignature(sig: SavedSignatureEntity) = withContext(Dispatchers.IO) {
        deleteIfContained(File(sig.pngPath), signaturesDir)
        signatureDao.delete(sig)
    }

    suspend fun clearCache(): Long = withContext(Dispatchers.IO) {
        var cleared = 0L
        listOf(tempDir, scansDir, File(context.cacheDir, "shared")).forEach { dir ->
            if (dir.exists()) {
                dir.walkBottomUp().forEach { f ->
                    if (f.isFile) {
                        cleared += f.length()
                        f.delete()
                    }
                }
            }
        }
        cleared
    }

    suspend fun computeCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        var total = 0L
        listOf(tempDir, scansDir, File(context.cacheDir, "shared")).forEach { dir ->
            if (dir.exists()) {
                dir.walkTopDown().filter { it.isFile }.forEach { total += it.length() }
            }
        }
        total
    }
}
