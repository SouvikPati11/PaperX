package com.paperx.pdfeditor

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.util.Size
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paperx.pdfeditor.data.local.PaperXDatabase
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.ImageFilterPipeline
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.pdf.ScanFilter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProductionHardeningRobolectricTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private lateinit var db: PaperXDatabase
    private lateinit var repo: DocumentRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        ImageFilterPipeline.resetDeviceMemoryProfileForTest()
        workDir = File(context.cacheDir, "hardening_tests_${System.nanoTime()}").apply { mkdirs() }
        db = Room.inMemoryDatabaseBuilder(context, PaperXDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = DocumentRepository(
            context = context,
            documentDao = db.documentDao(),
            bookmarkDao = db.bookmarkDao(),
            signatureDao = db.signatureDao(),
        )
        // Clean dirs before each test so orphan checks are deterministic
        repo.documentsDir.listFiles()?.forEach { it.delete() }
        repo.tempDir.listFiles()?.forEach { it.delete() }
    }

    @After
    fun tearDown() {
        ImageFilterPipeline.resetDeviceMemoryProfileForTest()
        db.close()
        workDir.deleteRecursively()
    }

    @Test
    fun adaptiveBlackAndWhite_rowByRowPreservesInkWhitensPaperAndRecyclesSource() {
        // Odd non-square dimensions ensure row-by-row indexing has no off-by-one bugs
        val src = Bitmap.createBitmap(277, 193, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(src)
        canvas.drawColor(Color.rgb(185, 182, 178))
        canvas.drawRect(30f, 80f, 240f, 92f, Paint().apply { color = Color.rgb(30, 30, 32) })

        val bw = ImageFilterPipeline.applyFilter(
            source = src,
            filter = ScanFilter.BLACK_AND_WHITE,
            brightness = 0f,
            contrast = 1.2f,
            recycleSource = true,
        )
        assertTrue("Expected source bitmap to be recycled when recycleSource=true", src.isRecycled)
        assertEquals(277, bw.width)
        assertEquals(193, bw.height)

        val bg = Color.red(bw.getPixel(10, 10))
        val ink = Color.red(bw.getPixel(120, 86))
        assertTrue("Expected bright white paper background, got $bg", bg >= 230)
        assertTrue("Expected crisp dark ink stroke, got $ink", ink <= 25)
        bw.recycle()
    }

    @Test
    fun deviceMemoryProfile_capsDecodeAndCaptureSizesOnLowRamDevices() {
        assertEquals(
            ImageFilterPipeline.LOW_RAM_MAX_DIMENSION,
            ImageFilterPipeline.resolveMaxDimension(3200, isLowRamDevice = true, memoryClassMb = 256),
        )
        assertEquals(
            ImageFilterPipeline.LOW_RAM_MAX_DIMENSION,
            ImageFilterPipeline.resolveMaxDimension(3200, isLowRamDevice = false, memoryClassMb = 128),
        )
        assertEquals(
            ImageFilterPipeline.MID_RAM_MAX_DIMENSION,
            ImageFilterPipeline.resolveMaxDimension(3200, isLowRamDevice = false, memoryClassMb = 192),
        )
        assertEquals(
            ImageFilterPipeline.STANDARD_RAM_MAX_DIMENSION,
            ImageFilterPipeline.resolveMaxDimension(3200, isLowRamDevice = false, memoryClassMb = 224),
        )
        assertEquals(
            ImageFilterPipeline.DEFAULT_MAX_DECODE_DIMENSION,
            ImageFilterPipeline.resolveMaxDimension(4200, isLowRamDevice = false, memoryClassMb = 256),
        )
        assertEquals(
            800,
            ImageFilterPipeline.resolveMaxDimension(800, isLowRamDevice = true, memoryClassMb = 96),
        )

        assertEquals(Size(1920, 1440), ImageFilterPipeline.recommendedCaptureSize(isLowRamDevice = true, memoryClassMb = 128))
        assertEquals(Size(2560, 1920), ImageFilterPipeline.recommendedCaptureSize(isLowRamDevice = false, memoryClassMb = 256))
        assertEquals(Size(3264, 2448), ImageFilterPipeline.recommendedCaptureSize(isLowRamDevice = false, memoryClassMb = 512))

        // Verify decodeSampledBitmap enforces low-RAM cap on a larger JPEG
        val bigBmp = Bitmap.createBitmap(2400, 1800, Bitmap.Config.ARGB_8888)
        Canvas(bigBmp).drawColor(Color.WHITE)
        val jpgFile = File(workDir, "large_input.jpg")
        FileOutputStream(jpgFile).use { bigBmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bigBmp.recycle()

        ImageFilterPipeline.configureDeviceMemoryProfile(isLowRamDevice = true, memoryClassMb = 128)
        val decoded = ImageFilterPipeline.decodeSampledBitmap(jpgFile, maxDimension = 3200)
        assertNotNull(decoded)
        assertTrue(
            "Expected decoded max edge <= ${ImageFilterPipeline.LOW_RAM_MAX_DIMENSION}, got ${decoded!!.width}x${decoded.height}",
            maxOf(decoded.width, decoded.height) <= ImageFilterPipeline.LOW_RAM_MAX_DIMENSION,
        )
        decoded.recycle()
    }

    @Test
    fun createCompactMonochromeImage_streamsRowByRowIntoValidDeviceGrayFlateImage() {
        val w = 128
        val h = 96
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        canvas.drawRect(20f, 16f, 100f, 64f, Paint().apply { color = Color.rgb(32, 32, 32) })
        canvas.drawRect(60f, 70f, 120f, 90f, Paint().apply { color = Color.rgb(200, 100, 50) })

        val pdf = File(workDir, "compact_mono.pdf")
        PDDocument().use { doc ->
            val pdImg = PdfBoxProcessor.createCompactMonochromeImage(doc, bmp)
            assertEquals(w, pdImg.width)
            assertEquals(h, pdImg.height)
            assertEquals(8, pdImg.bitsPerComponent)
            assertEquals(PDDeviceGray.INSTANCE.name, pdImg.colorSpace.name)
            assertEquals(COSName.FLATE_DECODE, pdImg.cosObject.getItem(COSName.FILTER))

            val page = PDPage(PDRectangle(w.toFloat(), h.toFloat()))
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs -> cs.drawImage(pdImg, 0f, 0f, w.toFloat(), h.toFloat()) }
            doc.save(pdf)
        }
        bmp.recycle()

        PDDocument.load(pdf).use { reloaded ->
            assertEquals(1, reloaded.numberOfPages)
            val res = reloaded.getPage(0).resources
            val img = res.getXObject(res.xObjectNames.first()) as com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
            val rawGray = img.createInputStream().use { it.readBytes() }
            assertEquals(w * h, rawGray.size)
            val whitePx = rawGray[5 * w + 5].toInt() and 0xFF
            val darkPx = rawGray[30 * w + 40].toInt() and 0xFF
            val expectedMid = (200 * 77 + 100 * 150 + 50 * 29) shr 8
            val midPx = rawGray[80 * w + 90].toInt() and 0xFF
            assertTrue("Expected near-white background, got $whitePx", whitePx >= 250)
            assertTrue("Expected dark gray ink, got $darkPx", darkPx in 28..36)
            assertTrue("Expected luminance ~$expectedMid, got $midPx", abs(midPx - expectedMid) <= 2)

            // Confirm PDFBox can also decode the image into an Android Bitmap cleanly
            val decoded = img.image
            try {
                assertEquals(w, decoded.width)
                assertEquals(h, decoded.height)
            } finally {
                decoded.recycle()
            }
        }
    }

    @Test
    fun compressPdf_handlesMultipleImagesWithoutConcurrentModificationException() = runTest {
        val multiImgPdf = File(workDir, "multi_img.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val images = List(5) { idx ->
                val bmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.drawColor(Color.rgb(220 - idx * 20, 210, 190 + idx * 10))
                c.drawText("Image $idx", 40f, 120f, Paint().apply { color = Color.BLACK; textSize = 48f })
                try {
                    JPEGFactory.createFromImage(doc, bmp, 0.95f)
                } finally {
                    bmp.recycle()
                }
            }
            PDPageContentStream(doc, page).use { cs ->
                images.forEachIndexed { idx, img ->
                    cs.drawImage(img, 40f, 60f + idx * 140f, 220f, 120f)
                }
            }
            doc.save(multiImgPdf)
        }

        val outPdf = File(workDir, "multi_img_compressed.pdf")
        val res = PdfBoxProcessor.compress(
            input = multiImgPdf,
            jpegQuality = 55,
            maxDimension = 400,
            output = outPdf,
        )
        assertTrue("compress() failed: ${res.exceptionOrNull()}", res.isSuccess)
        val stats = res.getOrThrow()
        assertEquals(5, stats.imagesRecompressed)
        assertTrue(outPdf.exists() && outPdf.length() > 0L)
        PDDocument.load(outPdf).use { assertEquals(1, it.numberOfPages) }
    }

    @Test
    fun atomicOutput_preservesExistingPdfOnFailureAndReplacesAtomicallyOnSuccess() = runTest {
        val target = File(workDir, "important.pdf")
        PdfBoxProcessor.createTextPdf(target, listOf("Safe" to "Original intact document content."))
        val originalBytes = target.readBytes()

        // Failure inside write block must leave target byte-for-byte untouched and clean up temp files
        val failure = runCatching {
            PdfBoxProcessor.withAtomicOutput(target) { temp ->
                temp.writeText("partial corrupted bytes")
                throw IllegalStateException("Simulated disk/write failure")
            }
        }
        assertTrue(failure.isFailure)
        assertTrue("Existing target must remain byte-for-byte intact", originalBytes.contentEquals(target.readBytes()))
        val leftovers = workDir.listFiles()?.filter { it.name.startsWith(".paperx_") }.orEmpty()
        assertTrue("No temp files should remain after failure: $leftovers", leftovers.isEmpty())

        // In-place appendPdfToPdf succeeds atomically and preserves original text
        val extra = File(workDir, "extra.pdf")
        PdfBoxProcessor.createTextPdf(extra, listOf("Added" to "Appended safely."))
        val mergeRes = PdfBoxProcessor.appendPdfToPdf(target, extra, target)
        assertTrue("In-place append failed: ${mergeRes.exceptionOrNull()}", mergeRes.isSuccess)
        PDDocument.load(target).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val txt = PDFTextStripper().getText(doc)
            assertTrue(txt.contains("Original intact document content."))
            assertTrue(txt.contains("Appended safely."))
        }
        val mergeLeftovers = workDir.listFiles()?.filter { it.name.startsWith(".paperx_") }.orEmpty()
        assertTrue("No temp files should remain after success: $mergeLeftovers", mergeLeftovers.isEmpty())
    }

    @Test
    fun importFromUri_rejectsInvalidFilesWithoutOrphansAndImportsValidPdf() = runTest {
        // 1. Empty file
        val emptyFile = File(workDir, "empty.pdf").apply { writeBytes(ByteArray(0)) }
        val emptyRes = repo.importFromUri(Uri.fromFile(emptyFile))
        assertTrue("Empty file must fail import", emptyRes.isFailure)
        assertTrue("No orphan files allowed in documentsDir", repo.documentsDir.listFiles().isNullOrEmpty())
        assertTrue("No orphan files allowed in tempDir", repo.tempDir.listFiles().isNullOrEmpty())

        // 2. Non-PDF text disguised as .pdf
        val fakePdf = File(workDir, "fake.pdf").apply { writeText("<html>not a pdf</html>") }
        val fakeRes = repo.importFromUri(Uri.fromFile(fakePdf))
        assertTrue("Non-PDF file must fail import", fakeRes.isFailure)
        assertTrue("No orphan files allowed in documentsDir", repo.documentsDir.listFiles().isNullOrEmpty())
        assertTrue("No orphan files allowed in tempDir", repo.tempDir.listFiles().isNullOrEmpty())

        // 3. Corrupt file that has %PDF- header but broken xref/body
        val corruptPdf = File(workDir, "corrupt.pdf").apply { writeText("%PDF-1.7\ngarbage-corrupt-body") }
        val corruptRes = repo.importFromUri(Uri.fromFile(corruptPdf))
        assertTrue("Corrupt PDF must fail import", corruptRes.isFailure)
        assertTrue("No orphan files allowed in documentsDir", repo.documentsDir.listFiles().isNullOrEmpty())
        assertTrue("No orphan files allowed in tempDir", repo.tempDir.listFiles().isNullOrEmpty())
        assertTrue("DB must have zero rows after failed imports", repo.allDocuments.first().isEmpty())

        // 4. Valid PDF imports cleanly into documentsDir with zero leftover temp files
        val validPdf = File(workDir, "valid_report.pdf")
        PdfBoxProcessor.createTextPdf(validPdf, listOf("Report" to "Valid content"))
        val validRes = repo.importFromUri(Uri.fromFile(validPdf))
        assertTrue("Valid PDF import failed: ${validRes.exceptionOrNull()}", validRes.isSuccess)
        val docEntity = validRes.getOrThrow()
        assertEquals(1, docEntity.pageCount)
        assertTrue(File(docEntity.filePath).exists())
        assertTrue("Temp dir must be clean after valid import", repo.tempDir.listFiles().isNullOrEmpty())
        assertEquals(1, repo.allDocuments.first().size)
    }

    @Test
    fun incomingPdfIntentResolution_handlesMissingMimeTypeAndRejectsNonPdf() {
        val pdfUri = Uri.parse("content://com.example.provider/document/report.pdf")
        val txtUri = Uri.parse("content://com.example.provider/document/notes.txt")
        val opaqueIdUri = Uri.parse("content://com.example.provider/document/12345")

        // Explicit application/pdf (use setDataAndType because setType clears Intent.data)
        val explicit = Intent(Intent.ACTION_VIEW).setDataAndType(pdfUri, "application/pdf")
        assertEquals(pdfUri, resolveIncomingPdfUri(explicit) { null })

        // Missing intent.type, resolved via ContentResolver
        val nullTypeResolved = Intent(Intent.ACTION_VIEW, opaqueIdUri)
        assertEquals(opaqueIdUri, resolveIncomingPdfUri(nullTypeResolved) { "application/pdf" })

        // Missing intent.type, resolver returns null, .pdf suffix fallback
        val nullTypeSuffix = Intent(Intent.ACTION_VIEW, pdfUri)
        assertEquals(pdfUri, resolveIncomingPdfUri(nullTypeSuffix) { null })

        // Non-PDF must be ignored
        val nonPdf = Intent(Intent.ACTION_VIEW).setDataAndType(txtUri, "text/plain")
        assertNull(resolveIncomingPdfUri(nonPdf) { "text/plain" })
    }

    @Test
    fun shouldImportIncomingUri_preventsDuplicateImportOnRecreationAndAllowsNewUri() {
        val firstUri = "content://com.example.provider/document/first.pdf"
        val secondUri = "content://com.example.provider/document/second.pdf"

        // First open imports once
        assertTrue(shouldImportIncomingUri(firstUri, lastHandledUri = null))

        // After Activity recreation / rotation with saved instance state, same URI must NOT re-import
        val savedState = Bundle().apply {
            putString(MainActivity.KEY_LAST_HANDLED_INCOMING_URI, firstUri)
        }
        val restoredHandled = savedState.getString(MainActivity.KEY_LAST_HANDLED_INCOMING_URI)
        assertFalse(shouldImportIncomingUri(firstUri, lastHandledUri = restoredHandled))

        // Opening a different PDF URI via onNewIntent MUST import
        assertTrue(shouldImportIncomingUri(secondUri, lastHandledUri = restoredHandled))
        assertFalse(shouldImportIncomingUri(null, lastHandledUri = restoredHandled))
    }
}
