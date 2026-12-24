package com.paperx.pdfeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.paperx.pdfeditor.pdf.EditorAnnotation
import com.paperx.pdfeditor.pdf.ExportQuality
import com.paperx.pdfeditor.pdf.ImageFilterPipeline
import com.paperx.pdfeditor.pdf.ManagedPdfPage
import com.paperx.pdfeditor.pdf.NormalizedPoint
import com.paperx.pdfeditor.pdf.NormalizedRect
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.pdf.ScanFilter
import com.paperx.pdfeditor.pdf.ScannedPage
import com.paperx.pdfeditor.pdf.WatermarkConfig
import com.paperx.pdfeditor.pdf.WatermarkPosition
import com.paperx.pdfeditor.ui.screens.renderHighResSignatureBitmap
import com.paperx.pdfeditor.util.FormatUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfQualityAndToolsRobolectricTest {

    private lateinit var context: Context
    private lateinit var workDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        workDir = File(context.cacheDir, "paperx_quality_tests_${System.nanoTime()}").apply { mkdirs() }
    }

    @Test
    fun exportManagedPages_reordersRotatesCropsDeletesAndImportsFromSecondPdf() = runTest {
        val pdfA = File(workDir, "docA.pdf")
        val pdfB = File(workDir, "docB.pdf")
        PdfBoxProcessor.createTextPdf(
            pdfA,
            listOf(
                "AlphaOne" to "Original vector text on page 1.",
                "AlphaTwo" to "Original vector text on page 2.",
                "AlphaThree" to "Will be deleted.",
            ),
        )
        PdfBoxProcessor.createTextPdf(
            pdfB,
            listOf("BetaFour" to "Imported from second PDF."),
        )

        val managed = listOf(
            ManagedPdfPage(id = 1L, sourceFilePath = pdfA.absolutePath, sourcePageIndex = 1, addedRotation = 90),
            ManagedPdfPage(
                id = 2L,
                sourceFilePath = pdfA.absolutePath,
                sourcePageIndex = 0,
                addedRotation = 180,
                cropRect = NormalizedRect(0.1f, 0.1f, 0.9f, 0.85f),
            ),
            ManagedPdfPage(id = 3L, sourceFilePath = pdfA.absolutePath, sourcePageIndex = 2, isDeleted = true),
            ManagedPdfPage(id = 4L, sourceFilePath = pdfB.absolutePath, sourcePageIndex = 0, addedRotation = 270),
        )

        val out = File(workDir, "organized.pdf")
        val res = PdfBoxProcessor.exportManagedPages(managed, out)
        assertTrue(res.isSuccess)
        assertTrue(out.exists())

        PDDocument.load(out).use { doc ->
            assertEquals(3, doc.numberOfPages)
            assertEquals(90, doc.getPage(0).rotation)
            assertEquals(180, doc.getPage(1).rotation)
            assertEquals(270, doc.getPage(2).rotation)

            // Verify cropBox shrinks while mediaBox stays intact (non-destructive crop)
            val p1 = doc.getPage(1)
            assertTrue(p1.cropBox.width < p1.mediaBox.width)
            assertTrue(p1.cropBox.height < p1.mediaBox.height)

            // Verify vector text order matches reordered sequence & deleted page is gone
            val stripper = PDFTextStripper().apply { sortByPosition = false }
            stripper.startPage = 1; stripper.endPage = 1
            val p1Text = stripper.getText(doc).replace(Regex("\\s+"), "")
            assertTrue("Page 1 expected AlphaTwo, got: [$p1Text]", p1Text.contains("AlphaTwo"))

            stripper.startPage = 2; stripper.endPage = 2
            val p2Text = stripper.getText(doc).replace(Regex("\\s+"), "")
            assertTrue("Page 2 expected AlphaOne, got: [$p2Text]", p2Text.contains("AlphaOne"))

            stripper.startPage = 3; stripper.endPage = 3
            val p3Text = stripper.getText(doc).replace(Regex("\\s+"), "")
            assertTrue("Page 3 expected BetaFour, got: [$p3Text]", p3Text.contains("BetaFour"))

            stripper.startPage = 1; stripper.endPage = 3
            val allText = stripper.getText(doc).replace(Regex("\\s+"), "")
            assertTrue("Deleted page text should be absent, got: [$allText]", !allText.contains("AlphaThree"))
        }
    }

    @Test
    fun exportManagedPages_rejectsEmptyOutputWhenAllPagesDeleted() = runTest {
        val pdfA = File(workDir, "single.pdf")
        PdfBoxProcessor.createTextPdf(pdfA, listOf("OnlyPage" to "Do not drop."))
        val managed = listOf(
            ManagedPdfPage(id = 1L, sourceFilePath = pdfA.absolutePath, sourcePageIndex = 0, isDeleted = true),
        )
        val out = File(workDir, "empty_should_fail.pdf")
        val res = PdfBoxProcessor.exportManagedPages(managed, out)
        assertTrue(res.isFailure)
        assertTrue(!out.exists())
    }

    @Test
    fun applyWatermark_embedsTextOnSelectedPagesAndTiledMode() = runTest {
        val src = File(workDir, "wm_src.pdf")
        PdfBoxProcessor.createTextPdf(
            src,
            listOf("PageOne" to "Keep this content.", "PageTwo" to "Unwatermarked page."),
        )

        val selectedOut = File(workDir, "wm_selected.pdf")
        val resSelected = PdfBoxProcessor.applyWatermark(
            input = src,
            config = WatermarkConfig(
                text = "CONFIDENTIAL",
                colorArgb = Color.rgb(214, 10, 10),
                fontSizePt = 40f,
                opacity = 0.35f,
                rotationDegrees = 45f,
                position = WatermarkPosition.CENTER,
                targetPages = setOf(0),
            ),
            output = selectedOut,
        )
        assertTrue(resSelected.isSuccess)
        PDDocument.load(selectedOut).use { doc ->
            val stripper = PDFTextStripper().apply { sortByPosition = false }
            stripper.startPage = 1; stripper.endPage = 1
            val t1 = stripper.getText(doc)
            assertTrue("Expected original text on page 1, got: [$t1]", t1.contains("Keep this content."))
            assertTrue(
                "Expected CONFIDENTIAL watermark on page 1, got: [$t1]",
                t1.replace(Regex("\\s+"), "").contains("CONFIDENTIAL"),
            )

            stripper.startPage = 2; stripper.endPage = 2
            val t2 = stripper.getText(doc)
            assertTrue("Expected original text on page 2, got: [$t2]", t2.contains("Unwatermarked page."))
            assertTrue("Page 2 should not have watermark, got: [$t2]", !t2.contains("CONFIDENTIAL"))
        }

        val tiledOut = File(workDir, "wm_tiled.pdf")
        val resTiled = PdfBoxProcessor.applyWatermark(
            input = src,
            config = WatermarkConfig(
                text = "DRAFT",
                colorArgb = Color.DKGRAY,
                position = WatermarkPosition.TILED,
                targetPages = null,
            ),
            output = tiledOut,
        )
        assertTrue(resTiled.isSuccess)
        PDDocument.load(tiledOut).use { doc ->
            val text = PDFTextStripper().apply { sortByPosition = false }.getText(doc).replace(Regex("\\s+"), "")
            val occurrences = Regex("DRAFT").findAll(text).count()
            assertTrue("Expected repeated tiled watermark across both pages, got $occurrences", occurrences >= 8)
        }
    }

    @Test
    fun renderHighResSignatureBitmap_preservesExactSelectedColor() {
        val blueArgb = Color.rgb(29, 78, 216)
        val strokes = listOf(
            listOf(
                NormalizedPoint(0.15f, 0.5f),
                NormalizedPoint(0.85f, 0.5f),
            ),
        )
        val bmp = renderHighResSignatureBitmap(strokes, colorArgb = blueArgb, width = 1200, height = 480, strokeWidthPx = 18f)
        assertEquals(1200, bmp.width)
        assertEquals(480, bmp.height)
        val centerPixel = bmp.getPixel(600, 240)
        assertTrue("Expected opaque blue signature ink pixel", Color.alpha(centerPixel) > 200)
        assertEquals(Color.red(blueArgb), Color.red(centerPixel))
        assertEquals(Color.green(blueArgb), Color.green(centerPixel))
        assertEquals(Color.blue(blueArgb), Color.blue(centerPixel))
        bmp.recycle()
    }

    @Test
    fun applyAnnotationsAndSave_supportsRedactionStrokeSignatureAndRotatedPage() = runTest {
        val src = File(workDir, "annot_src.pdf")
        PdfBoxProcessor.createTextPdf(src, listOf("Contract" to "Body line here."))

        // Rotate page 1 to 90 deg first
        val rotated = File(workDir, "annot_rot.pdf")
        PdfBoxProcessor.rotatePages(src, mapOf(0 to 90), rotated).getOrThrow()

        val sigFile = File(workDir, "red_sig.png")
        val redSig = renderHighResSignatureBitmap(
            strokes = listOf(listOf(NormalizedPoint(0.1f, 0.5f), NormalizedPoint(0.9f, 0.5f))),
            colorArgb = Color.rgb(214, 10, 10),
        )
        PdfBoxProcessor.writeBitmapAsPng(redSig, sigFile)
        redSig.recycle()

        val out = File(workDir, "annot_out.pdf")
        val annotations = listOf(
            EditorAnnotation.RedactionStroke(
                id = 1L,
                pageIndex = 0,
                points = listOf(NormalizedPoint(0.2f, 0.3f), NormalizedPoint(0.6f, 0.3f)),
                colorArgb = Color.WHITE,
                strokeWidthNorm = 0.05f,
            ),
            EditorAnnotation.TextNote(
                id = 2L,
                pageIndex = 0,
                xNorm = 0.2f,
                yNorm = 0.6f,
                text = "Approved",
                colorArgb = Color.rgb(29, 78, 216),
            ),
            EditorAnnotation.SignatureStamp(
                id = 3L,
                pageIndex = 0,
                rect = NormalizedRect(0.2f, 0.7f, 0.6f, 0.85f),
                pngPath = sigFile.absolutePath,
            ),
        )
        val res = PdfBoxProcessor.applyAnnotationsAndSave(rotated, annotations, out)
        assertTrue(res.isSuccess)
        PDDocument.load(out).use { doc ->
            assertEquals(1, doc.numberOfPages)
            assertEquals(90, doc.getPage(0).rotation)
            val txt = PDFTextStripper().getText(doc)
            assertTrue(txt.contains("Approved"))
            assertTrue("Should embed lossless signature image XObject", doc.getPage(0).resources.xObjectNames.any())
        }
    }

    @Test
    fun highQualityScannedPagesToPdf_preservesHighResolutionWithoutPrematureDownscaling() = runTest {
        val highRes = Bitmap.createBitmap(2400, 3200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(highRes)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            color = Color.BLACK
            textSize = 96f
        }
        canvas.drawText("PaperX Crisp Scan", 180f, 500f, paint)

        val srcJpg = File(workDir, "scan_raw_highres.jpg")
        FileOutputStream(srcJpg).use { highRes.compress(Bitmap.CompressFormat.JPEG, 96, it) }
        highRes.recycle()

        // Ensure decodeSampledBitmap does NOT halve 2400x3200 when maxDimension = 4200
        val decoded = ImageFilterPipeline.decodeSampledBitmap(srcJpg, maxDimension = ExportQuality.HIGH_QUALITY.maxDimension)!!
        assertEquals(2400, decoded.width)
        assertEquals(3200, decoded.height)
        decoded.recycle()

        val outPdf = File(workDir, "scan_hq.pdf")
        val res = PdfBoxProcessor.scannedPagesToPdf(
            pages = listOf(ScannedPage(id = 1L, originalPath = srcJpg.absolutePath, filter = ScanFilter.ENHANCED)),
            pageSize = PdfPageSize.FIT,
            output = outPdf,
            tempDir = workDir,
            exportQuality = ExportQuality.HIGH_QUALITY,
        )
        assertTrue(res.isSuccess)

        PDDocument.load(outPdf).use { doc ->
            assertEquals(1, doc.numberOfPages)
            val page = doc.getPage(0)
            val xObjName = page.resources.xObjectNames.first()
            val img = page.resources.getXObject(xObjName) as PDImageXObject
            // Must preserve full native resolution (no downscale cap!) inside mobile-friendly points
            assertEquals(2400, img.width)
            assertEquals(3200, img.height)
            assertEquals(595f, page.mediaBox.width, 1.0f)
            assertEquals(793.33f, page.mediaBox.height, 1.0f)
            assertEquals(page.mediaBox.width, page.cropBox.width, 0.5f)
            assertEquals(page.mediaBox.height, page.cropBox.height, 0.5f)
        }
    }

    @Test
    fun highQualityBwScan_embedsLosslessAndGeneratesCleanPaperXFilename() = runTest {
        val srcBmp = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888)
        Canvas(srcBmp).drawColor(Color.WHITE)
        val raw = File(workDir, "bw_raw.png")
        PdfBoxProcessor.writeBitmapAsPng(srcBmp, raw)
        srcBmp.recycle()

        val outPdf = File(workDir, "scan_bw.pdf")
        val res = PdfBoxProcessor.scannedPagesToPdf(
            pages = listOf(ScannedPage(id = 2L, originalPath = raw.absolutePath, filter = ScanFilter.BLACK_AND_WHITE)),
            pageSize = PdfPageSize.A4,
            output = outPdf,
            tempDir = workDir,
            exportQuality = ExportQuality.HIGH_QUALITY,
        )
        assertTrue(res.isSuccess)
        assertTrue(outPdf.exists())
        PDDocument.load(outPdf).use { doc ->
            assertEquals(1, doc.numberOfPages)
            val img = doc.getPage(0).resources.getXObject(doc.getPage(0).resources.xObjectNames.first()) as PDImageXObject
            assertEquals(800, img.width)
            assertEquals(1000, img.height)
            // LosslessFactory produces FlateDecode rather than DCTDecode (JPEG)
            assertNotEquals("dct", img.suffix)
        }

        val cleanName = FormatUtils.sanitizePdfFileName("PaperX_Document_001")
        assertEquals("PaperX_Document_001.pdf", cleanName)
    }
}
