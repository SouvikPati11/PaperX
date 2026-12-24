package com.paperx.pdfeditor.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.DeflaterOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PdfPasswordRequiredException(message: String = "Password required") : Exception(message)

object PdfBoxProcessor {

    /**
     * Atomically replaces [destination] with [sourceTemp].
     * Prefers POSIX same-directory `renameTo`. If `renameTo` fails (rare cross-filesystem
     * or FS quirk), copies via a sibling backup with `fd.sync()` and rolls back on failure.
     */
    internal fun atomicReplace(sourceTemp: File, destination: File) {
        val parent = destination.parentFile
        parent?.mkdirs()
        if (!sourceTemp.exists() || sourceTemp.length() <= 0L) {
            error("Temporary output file is missing or empty.")
        }
        if (sourceTemp.absolutePath == destination.absolutePath) return
        if (sourceTemp.renameTo(destination)) return

        val backup = if (destination.exists()) {
            File(parent, ".${destination.name}.${System.nanoTime()}.bak")
        } else {
            null
        }
        try {
            if (backup != null) {
                destination.copyTo(backup, overwrite = true)
            }
            sourceTemp.inputStream().use { input ->
                FileOutputStream(destination).use { output ->
                    input.copyTo(output)
                    output.flush()
                    runCatching { output.fd.sync() }
                }
            }
            if (destination.length() != sourceTemp.length()) {
                error("Incomplete write while replacing ${destination.name}.")
            }
            backup?.delete()
        } catch (t: Throwable) {
            if (backup != null && backup.exists()) {
                runCatching {
                    backup.copyTo(destination, overwrite = true)
                    backup.delete()
                }
            } else if (backup == null && destination.exists()) {
                runCatching { destination.delete() }
            }
            throw t
        } finally {
            if (sourceTemp.exists()) {
                runCatching { sourceTemp.delete() }
            }
        }
    }

    /**
     * Executes [block] writing into a sibling temp file and only commits it to [output]
     * via [atomicReplace] when [block] succeeds without throwing.
     */
    internal inline fun withAtomicOutput(output: File, block: (tempFile: File) -> Unit) {
        val parent = output.parentFile ?: File(".")
        parent.mkdirs()
        val tempFile = File.createTempFile(".paperx_", ".tmp", parent)
        var committed = false
        try {
            block(tempFile)
            atomicReplace(tempFile, output)
            committed = true
        } finally {
            if (!committed && tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
        }
    }

    private fun copyFileToAtomic(source: File, destination: File) {
        if (source.absolutePath == destination.absolutePath) return
        withAtomicOutput(destination) { temp ->
            source.inputStream().use { input ->
                FileOutputStream(temp).use { out ->
                    input.copyTo(out)
                    out.flush()
                    runCatching { out.fd.sync() }
                }
            }
        }
    }

    private fun loadDocument(file: File, password: String?): PDDocument {
        return try {
            if (password.isNullOrEmpty()) {
                PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly())
            } else {
                PDDocument.load(file, password, MemoryUsageSetting.setupTempFileOnly())
            }
        } catch (e: InvalidPasswordException) {
            throw PdfPasswordRequiredException(e.message ?: "Incorrect or missing password")
        }
    }

    suspend fun inspect(file: File, password: String? = null): PdfMetadata = withContext(Dispatchers.IO) {
        try {
            loadDocument(file, password).use { doc ->
                PdfMetadata(
                    pageCount = doc.numberOfPages,
                    sizeBytes = file.length(),
                    isPasswordProtected = doc.isEncrypted,
                    title = doc.documentInformation?.title?.takeIf { it.isNotBlank() },
                )
            }
        } catch (_: PdfPasswordRequiredException) {
            PdfMetadata(
                pageCount = 0,
                sizeBytes = file.length(),
                isPasswordProtected = true,
                title = null,
            )
        }
    }

