package com.example.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.data.prefs.PdfPageSize
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

class PdfPasswordRequiredException(message: String = "Password required") : Exception(message)

object PdfBoxProcessor {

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
                PDDocument().use { dst ->
                    zeroBasedPages.forEach { pageIndex ->
                        if (pageIndex in 0 until src.numberOfPages) {
                            val imported = dst.importPage(src.getPage(pageIndex))
                            imported.rotation = src.getPage(pageIndex).rotation
                        }
                    }
                    require(dst.numberOfPages > 0) { "No valid pages found in selection." }
                    dst.save(output)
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
                    PDDocument().use { single ->
                        val imported = single.importPage(src.getPage(i))
                        imported.rotation = src.getPage(i).rotation
                        single.save(out)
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
                    val page = doc.getPage(i)
                    val base = page.cropBox ?: page.mediaBox
                    val rotation = ((page.rotation % 360) + 360) % 360
                    // Map visual top-left normalized rect to PDF unrotated bottom-left rect
                    val (ul, ub, ur, ut) = when (rotation) {
                        90 -> floatArrayOf(
                            crop.top,
                            crop.left,
                            crop.bottom,
                            crop.right,
                        )
                        180 -> floatArrayOf(
                            1f - crop.right,
                            crop.top,
                            1f - crop.left,
                            crop.bottom,
                        )
                        270 -> floatArrayOf(
                            1f - crop.bottom,
                            1f - crop.right,
                            1f - crop.top,
                            1f - crop.left,
                        )
                        else -> floatArrayOf(
                            crop.left,
                            1f - crop.bottom,
                            crop.right,
                            1f - crop.top,
                        )
                    }
                    val llx = base.lowerLeftX + ul * base.width
                    val lly = base.lowerLeftY + ub * base.height
                    val urx = base.lowerLeftX + ur * base.width
                    val ury = base.lowerLeftY + ut * base.height
                    page.cropBox = PDRectangle(llx, lly, max(10f, urx - llx), max(10f, ury - lly))
                }
                doc.save(output)
            }
            output
        }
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
                    for (name in resources.xObjectNames) {
                        val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                        if (xObj is PDImageXObject) {
                            val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                            val scaled = scaleDownIfNeeded(bmp, maxDimension)
                            val replacement = JPEGFactory.createFromImage(
                                doc,
                                scaled,
                                (jpegQuality / 100f).coerceIn(0.2f, 0.92f),
                            )
                            resources.put(name, replacement)
                            if (scaled !== bmp) scaled.recycle()
                            bmp.recycle()
                            recompressedCount++
                        }
                    }
                }
                doc.save(output)
            }

            // If recompression made a tiny/vector PDF larger, keep the original bytes safely.
            if (output.length() > originalBytes) {
                input.copyTo(output, overwrite = true)
            }
            PdfCompressionResult(
                originalBytes = originalBytes,
                compressedBytes = output.length(),
                imagesRecompressed = recompressedCount,
            )
        }
    }

    suspend fun imagesToPdf(
        imageFiles: List<File>,
        pageSize: PdfPageSize,
        output: File,
        applyQuality: Int = 86,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(imageFiles.isNotEmpty()) { "Select at least one image." }
            output.parentFile?.mkdirs()
            PDDocument().use { doc ->
                for (imgFile in imageFiles) {
                    val bmp = ImageFilterPipeline.decodeSampledBitmap(imgFile, maxDimension = 2000)
                        ?: continue
                    val pdImage = JPEGFactory.createFromImage(
                        doc,
                        bmp,
                        (applyQuality / 100f).coerceIn(0.4f, 0.95f),
                    )
                    val rect = when (pageSize) {
                        PdfPageSize.FIT -> PDRectangle(bmp.width.toFloat(), bmp.height.toFloat())
                        else -> {
                            val landscape = bmp.width > bmp.height
                            if (landscape) PDRectangle(pageSize.heightPt, pageSize.widthPt)
                            else PDRectangle(pageSize.widthPt, pageSize.heightPt)
                        }
                    }
                    val page = PDPage(rect)
                    doc.addPage(page)

                    val margin = if (pageSize == PdfPageSize.FIT) 0f else 24f
                    val availW = max(1f, rect.width - margin * 2f)
                    val availH = max(1f, rect.height - margin * 2f)
                    val scale = min(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale
                    val drawX = (rect.width - drawW) / 2f
                    val drawY = (rect.height - drawH) / 2f

                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImage, drawX, drawY, drawW, drawH)
                    }
                    bmp.recycle()
                }
                require(doc.numberOfPages > 0) { "Could not decode any selected images." }
                doc.save(output)
            }
            output
        }
    }

    suspend fun scannedPagesToPdf(
        pages: List<ScannedPage>,
        pageSize: PdfPageSize,
        output: File,
        tempDir: File,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty()) { "Capture at least one page to create a PDF." }
            tempDir.mkdirs()
            val processedFiles = mutableListOf<File>()
            try {
                pages.forEachIndexed { idx, scanned ->
                    val bmp = ImageFilterPipeline.renderProcessedPage(scanned, maxDimension = 2000)
                        ?: error("Failed to process scanned page ${idx + 1}.")
                    val out = File(tempDir, "processed_scan_${idx}_${System.currentTimeMillis()}.jpg")
                    ImageFilterPipeline.saveProcessedJpeg(bmp, out, quality = 88)
                    bmp.recycle()
                    processedFiles.add(out)
                }
                imagesToPdf(processedFiles, pageSize, output).getOrThrow()
            } finally {
                processedFiles.forEach { it.delete() }
            }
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
                                    val r = ann.rect.clamped()
                                    val gs = PDExtendedGraphicsState().apply {
                                        nonStrokingAlphaConstant = ann.alpha
                                    }
                                    cs.saveGraphicsState()
                                    cs.setGraphicsStateParameters(gs)
                                    val c = ann.colorArgb
                                    cs.setNonStrokingColor(Color.red(c), Color.green(c), Color.blue(c))
                                    val x = ox + r.left * pw
                                    val w = (r.right - r.left) * pw
                                    val h = (r.bottom - r.top) * ph
                                    val y = oy + (1f - r.bottom) * ph
                                    cs.addRect(x, y, w, h)
                                    cs.fill()
                                    cs.restoreGraphicsState()
                                }
                                is EditorAnnotation.FreehandStroke -> {
                                    if (ann.points.size < 2) continue
                                    cs.saveGraphicsState()
                                    val c = ann.colorArgb
                                    cs.setStrokingColor(Color.red(c), Color.green(c), Color.blue(c))
                                    cs.setLineWidth(max(1f, ann.strokeWidthNorm * pw))
                                    cs.setLineCapStyle(1)
                                    cs.setLineJoinStyle(1)
                                    val first = ann.points.first()
                                    cs.moveTo(ox + first.x * pw, oy + (1f - first.y) * ph)
                                    for (pt in ann.points.drop(1)) {
                                        cs.lineTo(ox + pt.x * pw, oy + (1f - pt.y) * ph)
                                    }
                                    cs.stroke()
                                    cs.restoreGraphicsState()
                                }
                                is EditorAnnotation.TextNote -> {
                                    cs.saveGraphicsState()
                                    val c = ann.colorArgb
                                    cs.setNonStrokingColor(Color.red(c), Color.green(c), Color.blue(c))
                                    cs.beginText()
                                    cs.setFont(PDType1Font.HELVETICA_BOLD, ann.fontSizePt)
                                    cs.newLineAtOffset(ox + ann.xNorm * pw, oy + (1f - ann.yNorm) * ph)
                                    val safeText = ann.text.filter { it.code in 32..126 }.ifEmpty { "Note" }
                                    cs.showText(safeText)
                                    cs.endText()
                                    cs.restoreGraphicsState()
                                }
                                is EditorAnnotation.SignatureStamp -> {
                                    val sigFile = File(ann.pngPath)
                                    if (!sigFile.exists()) continue
                                    val bmp = BitmapFactory.decodeFile(sigFile.absolutePath) ?: continue
                                    val pdImg = LosslessFactory.createFromImage(doc, bmp)
                                    val r = ann.rect.clamped()
                                    val x = ox + r.left * pw
                                    val w = (r.right - r.left) * pw
                                    val h = (r.bottom - r.top) * ph
                                    val y = oy + (1f - r.bottom) * ph
                                    cs.drawImage(pdImg, x, y, w, h)
                                    bmp.recycle()
                                }
                            }
                        }
                    }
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
                    cs.setNonStrokingColor(214, 10, 10)
                    cs.newLineAtOffset(56f, 760f)
                    cs.showText(heading.filter { it.code in 32..126 })
                    cs.endText()

                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.setNonStrokingColor(30, 30, 30)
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
