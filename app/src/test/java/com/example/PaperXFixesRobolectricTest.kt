package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.data.prefs.PdfPageSize
import com.example.pdf.DocumentEdgeDetector
import com.example.pdf.DocumentQuad
import com.example.pdf.DocumentQuadSmoother
import com.example.pdf.ExportQuality
import com.example.pdf.ImageFilterPipeline
import com.example.pdf.NativePdfRenderer
import com.example.pdf.NormalizedPoint
import com.example.pdf.PdfBoxProcessor
import com.example.pdf.ScanFilter
import com.example.pdf.ScannedPage
import com.example.pdf.WatermarkConfig
import com.example.pdf.WatermarkFontStyle
import com.example.pdf.WatermarkPosition
import com.example.pdf.WatermarkStyle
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
            assertEquals(1800, img.width)
            assertEquals(2400, img.height)
            // Exact match to image dimensions — zero unwanted white bands
            assertEquals(1800f, page.mediaBox.width, 0.5f)
            assertEquals(2400f, page.mediaBox.height, 0.5f)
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

        // Every font style and style preset must embed cleanly and persist after reload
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
                    position = WatermarkPosition.TOP_RIGHT,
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
}