    suspend fun decryptToTempFile(source: File, password: String, output: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                loadDocument(source, password).use { doc ->
                    doc.isAllSecurityToBeRemoved = true
                    output.parentFile?.mkdirs()
                    doc.save(output)
                }
                output
            }
        }

    suspend fun searchText(file: File, query: String, password: String? = null): List<PdfSearchHit> =
        withContext(Dispatchers.IO) {
            val needle = query.trim()
            if (needle.isEmpty()) return@withContext emptyList()
            val hits = mutableListOf<PdfSearchHit>()
            loadDocument(file, password).use { doc ->
                val stripper = PDFTextStripper()
                for (i in 1..doc.numberOfPages) {
                    stripper.startPage = i
                    stripper.endPage = i
                    val pageText = stripper.getText(doc).replace(Regex("\\s+"), " ").trim()
                    val idx = pageText.indexOf(needle, ignoreCase = true)
                    if (idx >= 0) {
                        var count = 0
                        var cursor = 0
                        while (true) {
                            val found = pageText.indexOf(needle, cursor, ignoreCase = true)
                            if (found < 0) break
                            count++
                            cursor = found + needle.length
                        }
                        val snippetStart = max(0, idx - 32)
                        val snippetEnd = min(pageText.length, idx + needle.length + 48)
                        val prefix = if (snippetStart > 0) "…" else ""
                        val suffix = if (snippetEnd < pageText.length) "…" else ""
                        hits.add(
                            PdfSearchHit(
                                pageIndex = i - 1,
                                snippet = "$prefix${pageText.substring(snippetStart, snippetEnd)}$suffix",
                                matchCount = count,
                            ),
                        )
                    }
                }
            }
            hits
        }

    suspend fun merge(inputs: List<File>, output: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(inputs.size >= 2) { "Select at least 2 PDF files to merge." }
            output.parentFile?.mkdirs()
            val merger = PDFMergerUtility().apply {
                destinationFileName = output.absolutePath
                inputs.forEach { addSource(it) }
            }
            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
            output
        }
    }

    suspend fun extractPages(
        input: File,
        zeroBasedPages: List<Int>,
        output: File,
        password: String? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(zeroBasedPages.isNotEmpty()) { "Select at least one page." }
            output.parentFile?.mkdirs()
            loadDocument(input, password).use { src ->
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { dst ->
                    zeroBasedPages.forEach { pageIndex ->
                        if (pageIndex in 0 until src.numberOfPages) {
                            val imported = dst.importPage(src.getPage(pageIndex))
                            imported.rotation = src.getPage(pageIndex).rotation
                        }
                    }
                    require(dst.numberOfPages > 0) { "No valid pages found in selection." }
                    withAtomicOutput(output) { temp -> dst.save(temp) }
                }
            }
            output
        }
    }

    suspend fun splitEveryPage(
        input: File,
        outputDir: File,
        baseName: String,
        password: String? = null,
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            outputDir.mkdirs()
            val outputs = mutableListOf<File>()
            loadDocument(input, password).use { src ->
                for (i in 0 until src.numberOfPages) {
                    val out = File(outputDir, "${baseName}_page_${i + 1}.pdf")
                    PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { single ->
                        val imported = single.importPage(src.getPage(i))
                        imported.rotation = src.getPage(i).rotation
                        withAtomicOutput(out) { temp -> single.save(temp) }
                    }
                    outputs.add(out)
                }
            }
            outputs
        }
    }

    suspend fun rotatePages(
        input: File,
        addedRotationsByPage: Map<Int, Int>,
        output: File,
        password: String? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            output.parentFile?.mkdirs()
            loadDocument(input, password).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    val delta = addedRotationsByPage[i] ?: 0
                    if (delta != 0) {
                        val page = doc.getPage(i)
                        page.rotation = ((page.rotation + delta) % 360 + 360) % 360
                    }
                }
                doc.save(output)
            }
            output
        }
    }

    suspend fun cropPages(
        input: File,
        cropRectsByPage: Map<Int, NormalizedRect>,
        output: File,
        password: String? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            output.parentFile?.mkdirs()
            loadDocument(input, password).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    val crop = cropRectsByPage[i]?.clamped() ?: continue
                    if (crop.isFullPage) continue
                    applyCropToPage(doc.getPage(i), crop)
                }
                doc.save(output)
            }
            output
        }
    }

    /**
     * Applies a visual top-left normalized crop rectangle to [page]'s cropBox while preserving
     * the underlying mediaBox and all vector/image content outside the crop region.
     */
    private fun applyCropToPage(page: PDPage, rawCrop: NormalizedRect) {
        val crop = rawCrop.clamped()
        if (crop.isFullPage) return
        val base = page.cropBox ?: page.mediaBox
        val rotation = ((page.rotation % 360) + 360) % 360
        val (ul, ub, ur, ut) = when (rotation) {
            90 -> floatArrayOf(crop.top, crop.left, crop.bottom, crop.right)
            180 -> floatArrayOf(1f - crop.right, crop.top, 1f - crop.left, crop.bottom)
            270 -> floatArrayOf(1f - crop.bottom, 1f - crop.right, 1f - crop.top, 1f - crop.left)
            else -> floatArrayOf(crop.left, 1f - crop.bottom, crop.right, 1f - crop.top)
        }
        val llx = base.lowerLeftX + ul * base.width
        val lly = base.lowerLeftY + ub * base.height
        val urx = base.lowerLeftX + ur * base.width
        val ury = base.lowerLeftY + ut * base.height
        page.cropBox = PDRectangle(llx, lly, max(10f, urx - llx), max(10f, ury - lly))
    }

    /**
     * Unified non-destructive export for Page Organizer sessions.
     * Supports reordering, rotating (90/180/270), per-page cropping (preserving mediaBox),
     * deleting, and importing pages from multiple source PDFs in one pass while preserving
     * vector text, fonts, graphics, and original embedded image resolution.
     */
    suspend fun exportManagedPages(
        pages: List<ManagedPdfPage>,
        output: File,
        passwordsByPath: Map<String, String> = emptyMap(),
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val activePages = pages.filter { !it.isDeleted }
            require(activePages.isNotEmpty()) {
                "Cannot export an empty PDF. Keep at least one page."
            }
            output.parentFile?.mkdirs()
            val openedDocs = linkedMapOf<String, PDDocument>()
            try {
                activePages.map { it.sourceFilePath }.distinct().forEach { path ->
                    val file = File(path)
                    require(file.exists()) { "Source PDF not found: ${file.name}" }
                    openedDocs[path] = loadDocument(file, passwordsByPath[path])
                }
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { dst ->
                    // Preserve document metadata from the first source PDF when available
                    openedDocs.values.firstOrNull()?.documentInformation?.let { info ->
                        dst.documentInformation = info
                    }
                    for (entry in activePages) {
                        val srcDoc = openedDocs[entry.sourceFilePath] ?: continue
                        if (entry.sourcePageIndex !in 0 until srcDoc.numberOfPages) continue
                        val srcPage = srcDoc.getPage(entry.sourcePageIndex)
                        val imported = dst.importPage(srcPage)
                        val combinedRotation = ((srcPage.rotation + entry.addedRotation) % 360 + 360) % 360
                        imported.rotation = combinedRotation
                        srcPage.cropBox?.let { imported.cropBox = it }
                        entry.cropRect?.let { crop ->
                            if (!crop.isFullPage) applyCropToPage(imported, crop)
                        }
                    }
                    require(dst.numberOfPages > 0) { "No valid pages remained to export." }
                    dst.save(output)
                }
            } finally {
                openedDocs.values.forEach { doc ->
                    runCatching { doc.close() }
                }
            }
            output
        }
    }

    /** Maps [WatermarkFontStyle] to an embedded standard PDF Type-1 font. */
    private fun resolveWatermarkFont(style: WatermarkFontStyle): PDType1Font = when (style) {
        WatermarkFontStyle.HELVETICA -> PDType1Font.HELVETICA
        WatermarkFontStyle.HELVETICA_BOLD -> PDType1Font.HELVETICA_BOLD
        WatermarkFontStyle.HELVETICA_OBLIQUE -> PDType1Font.HELVETICA_OBLIQUE
        WatermarkFontStyle.TIMES_ROMAN -> PDType1Font.TIMES_ROMAN
        WatermarkFontStyle.TIMES_BOLD -> PDType1Font.TIMES_BOLD
        WatermarkFontStyle.COURIER_BOLD -> PDType1Font.COURIER_BOLD
    }

    /**
     * Resolves normalized top-left visual anchor coordinates `(vx, vy)` in `[0..1]` for
     * every watermark instance. Shared by both PDF export and Compose live preview so
     * placement matches 1:1 on portrait, landscape, and rotated pages.
     */
    fun resolveWatermarkCenters(config: WatermarkConfig): List<Pair<Float, Float>> {
        return when (config.effectiveStyle) {
            WatermarkStyle.SIMPLE_TEXT -> listOf(Pair(0.5f, 0.5f))
            WatermarkStyle.CENTERED -> listOf(Pair(0.5f, 0.5f))
            WatermarkStyle.DIAGONAL -> listOf(Pair(0.5f, 0.5f))
            WatermarkStyle.TOP_LEFT -> listOf(Pair(0.22f, 0.12f))
            WatermarkStyle.TOP_RIGHT -> listOf(Pair(0.78f, 0.12f))
            WatermarkStyle.BOTTOM_LEFT -> listOf(Pair(0.22f, 0.88f))
            WatermarkStyle.BOTTOM_RIGHT -> listOf(Pair(0.78f, 0.88f))
            WatermarkStyle.CUSTOM -> listOf(
                Pair(
                    config.customXNorm.coerceIn(0.05f, 0.95f),
                    config.customYNorm.coerceIn(0.05f, 0.95f),
                ),
            )
            WatermarkStyle.TILED -> {
                val step = config.tileSpacingNorm.coerceIn(0.18f, 0.55f)
                val centers = mutableListOf<Pair<Float, Float>>()
                var row = 0
                var y = step * 0.5f
                while (y <= 0.96f) {
                    val xOffset = if (row % 2 == 1) step * 0.5f else 0f
                    var x = step * 0.5f + xOffset
                    while (x <= 0.96f) {
                        centers.add(Pair(x.coerceIn(0.08f, 0.92f), y.coerceIn(0.08f, 0.92f)))
                        x += step
                    }
                    y += step
                    row++
                }
                centers.ifEmpty { listOf(Pair(0.5f, 0.5f)) }
            }
        }
    }

    /**
     * Permanently embeds a text watermark onto all or selected pages using PDFBox content streams.
     * Supports all 9 styles (Simple Text, Centered, Diagonal, Repeated/Tiled, Top-left, Top-right,
     * Bottom-left, Bottom-right, Custom Position) across all font styles. Preserves original vector
     * text, graphics, page dimensions, and embedded images without rasterizing the PDF.
     */
    suspend fun applyWatermark(
        input: File,
        config: WatermarkConfig,
        output: File,
        password: String? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.text.trim().any { it.code in 32..126 }) {
                "Enter watermark text using standard printable characters."
            }
            output.parentFile?.mkdirs()
            loadDocument(input, password).use { doc ->
                val applied = drawWatermarkOnDocument(doc, config)
                require(applied > 0) { "No valid target pages matched the watermark selection." }
                doc.save(output)
            }
            output
        }
    }

    private fun drawWatermarkOnDocument(doc: PDDocument, config: WatermarkConfig): Int {
        val safeText = config.text.trim().filter { it.code in 32..126 }
        if (safeText.isEmpty()) return 0

        val font = resolveWatermarkFont(config.fontStyle)
        val fontSize = config.fontSizePt.coerceIn(10f, 120f)
        val textWidthPt = (font.getStringWidth(safeText) / 1000f) * fontSize
        val capHeightFactor = ((font.fontDescriptor?.capHeight ?: 700f) / 1000f).coerceIn(0.55f, 0.85f)
        val textHeightPt = fontSize * capHeightFactor
        val alpha = config.opacity.coerceIn(0.05f, 1f)
        val c = config.colorArgb
        val r = Color.red(c) / 255f
        val g = Color.green(c) / 255f
        val b = Color.blue(c) / 255f
        val angleRad = Math.toRadians(config.rotationDegrees.toDouble())
        val centers = resolveWatermarkCenters(config)

        val gs = PDExtendedGraphicsState().apply {
            nonStrokingAlphaConstant = alpha
        }
        var appliedCount = 0
        for (i in 0 until doc.numberOfPages) {
            if (config.targetPages != null && i !in config.targetPages) continue
            val page = doc.getPage(i)
            val box = page.cropBox ?: page.mediaBox
            val pw = box.width
            val ph = box.height
            val ox = box.lowerLeftX
            val oy = box.lowerLeftY
            val rotation = ((page.rotation % 360) + 360) % 360

            PDPageContentStream(
                doc,
                page,
                PDPageContentStream.AppendMode.APPEND,
                true,
                true,
            ).use { cs ->
                cs.saveGraphicsState()
                cs.setGraphicsStateParameters(gs)
                cs.setNonStrokingColor(r, g, b)
                for ((vx, vy) in centers) {
                    val (px, py) = visualToPdfPoint(vx, vy, ox, oy, pw, ph, rotation)
                    val matrix = Matrix.getTranslateInstance(px, py)
                    matrix.concatenate(
                        Matrix.getRotateInstance(
                            angleRad + Math.toRadians(rotation.toDouble()),
                            0f,
                            0f,
                        ),
                    )
                    matrix.concatenate(Matrix.getTranslateInstance(-textWidthPt / 2f, -textHeightPt / 2f))
                    cs.beginText()
                    cs.setFont(font, fontSize)
                    cs.setTextMatrix(matrix)
                    cs.showText(safeText)
                    cs.endText()
                }
                cs.restoreGraphicsState()
            }
            appliedCount++
        }
        return appliedCount
    }

    private fun visualToPdfPoint(
        vx: Float,
        vy: Float,
        ox: Float,
        oy: Float,
        pw: Float,
        ph: Float,
        rotation: Int,
    ): Pair<Float, Float> {
        return when (((rotation % 360) + 360) % 360) {
            90 -> Pair(ox + vy * pw, oy + vx * ph)
            180 -> Pair(ox + (1f - vx) * pw, oy + vy * ph)
            270 -> Pair(ox + (1f - vy) * pw, oy + (1f - vx) * ph)
            else -> Pair(ox + vx * pw, oy + (1f - vy) * ph)
        }
    }

    private fun visualToPdfRect(
        r: NormalizedRect,
        ox: Float,
        oy: Float,
        pw: Float,
        ph: Float,
        rotation: Int,
    ): PDRectangle {
        val (x1, y1) = visualToPdfPoint(r.left, r.top, ox, oy, pw, ph, rotation)
        val (x2, y2) = visualToPdfPoint(r.right, r.bottom, ox, oy, pw, ph, rotation)
        val minX = min(x1, x2)
        val minY = min(y1, y2)
        return PDRectangle(minX, minY, max(1f, max(x1, x2) - minX), max(1f, max(y1, y2) - minY))
    }

    suspend fun compress(
        input: File,
        jpegQuality: Int,
        maxDimension: Int,
        output: File,
        password: String? = null,
    ): Result<PdfCompressionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val originalBytes = input.length()
            output.parentFile?.mkdirs()
            var recompressedCount = 0

            loadDocument(input, password).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    val resources = page.resources ?: continue
                    val names = resources.xObjectNames?.toList() ?: continue
                    for (name in names) {
                        val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                        if (xObj is PDImageXObject) {
                            val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                            var scaled: Bitmap? = null
                            try {
                                scaled = scaleDownIfNeeded(bmp, maxDimension)
                                val replacement = JPEGFactory.createFromImage(
                                    doc,
                                    scaled,
                                    (jpegQuality / 100f).coerceIn(0.2f, 0.92f),
                                )
                                resources.put(name, replacement)
                                recompressedCount++
                            } finally {
                                if (scaled != null && scaled !== bmp && !scaled.isRecycled) {
                                    scaled.recycle()
                                }
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                    }
                }
                val tempOut = File.createTempFile(".paperx_cmp_", ".tmp", output.parentFile ?: File("."))
                try {
                    doc.save(tempOut)
                    if (tempOut.length() > originalBytes) {
                        tempOut.delete()
                        copyFileToAtomic(input, output)
                    } else {
                        atomicReplace(tempOut, output)
                    }
                } finally {
                    if (tempOut.exists()) runCatching { tempOut.delete() }
                }
            }

            PdfCompressionResult(
                originalBytes = originalBytes,
                compressedBytes = output.length(),
                imagesRecompressed = recompressedCount,
            )
        }
    }

    /**
     * Generates a separate optimized PDF copy for sharing at the requested [SharePdfQuality]
     * tier (High / Medium / Low) without modifying or overwriting [input].
     * Preserves all vector text, annotations, watermarks, and page dimensions.
     */
    suspend fun exportPdfForSharing(
        input: File,
        quality: SharePdfQuality,
        output: File,
        password: String? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(input.exists()) { "PDF file not found." }
            output.parentFile?.mkdirs()
            val originalBytes = input.length()
            var recompressedCount = 0

            loadDocument(input, password).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    val resources = page.resources ?: continue
                    val names = resources.xObjectNames?.toList() ?: continue
                    for (name in names) {
                        val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                        if (xObj is PDImageXObject) {
                            // Preserve ultra-compact 1-bit monochrome scans on High/Medium to keep crispness.
                            if (xObj.bitsPerComponent == 1 && quality != SharePdfQuality.LOW) continue
                            val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                            var scaled: Bitmap? = null
                            try {
                                scaled = scaleDownIfNeeded(bmp, quality.maxDimension)
                                val replacement = JPEGFactory.createFromImage(
                                    doc,
                                    scaled,
                                    (quality.jpegQuality / 100f).coerceIn(0.25f, 0.92f),
                                )
                                resources.put(name, replacement)
                                recompressedCount++
                            } finally {
                                if (scaled != null && scaled !== bmp && !scaled.isRecycled) {
                                    scaled.recycle()
                                }
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                    }
                }
                val tempOut = File.createTempFile(".paperx_share_", ".tmp", output.parentFile ?: File("."))
                try {
                    doc.save(tempOut)
                    if (recompressedCount == 0 || tempOut.length() > originalBytes) {
                        tempOut.delete()
                        copyFileToAtomic(input, output)
                    } else {
                        atomicReplace(tempOut, output)
                    }
                } finally {
                    if (tempOut.exists()) runCatching { tempOut.delete() }
                }
            }

            output
        }
    }

    /**
     * Attempts zero-generation-loss embedding directly from raw image bytes when the image
     * is unmodified, EXIF-upright, fits within [maxDimension], and is not excessively bloated.
     */
    private fun tryEmbedOriginalBytes(
        doc: PDDocument,
        file: File,
        pageSize: PdfPageSize,
        maxDimension: Int,
        maxRawBytes: Long = 2_800_000L,
    ): Boolean {
        if (!file.exists() || file.length() <= 0L || file.length() > maxRawBytes) return false
        if (ImageFilterPipeline.readExifRotation(file) != 0) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0 || max(w, h) > (maxDimension * 1.15f).roundToInt()) return false

        val mime = bounds.outMimeType?.lowercase().orEmpty()
        if (mime != "image/jpeg" && mime != "image/jpg" && mime != "image/png") return false

        val pdImage = runCatching {
            PDImageXObject.createFromFileByContent(file, doc)
        }.getOrNull() ?: return false
        addImagePageToDocument(doc, pdImage, w, h, pageSize)
        return true
    }

    /**
     * Encodes a monochrome B&W bitmap as a compact lossless 8-bit DeviceGray FlateDecode
     * stream **row-by-row** using reused `IntArray(width)` and `ByteArray(width)` buffers,
     * eliminating full-frame `IntArray(w*h)` and `ByteArray(w*h)` spikes.
     */
    internal fun createCompactMonochromeImage(doc: PDDocument, bmp: Bitmap): PDImageXObject {
        val w = bmp.width
        val h = bmp.height
        val rowPixels = IntArray(w)
        val rowGray = ByteArray(w)
        val compressed = ByteArrayOutputStream()
        DeflaterOutputStream(compressed).use { deflater ->
            for (y in 0 until h) {
                bmp.getPixels(rowPixels, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    val p = rowPixels[x]
                    rowGray[x] = ((Color.red(p) * 77 + Color.green(p) * 150 + Color.blue(p) * 29) shr 8).toByte()
                }
                deflater.write(rowGray, 0, w)
            }
        }
        return PDImageXObject(
            doc,
            ByteArrayInputStream(compressed.toByteArray()),
            COSName.FLATE_DECODE,
            w,
            h,
            8,
            PDDeviceGray.INSTANCE,
        )
    }

    suspend fun imagesToPdf(
        imageFiles: List<File>,
        pageSize: PdfPageSize,
        output: File,
        applyQuality: Int = 90,
        maxDimension: Int = 3200,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(imageFiles.isNotEmpty()) { "Select at least one image." }
            output.parentFile?.mkdirs()
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                for (imgFile in imageFiles) {
                    if (tryEmbedOriginalBytes(doc, imgFile, pageSize, maxDimension)) continue
                    val bmp = ImageFilterPipeline.decodeSampledBitmap(imgFile, maxDimension = maxDimension)
                        ?: continue
                    try {
                        val pdImage = JPEGFactory.createFromImage(
                            doc,
                            bmp,
                            (applyQuality / 100f).coerceIn(0.4f, 0.95f),
                        )
                        addImagePageToDocument(doc, pdImage, bmp.width, bmp.height, pageSize)
                    } finally {
                        bmp.recycle()
                    }
                }
                require(doc.numberOfPages > 0) { "Could not decode any selected images." }
                withAtomicOutput(output) { temp -> doc.save(temp) }
            }
            output
        }
    }

    /**
     * Converts scanned pages directly into a PDF in a SINGLE encoding pass (no intermediate
     * JPEG re-compression). Embeds unmodified ORIGINAL scans directly from disk bytes when
     * upright and reasonably sized, preserves full cropped resolution up to
     * [exportQuality.maxDimension], and encodes monochrome B&W scans using compact lossless
     * 8-bit DeviceGray FlateDecode when [exportQuality.losslessBw] is enabled.
     */
    suspend fun scannedPagesToPdf(
        pages: List<ScannedPage>,
        pageSize: PdfPageSize,
        output: File,
        tempDir: File,
        exportQuality: ExportQuality = ExportQuality.HIGH_QUALITY,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty()) { "Capture at least one page to create a PDF." }
            output.parentFile?.mkdirs()
            tempDir.mkdirs()
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                pages.forEachIndexed { idx, scanned ->
                    val isUnmodified = scanned.filter == ScanFilter.ORIGINAL &&
                        ((scanned.rotationDegrees % 360) == 0) &&
                        scanned.cropRect.isFullPage &&
                        (scanned.cropQuad == null || scanned.cropQuad.isFullPage) &&
                        abs(scanned.brightness) <= 0.5f &&
                        abs(scanned.contrast - 1f) <= 0.01f

                    if (isUnmodified &&
                        tryEmbedOriginalBytes(
                            doc = doc,
                            file = File(scanned.originalPath),
                            pageSize = pageSize,
                            maxDimension = exportQuality.maxDimension,
                        )
                    ) {
                        return@forEachIndexed
                    }

                    val bmp = ImageFilterPipeline.renderProcessedPage(
                        page = scanned,
                        maxDimension = exportQuality.maxDimension,
                    ) ?: error("Failed to process scanned page ${idx + 1}.")
                    try {
                        val pdImage = if (scanned.filter == ScanFilter.BLACK_AND_WHITE && exportQuality.losslessBw) {
                            createCompactMonochromeImage(doc, bmp)
                        } else {
                            JPEGFactory.createFromImage(
                                doc,
                                bmp,
                                (exportQuality.jpegQuality / 100f).coerceIn(0.4f, 0.95f),
                            )
                        }
                        addImagePageToDocument(doc, pdImage, bmp.width, bmp.height, pageSize)
                    } finally {
                        bmp.recycle()
                    }
                }
                require(doc.numberOfPages > 0) { "Could not encode any scanned pages." }
                withAtomicOutput(output) { temp -> doc.save(temp) }
            }
            output
        }
    }

    /**
     * Appends one or more image files directly to the end of [existingPdf], preserving every
     * existing page, vector graphic, watermark, annotation, and image quality.
     * Commits atomically via [withAtomicOutput] so an interrupted write never corrupts [output].
     */
    suspend fun appendImagesToPdf(
        existingPdf: File,
        imageFiles: List<File>,
        pageSize: PdfPageSize = PdfPageSize.FIT,
        output: File,
        applyQuality: Int = 90,
        maxDimension: Int = 3200,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(imageFiles.isNotEmpty()) { "Select at least one image to add." }
            output.parentFile?.mkdirs()
            withAtomicOutput(output) { tempTarget ->
                loadDocument(existingPdf, null).use { doc ->
                    val initialPages = doc.numberOfPages
                    for (imgFile in imageFiles) {
                        if (tryEmbedOriginalBytes(doc, imgFile, pageSize, maxDimension)) continue
                        val bmp = ImageFilterPipeline.decodeSampledBitmap(imgFile, maxDimension = maxDimension)
                            ?: continue
                        try {
                            val pdImage = JPEGFactory.createFromImage(
                                doc,
                                bmp,
                                (applyQuality / 100f).coerceIn(0.4f, 0.95f),
                            )
                            addImagePageToDocument(doc, pdImage, bmp.width, bmp.height, pageSize)
                        } finally {
                            bmp.recycle()
                        }
                    }
                    require(doc.numberOfPages > initialPages) { "Could not add any selected images." }
                    doc.save(tempTarget)
                }
            }
            output
        }
    }

    /**
     * Appends all pages of [pdfToAppend] onto the end of [existingPdf], preserving every
     * existing page, annotation, rotation, and image quality in both documents.
     * Commits atomically via [withAtomicOutput] so an interrupted write never corrupts [output].
     */
    suspend fun appendPdfToPdf(
        existingPdf: File,
        pdfToAppend: File,
        output: File,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(existingPdf.exists() && pdfToAppend.exists()) { "PDF file not found." }
            output.parentFile?.mkdirs()
            withAtomicOutput(output) { tempTarget ->
                val merger = PDFMergerUtility().apply {
                    destinationFileName = tempTarget.absolutePath
                    addSource(existingPdf)
                    addSource(pdfToAppend)
                }
                merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
            }
            output
        }
    }

    /**
     * Maps raw pixel dimensions to standard mobile-friendly PDF point dimensions (1/72 inch)
     * fitting inside an A4 envelope (~595 x 842 pt) while preserving the EXACT image aspect
     * ratio and portrait/landscape orientation. Prevents giant 2400–4000 pt pages that trigger
     * horizontal scrolling in external mobile PDF viewers (e.g., Google PDF Viewer) while
     * keeping the full high-resolution embedded image inside for crisp zoom & printing.
     */
    internal fun normalizeFitPageSize(imgW: Int, imgH: Int): PDRectangle {
        val w = max(1, imgW).toFloat()
        val h = max(1, imgH).toFloat()
        val shortTarget = 595f
        val longTarget = 842f
        val scale = if (h >= w) {
            min(shortTarget / w, longTarget / h)
        } else {
            min(longTarget / w, shortTarget / h)
        }
        return PDRectangle(max(72f, w * scale), max(72f, h * scale))
    }

    private fun addImagePageToDocument(
        doc: PDDocument,
        pdImage: PDImageXObject,
        imgW: Int,
        imgH: Int,
        pageSize: PdfPageSize,
    ) {
        val rect = when (pageSize) {
            PdfPageSize.FIT -> normalizeFitPageSize(imgW, imgH)
            else -> {
                val landscape = imgW > imgH
                if (landscape) PDRectangle(pageSize.heightPt, pageSize.widthPt)
                else PDRectangle(pageSize.widthPt, pageSize.heightPt)
            }
        }
        val page = PDPage(rect).apply {
            mediaBox = rect
            cropBox = rect
        }
        doc.addPage(page)

        val margin = if (pageSize == PdfPageSize.FIT) 0f else 18f
        val availW = max(1f, rect.width - margin * 2f)
        val availH = max(1f, rect.height - margin * 2f)
        val scale = min(availW / imgW.toFloat(), availH / imgH.toFloat())
        val drawW = imgW * scale
        val drawH = imgH * scale
        val drawX = (rect.width - drawW) / 2f
        val drawY = (rect.height - drawH) / 2f

        PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(pdImage, drawX, drawY, drawW, drawH)
        }
    }

    suspend fun protectWithPassword(
        input: File,
        userPassword: String,
        output: File,
        currentPassword: String? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(userPassword.length >= 4) { "Password must be at least 4 characters." }
            output.parentFile?.mkdirs()
            loadDocument(input, currentPassword).use { doc ->
                val permissions = AccessPermission().apply {
                    setCanPrint(true)
                    setCanExtractContent(false)
                }
                val policy = StandardProtectionPolicy(userPassword, userPassword, permissions).apply {
                    encryptionKeyLength = 128
                    setPermissions(permissions)
                    setPreferAES(true)
                }
                doc.protect(policy)
                doc.save(output)
            }
            output
        }
    }

    suspend fun removePassword(
        input: File,
        currentPassword: String,
        output: File,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            output.parentFile?.mkdirs()
            loadDocument(input, currentPassword).use { doc ->
                doc.isAllSecurityToBeRemoved = true
                doc.save(output)
            }
            output
        }
    }

    suspend fun applyAnnotationsAndSave(
        input: File,
        annotations: List<EditorAnnotation>,
        output: File,
        password: String? = null,
        watermarks: List<WatermarkConfig> = emptyList(),
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            output.parentFile?.mkdirs()
            val byPage = annotations.groupBy { it.pageIndex }
            loadDocument(input, password).use { doc ->
                for ((pageIndex, pageAnnotations) in byPage) {
                    if (pageIndex !in 0 until doc.numberOfPages) continue
                    val page = doc.getPage(pageIndex)
                    val box = page.cropBox ?: page.mediaBox
                    val pw = box.width
                    val ph = box.height
                    val ox = box.lowerLeftX
                    val oy = box.lowerLeftY
                    val rotation = ((page.rotation % 360) + 360) % 360
                    val visualWidth = if (rotation == 90 || rotation == 270) ph else pw

                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true,
                    ).use { cs ->
                        for (ann in pageAnnotations) {
                            when (ann) {
                                is EditorAnnotation.HighlightRect -> {
                                    val pr = visualToPdfRect(ann.rect.clamped(), ox, oy, pw, ph, rotation)
                                    val gs = PDExtendedGraphicsState().apply {
                                        nonStrokingAlphaConstant = ann.alpha
                                    }
                                    cs.saveGraphicsState()
                                    cs.setGraphicsStateParameters(gs)
                                    val c = ann.colorArgb
                                    cs.setNonStrokingColor(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
                                    cs.addRect(pr.lowerLeftX, pr.lowerLeftY, pr.width, pr.height)
                                    cs.fill()
                                    cs.restoreGraphicsState()
                                }
                                is EditorAnnotation.FreehandStroke -> {
                                    if (ann.points.size < 2) continue
                                    cs.saveGraphicsState()
                                    val c = ann.colorArgb
                                    cs.setStrokingColor(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
                                    cs.setLineWidth(max(1f, ann.strokeWidthNorm * visualWidth))
                                    cs.setLineCapStyle(1)
                                    cs.setLineJoinStyle(1)
                                    val (fx, fy) = visualToPdfPoint(ann.points.first().x, ann.points.first().y, ox, oy, pw, ph, rotation)
                                    cs.moveTo(fx, fy)
                                    for (pt in ann.points.drop(1)) {
                                        val (lx, ly) = visualToPdfPoint(pt.x, pt.y, ox, oy, pw, ph, rotation)
                                        cs.lineTo(lx, ly)
                                    }
                                    cs.stroke()
                                    cs.restoreGraphicsState()
                                }
                                is EditorAnnotation.RedactionStroke -> {
                                    if (ann.points.isEmpty()) continue
                                    cs.saveGraphicsState()
                                    val c = ann.colorArgb
                                    val lineW = max(4f, ann.strokeWidthNorm * visualWidth)
                                    if (ann.points.size == 1) {
                                        val (cx, cy) = visualToPdfPoint(ann.points.first().x, ann.points.first().y, ox, oy, pw, ph, rotation)
                                        cs.setNonStrokingColor(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
                                        cs.addRect(cx - lineW / 2f, cy - lineW / 2f, lineW, lineW)
                                        cs.fill()
                                    } else {
                                        cs.setStrokingColor(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
                                        cs.setLineWidth(lineW)
                                        cs.setLineCapStyle(1)
                                        cs.setLineJoinStyle(1)
                                        val (fx, fy) = visualToPdfPoint(ann.points.first().x, ann.points.first().y, ox, oy, pw, ph, rotation)
                                        cs.moveTo(fx, fy)
                                        for (pt in ann.points.drop(1)) {
                                            val (lx, ly) = visualToPdfPoint(pt.x, pt.y, ox, oy, pw, ph, rotation)
                                            cs.lineTo(lx, ly)
                                        }
                                        cs.stroke()
                                    }
                                    cs.restoreGraphicsState()
                                }
                                is EditorAnnotation.TextNote -> {
                                    cs.saveGraphicsState()
                                    val c = ann.colorArgb
                                    cs.setNonStrokingColor(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
                                    val (tx, ty) = visualToPdfPoint(ann.xNorm, ann.yNorm, ox, oy, pw, ph, rotation)
                                    val safeText = ann.text.filter { it.code in 32..126 }.ifEmpty { "Note" }
                                    val matrix = Matrix.getTranslateInstance(tx, ty)
                                    if (rotation != 0) {
                                        matrix.concatenate(Matrix.getRotateInstance(Math.toRadians(rotation.toDouble()), 0f, 0f))
                                    }
                                    cs.beginText()
                                    cs.setFont(PDType1Font.HELVETICA_BOLD, ann.fontSizePt)
                                    cs.setTextMatrix(matrix)
                                    cs.showText(safeText)
                                    cs.endText()
                                    cs.restoreGraphicsState()
                                }
                                is EditorAnnotation.SignatureStamp -> {
                                    val sigFile = File(ann.pngPath)
                                    if (!sigFile.exists()) continue
                                    val bmp = BitmapFactory.decodeFile(sigFile.absolutePath) ?: continue
                                    try {
                                        val pdImg = LosslessFactory.createFromImage(doc, bmp)
                                        val pr = visualToPdfRect(ann.rect.clamped(), ox, oy, pw, ph, rotation)
                                        cs.drawImage(pdImg, pr.lowerLeftX, pr.lowerLeftY, pr.width, pr.height)
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                            }
                        }
                    }
                }
                for (wm in watermarks) {
                    drawWatermarkOnDocument(doc, wm)
                }
                doc.save(output)
            }
            output
        }
    }

    /**
     * Generates a clean local PDF directly using PDFBox — useful for testing and blank document creation.
     */
    fun createTextPdf(output: File, pages: List<Pair<String, String>>) {
        output.parentFile?.mkdirs()
        PDDocument().use { doc ->
            for ((heading, body) in pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 22f)
                    cs.setNonStrokingColor(214f / 255f, 10f / 255f, 10f / 255f)
                    cs.newLineAtOffset(56f, 760f)
                    cs.showText(heading.filter { it.code in 32..126 })
                    cs.endText()

                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.setNonStrokingColor(30f / 255f, 30f / 255f, 30f / 255f)
                    cs.newLineAtOffset(56f, 720f)
                    var y = 720f
                    for (line in body.lines()) {
                        if (y < 60f) break
                        cs.showText(line.filter { it.code in 32..126 })
                        cs.newLineAtOffset(0f, -18f)
                        y -= 18f
                    }
                    cs.endText()
                }
            }
            doc.save(output)
        }
    }

    private fun scaleDownIfNeeded(source: Bitmap, maxDimension: Int): Bitmap {
        val largest = max(source.width, source.height)
        if (largest <= maxDimension) return source
        val scale = maxDimension.toFloat() / largest.toFloat()
        val w = max(1, (source.width * scale).toInt())
        val h = max(1, (source.height * scale).toInt())
        return Bitmap.createScaledBitmap(source, w, h, true)
    }

    fun writeBitmapAsPng(bitmap: Bitmap, file: File): File {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }
}
