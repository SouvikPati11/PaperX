package com.paperx.pdfeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.paperx.pdfeditor.pdf.DocumentEdgeDetector
import com.paperx.pdfeditor.pdf.DocumentQuad
import com.paperx.pdfeditor.pdf.DocumentQuadSmoother
import com.paperx.pdfeditor.pdf.ExportQuality
import com.paperx.pdfeditor.pdf.ImageFilterPipeline
import com.paperx.pdfeditor.pdf.NativePdfRenderer
import com.paperx.pdfeditor.pdf.NormalizedPoint
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.pdf.ScanFilter
import com.paperx.pdfeditor.pdf.ScannedPage
import com.paperx.pdfeditor.pdf.SharePdfQuality
import com.paperx.pdfeditor.pdf.WatermarkConfig
import com.paperx.pdfeditor.pdf.WatermarkFontStyle
import com.paperx.pdfeditor.pdf.WatermarkPosition
import com.paperx.pdfeditor.pdf.WatermarkStyle
import com.paperx.pdfeditor.pdf.EditorAnnotation
import com.paperx.pdfeditor.util.ShareExportUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperXFixesRobolectricTest {

    private lateinit var context: Context
    private lateinit var workDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        workDir = File(context.cacheDir, "paperx_fixes_tests_${System.nanoTime()}").apply { mkdirs() }
    }

    @Test
    fun edgeDetector_rejectsNoisyShadowedTableWithoutPaper() {
        // Textured/noisy table with random dark/light patches — no real paper rectangle
        val bmp = Bitmap.createBitmap(260, 320, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(95, 82, 68))
        val paint = Paint()
        for (i in 0 until 45) {
            val tone = 70 + (i * 17) % 65
            paint.color = Color.rgb(tone, tone - 8, tone - 15)
            val x = ((i * 53) % 240).toFloat()
            val y = ((i * 71) % 300).toFloat()
            canvas.drawCircle(x, y, 8f + (i % 10), paint)
        }
        val detected = DocumentEdgeDetector.detectDocumentQuad(bmp)
        bmp.recycle()
        assertNull("Cluttered surface without a real sheet should return null", detected)
    }

    @Test
    fun quadSmoother_preventsFlickeringWithHysteresisAndEmaSmoothing() {
        val smoother = DocumentQuadSmoother(alpha = 0.5f, confirmFrames = 2, holdMissFrames = 3)
        val q1 = DocumentQuad(
            NormalizedPoint(0.10f, 0.10f),
            NormalizedPoint(0.90f, 0.10f),
            NormalizedPoint(0.90f, 0.90f),
            NormalizedPoint(0.10f, 0.90f),
        )
        val q2 = DocumentQuad(
            NormalizedPoint(0.12f, 0.10f),
            NormalizedPoint(0.92f, 0.10f),
            NormalizedPoint(0.92f, 0.90f),
            NormalizedPoint(0.12f, 0.90f),
        )
        // Single transient frame must not trigger "Document detected"
        assertNull(smoother.update(q1))
        // Second consistent frame locks in
        assertNotNull(smoother.update(q2))
        // Small jitter is smoothed (between 0.12 and 0.14)
        val q3 = DocumentQuad(
            NormalizedPoint(0.16f, 0.10f),
            NormalizedPoint(0.96f, 0.10f),
            NormalizedPoint(0.96f, 0.90f),
            NormalizedPoint(0.16f, 0.90f),
        )
        val smoothed = smoother.update(q3)!!
        assertTrue(smoothed.topLeft.x > 0.12f && smoothed.topLeft.x < 0.16f)

        // Holds through 1-2 missed frames, clears on 3rd
        assertNotNull(smoother.update(null))
        assertNotNull(smoother.update(null))
        assertNull(smoother.update(null))
    }

    @Test
    fun viewportMapper_matchesPreviewViewFillCenterCrop() {
        // 4:3 frame (1200x1600 portrait) shown in taller 9:18 viewport (1080x2160)
        // FILL_CENTER scales by max(1080/1200=0.9, 2160/1600=1.35) => scaledW=1620, crop 270px left & right
        val centerQuad = DocumentQuad(
            NormalizedPoint(0.25f, 0.25f),
            NormalizedPoint(0.75f, 0.25f),
            NormalizedPoint(0.75f, 0.75f),
            NormalizedPoint(0.25f, 0.75f),
        )
        val mapped = DocumentEdgeDetector.mapNormalizedQuadToViewport(
            quad = centerQuad,
            frameWidth = 1200,
            frameHeight = 1600,
            viewWidth = 1080f,
            viewHeight = 2160f,
            isFillCenter = true,
        )
        // x=0.25 in 1620px shifted by -270px => 135/1080 = 0.125
        assertEquals(0.125f, mapped.topLeft.x, 0.005f)
        assertEquals(0.875f, mapped.topRight.x, 0.005f)
        // Vertically exact match
        assertEquals(0.25f, mapped.topLeft.y, 0.005f)
        assertEquals(0.75f, mapped.bottomLeft.y, 0.005f)
    }

    @Test
    fun unmodifiedOriginalScan_embedsDirectBytesWithoutDownscalingOrSideMargins() = runTest {
        val bmp = Bitmap.createBitmap(1800, 2400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        canvas.drawText("Razor Sharp", 100f, 300f, Paint().apply { color = Color.BLACK; textSize = 64f })
        val rawJpg = File(workDir, "orig_direct.jpg")
        FileOutputStream(rawJpg).use { bmp.compress(Bitmap.CompressFormat.JPEG, 98, it) }
        bmp.recycle()

        val outPdf = File(workDir, "orig_direct.pdf")
        val res = PdfBoxProcessor.scannedPagesToPdf(
            pages = listOf(ScannedPage(id = 1L, originalPath = rawJpg.absolutePath, filter = ScanFilter.ORIGINAL)),
            pageSize = PdfPageSize.FIT,
            output = outPdf,
            tempDir = workDir,
            exportQuality = ExportQuality.HIGH_QUALITY,
        )
        assertTrue(res.isSuccess)
        PDDocument.load(outPdf).use { doc ->
            val page = doc.getPage(0)
            val img = page.resources.getXObject(page.resources.xObjectNames.first()) as PDImageXObject
            // Full embedded image resolution is preserved inside mobile-friendly point page bounds.
            assertEquals(1800, img.width)
            assertEquals(2400, img.height)
            // Exact 3:4 aspect ratio scaled to standard ~595x793 pt (no giant 1800pt horizontal overflow).
            assertEquals(595f, page.mediaBox.width, 1.0f)
            assertEquals(793.33f, page.mediaBox.height, 1.0f)
            assertEquals(page.mediaBox.width, page.cropBox.width, 0.5f)
            assertEquals(page.mediaBox.height, page.cropBox.height, 0.5f)
        }
    }

    @Test
    fun adaptiveBwFilter_preservesFineDarkTextOnShadowedPaper() {
        val bmp = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // Shadowed mid-light paper background
        canvas.drawColor(Color.rgb(175, 172, 168))
        // Crisp dark thin ink line simulating small text strokes
        canvas.drawRect(40f, 95f, 260f, 101f, Paint().apply { color = Color.rgb(38, 38, 40) })

        val bw = ImageFilterPipeline.applyFilter(bmp, ScanFilter.BLACK_AND_WHITE)
        val bgPixel = Color.red(bw.getPixel(10, 10))
        val inkPixel = Color.red(bw.getPixel(150, 98))
        bmp.recycle()
        bw.recycle()

        assertTrue("Paper background should whiten cleanly ($bgPixel)", bgPixel >= 235)
        assertTrue("Fine ink stroke should stay crisp & dark ($inkPixel)", inkPixel <= 25)
    }

    @Test
    fun nativePdfRenderer_reportsExactPortraitLandscapeCroppedAndRotatedDimensions() = runTest {
        val pdf = File(workDir, "mixed_dims.pdf")
        PDDocument().use { doc ->
            // Portrait page
            doc.addPage(PDPage(PDRectangle(595f, 842f)))
            // Landscape page
            doc.addPage(PDPage(PDRectangle(842f, 595f)))
            // Cropped page (mediaBox 600x800, cropBox 400x400 square)
            val cropped = PDPage(PDRectangle(600f, 800f))
            cropped.cropBox = PDRectangle(100f, 200f, 400f, 400f)
            doc.addPage(cropped)
            // Portrait page rotated 90° -> must report landscape aspect ratio
            val rotated = PDPage(PDRectangle(595f, 842f)).apply { rotation = 90 }
            doc.addPage(rotated)
            doc.save(pdf)
        }

        val dims = NativePdfRenderer.readPageDimensions(pdf)
        assertEquals(4, dims.size)
        assertTrue("Page 0 must be portrait", dims[0].height > dims[0].width)
        assertTrue("Page 1 must be landscape", dims[1].width > dims[1].height)
        assertEquals("Page 2 cropBox must be square 1:1", 1.0f, dims[2].widthOverHeight, 0.01f)
        assertTrue("Page 3 rotated 90° must report landscape width > height", dims[3].width > dims[3].height)
    }

    @Test
    fun watermark_supportsAllSixStylesFontsTileSpacingCustomPosAndImagePdfs() = runTest {
        // Create an image-based PDF (1 portrait page + 1 landscape page)
        val portraitBmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawColor(Color.rgb(245, 245, 245))
        }
        val landscapeBmp = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawColor(Color.rgb(245, 245, 245))
        }
        val pFile = File(workDir, "p.png")
        val lFile = File(workDir, "l.png")
        PdfBoxProcessor.writeBitmapAsPng(portraitBmp, pFile)
        PdfBoxProcessor.writeBitmapAsPng(landscapeBmp, lFile)
        portraitBmp.recycle()
        landscapeBmp.recycle()

        val imgPdf = File(workDir, "img_base.pdf")
        PdfBoxProcessor.imagesToPdf(listOf(pFile, lFile), PdfPageSize.FIT, imgPdf).getOrThrow()

        // Tile spacing must control repetition density deterministically
        val denseCenters = PdfBoxProcessor.resolveWatermarkCenters(
            WatermarkConfig("COPY", Color.RED, style = WatermarkStyle.TILED, tileSpacingNorm = 0.22f),
        )
        val sparseCenters = PdfBoxProcessor.resolveWatermarkCenters(
            WatermarkConfig("COPY", Color.RED, style = WatermarkStyle.TILED, tileSpacingNorm = 0.48f),
        )
        assertTrue("Tighter spacing must produce more tiles", denseCenters.size > sparseCenters.size)

        // All 9 watermark styles and font styles must embed cleanly and persist after reload
        assertEquals(9, WatermarkStyle.entries.size)
        for (style in WatermarkStyle.entries) {
            val out = File(workDir, "wm_${style.name.lowercase()}.pdf")
            val font = WatermarkFontStyle.entries[style.ordinal % WatermarkFontStyle.entries.size]
            val res = PdfBoxProcessor.applyWatermark(
                input = imgPdf,
                config = WatermarkConfig(
                    text = "PAPERX",
                    colorArgb = Color.rgb(214, 10, 10),
                    fontSizePt = 36f,
                    opacity = 0.4f,
                    rotationDegrees = if (style == WatermarkStyle.DIAGONAL) 45f else 0f,
                    position = WatermarkPosition.CENTER,
                    style = style,
                    fontStyle = font,
                    customXNorm = 0.30f,
                    customYNorm = 0.72f,
                    tileSpacingNorm = 0.30f,
                ),
                output = out,
            )
            assertTrue("Watermark failed for $style: ${res.exceptionOrNull()}", res.isSuccess)
            PDDocument.load(out).use { doc ->
                assertEquals(2, doc.numberOfPages)
                val extracted = PDFTextStripper().apply { sortByPosition = false }.getText(doc)
                    .replace(Regex("\\s+"), "")
                assertTrue("Expected PAPERX watermark in $style output, got [$extracted]", extracted.contains("PAPERX"))
            }
        }
    }

    @Test
    fun appendImagesAndPdf_preservesExistingPagesAndContent() = runTest {
        val basePdf = File(workDir, "base.pdf")
        PdfBoxProcessor.createTextPdf(basePdf, listOf("First" to "Original page one text."))

        val extraImg = File(workDir, "extra.png")
        val bmp = Bitmap.createBitmap(500, 700, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawColor(Color.LTGRAY)
        }
        PdfBoxProcessor.writeBitmapAsPng(bmp, extraImg)
        bmp.recycle()

        // Append image in-place
        val imgRes = PdfBoxProcessor.appendImagesToPdf(basePdf, listOf(extraImg), PdfPageSize.FIT, basePdf)
        assertTrue(imgRes.isSuccess)
        assertEquals(2, PdfBoxProcessor.inspect(basePdf).pageCount)

        // Append another PDF in-place
        val secondPdf = File(workDir, "second.pdf")
        PdfBoxProcessor.createTextPdf(secondPdf, listOf("Third" to "Appended third page."))
        val pdfRes = PdfBoxProcessor.appendPdfToPdf(basePdf, secondPdf, basePdf)
        assertTrue(pdfRes.isSuccess)

        PDDocument.load(basePdf).use { doc ->
            assertEquals(3, doc.numberOfPages)
            val txt = PDFTextStripper().getText(doc)
            assertTrue(txt.contains("Original page one text."))
            assertTrue(txt.contains("Appended third page."))
        }
    }

    @Test
    fun edgeDetector_independentLineFitResistsOneSideShadowBulge() {
        val w = 240
        val h = 320
        val scene = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scene)
        canvas.drawColor(Color.rgb(38, 34, 30))
        val paperPaint = Paint().apply { color = Color.rgb(248, 248, 246) }
        // Clean tilted sheet spanning x=[44..198], y=[48..272]
        val sheet = android.graphics.Path().apply {
            moveTo(44f, 48f)
            lineTo(198f, 54f)
            lineTo(202f, 272f)
            lineTo(40f, 268f)
            close()
        }
        canvas.drawPath(sheet, paperPaint)
        // Add a local bright bump/protrusion strictly along the middle of the RIGHT edge
        // (simulating a curved shadow/object touching only one side).
        canvas.drawCircle(216f, 160f, 18f, paperPaint)

        val quad = DocumentEdgeDetector.detectDocumentQuad(scene)
        scene.recycle()
        assertNotNull("Sheet with one-side bulge must still be detected", quad)
        val q = quad!!
        assertTrue(DocumentEdgeDetector.isValidConvexQuad(q))
        // Left, top, and bottom edges must stay accurate and unaffected by the right-side bump.
        assertEquals(44f / 239f, q.topLeft.x, 0.045f)
        assertEquals(48f / 319f, q.topLeft.y, 0.045f)
        assertEquals(40f / 239f, q.bottomLeft.x, 0.045f)
        assertEquals(268f / 319f, q.bottomLeft.y, 0.045f)
        // Right edge line fit must also reject the small bump and stay near x≈198..202.
        assertEquals(198f / 239f, q.topRight.x, 0.055f)
        assertEquals(202f / 239f, q.bottomRight.x, 0.055f)
    }

    @Test
    fun sharePdfQuality_generatesDistinctOptimizedCopiesWithoutModifyingOriginal() = runTest {
        // Create a realistic high-resolution textured document photo (so JPEG tiers diverge clearly).
        val w = 2000
        val h = 2600
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(248, 246, 242))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 35); textSize = 36f }
        for (row in 0 until 42) {
            paint.color = Color.rgb((row * 17) % 120, (row * 29) % 120, (row * 43) % 120)
            canvas.drawText("PaperX Line $row: High density readable document text sample 1234567890", 60f, 80f + row * 58f, paint)
        }
        val rawPhoto = File(workDir, "rich_doc.jpg")
        FileOutputStream(rawPhoto).use { bmp.compress(Bitmap.CompressFormat.JPEG, 96, it) }
        bmp.recycle()

        val origPdf = File(workDir, "original_saved.pdf")
        PdfBoxProcessor.imagesToPdf(
            imageFiles = listOf(rawPhoto),
            pageSize = PdfPageSize.FIT,
            output = origPdf,
            applyQuality = 95,
            maxDimension = 3200,
        ).getOrThrow()
        val origBytesBefore = origPdf.readBytes()

        val highOut = ShareExportUtils.createTempShareFile(context, "Report.pdf", "high")
        val medOut = ShareExportUtils.createTempShareFile(context, "Report.pdf", "medium")
        val lowOut = ShareExportUtils.createTempShareFile(context, "Report.pdf", "low")

        PdfBoxProcessor.exportPdfForSharing(origPdf, SharePdfQuality.HIGH, highOut).getOrThrow()
        PdfBoxProcessor.exportPdfForSharing(origPdf, SharePdfQuality.MEDIUM, medOut).getOrThrow()
        PdfBoxProcessor.exportPdfForSharing(origPdf, SharePdfQuality.LOW, lowOut).getOrThrow()

        println("PAPERX_SIZE_REPORT orig=${origPdf.length()} high=${highOut.length()} med=${medOut.length()} low=${lowOut.length()}")

        // Original PDF must remain byte-for-byte untouched.
        assertTrue(origBytesBefore.contentEquals(origPdf.readBytes()))
        // Tiers must strictly decrease in size (or Low < Medium < High).
        assertTrue("Expected MEDIUM (${medOut.length()}) < HIGH (${highOut.length()})", medOut.length() < highOut.length())
        assertTrue("Expected LOW (${lowOut.length()}) < MEDIUM (${medOut.length()})", lowOut.length() < medOut.length())

        // Every shared copy must resolve cleanly via FileProvider content:// URI.
        val shareUri = ShareExportUtils.getShareUri(context, medOut)
        assertEquals("content", shareUri.scheme)
        assertTrue(shareUri.toString().contains("fileprovider"))

        // Verify FIT page dimensions stay mobile-friendly (no horizontal overflow).
        PDDocument.load(medOut).use { doc ->
            val page = doc.getPage(0)
            assertTrue("Expected width <= 600pt for portrait mobile fit, got ${page.mediaBox.width}", page.mediaBox.width <= 600f)
            assertEquals(page.mediaBox.width, page.cropBox.width, 0.5f)
        }
    }

    @Test
    fun editPdf_savesAnnotationsAndWatermarksTogetherWithoutRasterizing() = runTest {
        val src = File(workDir, "edit_wm_src.pdf")
        PdfBoxProcessor.createTextPdf(
            src,
            listOf(
                "Invoice" to "Original vector invoice line 1.",
                "Terms" to "Original vector terms line 2.",
            ),
        )
        val out = File(workDir, "edit_wm_out.pdf")
        val annotations = listOf(
            EditorAnnotation.TextNote(
                id = 1L,
                pageIndex = 0,
                xNorm = 0.2f,
                yNorm = 0.2f,
                text = "VerifiedNote",
                colorArgb = Color.rgb(214, 10, 10),
            ),
        )
        val watermarks = listOf(
            WatermarkConfig(
                text = "PAID_STAMP",
                colorArgb = Color.rgb(21, 128, 61),
                fontSizePt = 40f,
                opacity = 0.45f,
                rotationDegrees = 35f,
                style = WatermarkStyle.DIAGONAL,
                targetPages = setOf(0),
            ),
        )
        val res = PdfBoxProcessor.applyAnnotationsAndSave(src, annotations, out, watermarks = watermarks)
        assertTrue(res.isSuccess)

        PDDocument.load(out).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val stripper = PDFTextStripper().apply { sortByPosition = false }
            stripper.startPage = 1; stripper.endPage = 1
            val p1 = stripper.getText(doc).replace(Regex("\\s+"), "")
            assertTrue("Original vector text preserved", p1.contains("Originalvectorinvoiceline1."))
            assertTrue("Annotation text embedded", p1.contains("VerifiedNote"))
            assertTrue("Watermark embedded on page 1", p1.contains("PAID_STAMP"))

            stripper.startPage = 2; stripper.endPage = 2
            val p2 = stripper.getText(doc).replace(Regex("\\s+"), "")
            assertTrue("Page 2 original vector text preserved", p2.contains("Originalvectortermsline2."))
            assertTrue("Page 2 must not get page-1 watermark", !p2.contains("PAID_STAMP"))
        }
    }
}
