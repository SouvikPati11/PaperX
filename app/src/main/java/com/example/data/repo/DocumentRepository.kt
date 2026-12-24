package com.example.data.repo

import android.content.Context
import android.net.Uri
import com.example.data.local.BookmarkDao
import com.example.data.local.DocumentDao
import com.example.data.local.SignatureDao
import com.example.data.model.BookmarkEntity
import com.example.data.model.PdfDocumentEntity
import com.example.data.model.SavedSignatureEntity
import com.example.pdf.PdfBoxProcessor
import com.example.util.FormatUtils
import com.example.util.ShareExportUtils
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

    suspend fun importFromUri(uri: Uri): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = ShareExportUtils.queryDisplayName(context, uri, "Imported.pdf")
            val destFile = allocateOutputFile(displayName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: error("Could not read selected file.")

            val meta = PdfBoxProcessor.inspect(destFile)
            val entity = PdfDocumentEntity(
                displayName = destFile.name,
                filePath = destFile.absolutePath,
                sizeBytes = destFile.length(),
                pageCount = meta.pageCount,
                createdAt = System.currentTimeMillis(),
                lastOpenedAt = System.currentTimeMillis(),
                isPasswordProtected = meta.isPasswordProtected,
            )
            val id = documentDao.insert(entity)
            entity.copy(id = id)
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

    suspend fun delete(doc: PdfDocumentEntity) = withContext(Dispatchers.IO) {
        runCatching { File(doc.filePath).delete() }
        documentDao.delete(doc)
    }

    fun cleanupScanFiles(paths: Collection<String>) {
        paths.forEach { path ->
            runCatching {
                val f = File(path)
                if (f.exists() && f.absolutePath.startsWith(scansDir.absolutePath)) {
                    f.delete()
                }
            }
        }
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
        runCatching { File(sig.pngPath).delete() }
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
