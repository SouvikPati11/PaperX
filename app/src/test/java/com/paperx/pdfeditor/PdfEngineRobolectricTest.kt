package com.paperx.pdfeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.paperx.pdfeditor.pdf.EditorAnnotation
import com.paperx.pdfeditor.pdf.ImageFilterPipeline
import com.paperx.pdfeditor.pdf.NormalizedPoint
import com.paperx.pdfeditor.pdf.NormalizedRect
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.pdf.ScanFilter
import com.paperx.pdfeditor.pdf.ScannedPage
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfEngineRobolectricTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(ctx)
    }

    @Test
    fun `creates inspects and searches multi-page pdf offline`() = runBlocking {
        val pdf = File(temp.root, "sample.pdf")
        PdfBoxProcessor.createTextPdf(
            pdf,
            listOf(
                "Invoice One" to "Total amount due: 120 USD\nThank you for using PaperX.",
                "Summary Notes" to "Offline PDF suite with fast search capabilities.",
            ),
        )
        val meta = PdfBoxProcessor.inspect(pdf)
        assertEquals(2, meta.pageCount)
        assertFalse(meta.isPasswordProtected)
        assertTrue(meta.sizeBytes > 0)

        val hits = PdfBoxProcessor.searchText(pdf, "PaperX")
        assertEquals(1, hits.size)
        assertEquals(0, hits.first().pageIndex)
        assertTrue(hits.first().snippet.contains("PaperX"))
    }

    @Test
    fun `merges extracts rotates and crops pdf pages`() = runBlocking {
        val a = File(temp.root, "a.pdf")
        val b = File(temp.root, "b.pdf")
        PdfBoxProcessor.createTextPdf(a, listOf("Doc A1" to "First", "Doc A2" to "Second"))
        PdfBoxProcessor.createTextPdf(b, listOf("Doc B1" to "Third"))

        val merged = File(temp.root, "merged.pdf")
        assertTrue(PdfBoxProcessor.merge(listOf(a, b), merged).isSuccess)
        assertEquals(3, PdfBoxProcessor.inspect(merged).pageCount)

        val extracted = File(temp.root, "extracted.pdf")
        assertTrue(PdfBoxProcessor.extractPages(merged, listOf(2, 0), extracted).isSuccess)
        assertEquals(2, PdfBoxProcessor.inspect(extracted).pageCount)

        val rotated = File(temp.root, "rotated.pdf")
        assertTrue(PdfBoxProcessor.rotatePages(extracted, mapOf(0 to 90), rotated).isSuccess)
        assertEquals(2, PdfBoxProcessor.inspect(rotated).pageCount)

        val cropped = File(temp.root, "cropped.pdf")
        val rect = NormalizedRect(0.1f, 0.1f, 0.9f, 0.9f)
        assertTrue(PdfBoxProcessor.cropPages(rotated, mapOf(0 to rect), cropped).isSuccess)
        assertTrue(cropped.length() > 0)
    }

    @Test
    fun `encrypts rejects wrong password and unlocks pdf`() = runBlocking {
        val src = File(temp.root, "plain.pdf")
        PdfBoxProcessor.createTextPdf(src, listOf("Secret" to "Confidential note"))

        val locked = File(temp.root, "locked.pdf")
        assertTrue(PdfBoxProcessor.protectWithPassword(src, "paper123", locked).isSuccess)

        val lockedMeta = PdfBoxProcessor.inspect(locked)
        assertTrue(lockedMeta.isPasswordProtected)

        val badUnlock = File(temp.root, "bad.pdf")
        assertTrue(PdfBoxProcessor.removePassword(locked, "wrongpass", badUnlock).isFailure)

        val unlocked = File(temp.root, "unlocked.pdf")
        assertTrue(PdfBoxProcessor.removePassword(locked, "paper123", unlocked).isSuccess)
        val unlockedMeta = PdfBoxProcessor.inspect(unlocked)
        assertFalse(unlockedMeta.isPasswordProtected)
        assertEquals(1, unlockedMeta.pageCount)
    }

    @Test
    fun `converts filtered images and bakes annotations into pdf`() = runBlocking {
        val img = File(temp.root, "scan.jpg")
        val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.WHITE)
        ImageFilterPipeline.saveProcessedJpeg(bmp, img, 90)
        bmp.recycle()

        val pdfOut = File(temp.root, "scanned.pdf")
        val res = PdfBoxProcessor.scannedPagesToPdf(
            pages = listOf(
                ScannedPage(1L, img.absolutePath, ScanFilter.GRAYSCALE, 90, NormalizedRect(0.05f, 0.05f, 0.95f, 0.95f)),
            ),
            pageSize = PdfPageSize.A4,
            output = pdfOut,
            tempDir = temp.newFolder("scan_tmp"),
        )
        assertTrue(res.isSuccess)
        assertEquals(1, PdfBoxProcessor.inspect(pdfOut).pageCount)

        val annotated = File(temp.root, "annotated.pdf")
        val annRes = PdfBoxProcessor.applyAnnotationsAndSave(
            input = pdfOut,
            annotations = listOf(
                EditorAnnotation.HighlightRect(1L, 0, NormalizedRect(0.1f, 0.1f, 0.5f, 0.2f), Color.YELLOW),
                EditorAnnotation.FreehandStroke(2L, 0, listOf(NormalizedPoint(0.2f, 0.3f), NormalizedPoint(0.6f, 0.4f)), Color.RED),
                EditorAnnotation.TextNote(3L, 0, 0.2f, 0.5f, "Approved", Color.BLACK),
            ),
            output = annotated,
        )
        assertTrue(annRes.isSuccess)
        assertTrue(annotated.length() > 0)
    }
}
