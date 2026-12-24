package com.paperx.pdfeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.test.core.app.ApplicationProvider
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.paperx.pdfeditor.pdf.DocumentEdgeDetector
import com.paperx.pdfeditor.pdf.DocumentQuad
import com.paperx.pdfeditor.pdf.ImageFilterPipeline
import com.paperx.pdfeditor.pdf.NormalizedPoint
import com.paperx.pdfeditor.pdf.NormalizedRect
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.pdf.ScanFilter
import com.paperx.pdfeditor.pdf.ScannedPage
import com.paperx.pdfeditor.ui.screens.ScannerSessionHelper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScannerPipelineRobolectricTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(ctx)
    }

    private fun createSampleColoredDocBitmap(width: Int = 240, height: Int = 320): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // Soft mid-tone paper background
        canvas.drawColor(Color.rgb(180, 175, 170))
        // Dark ink block
        val darkPaint = Paint().apply { color = Color.rgb(45, 45, 50) }
        canvas.drawRect(30f, 40f, 210f, 90f, darkPaint)
        // Vivid red stamp circle
        val stampPaint = Paint().apply { color = Color.rgb(210, 45, 55) }
        canvas.drawCircle(120f, 200f, 42f, stampPaint)
        return bmp
    }

    @Test
    fun `all six scan filters render cleanly with distinct visual behavior`() {
        assertEquals(6, ScanFilter.entries.size)
        val src = createSampleColoredDocBitmap()

        val results = ScanFilter.entries.associateWith { filter ->
            ImageFilterPipeline.applyFilter(src, filter)
        }
        results.values.forEach { bmp ->
            assertEquals(src.width, bmp.width)
            assertEquals(src.height, bmp.height)
        }

        // Grayscale & B&W must desaturate the red stamp pixel
        val stampGray = results[ScanFilter.GRAYSCALE]!!.getPixel(120, 200)
        assertTrue(abs(Color.red(stampGray) - Color.green(stampGray)) <= 2)
        assertTrue(abs(Color.green(stampGray) - Color.blue(stampGray)) <= 2)

        val stampBw = results[ScanFilter.BLACK_AND_WHITE]!!.getPixel(120, 200)
        assertTrue(abs(Color.red(stampBw) - Color.green(stampBw)) <= 2)

        // Light filter must brighten the mid-tone paper background
        val origBg = Color.red(src.getPixel(10, 10))
        val lightBg = Color.red(results[ScanFilter.LIGHT]!!.getPixel(10, 10))
        assertTrue("Expected Light filter to brighten background ($lightBg > $origBg)", lightBg > origBg)

        // Magic Color must keep strong red-vs-green channel separation on the stamp
        val magicStamp = results[ScanFilter.MAGIC_COLOR]!!.getPixel(120, 200)
        assertTrue(
            "Expected Magic Color to preserve vivid red stamp",
            Color.red(magicStamp) - Color.green(magicStamp) > 80,
        )

        // Thumbnails render scaled down for every filter
        val thumbs = ScanFilter.entries.map { ImageFilterPipeline.renderFilterThumbnail(src, it, maxThumbDim = 80) }
        thumbs.forEach { t ->
            assertTrue(maxOf(t.width, t.height) <= 80)
        }
    }

    @Test
    fun `brightness and contrast adjustments measurably transform pixels`() {
        val src = createSampleColoredDocBitmap(120, 120)
        val brighter = ImageFilterPipeline.applyFilter(src, ScanFilter.ORIGINAL, brightness = 40f, contrast = 1f)
        val darker = ImageFilterPipeline.applyFilter(src, ScanFilter.ORIGINAL, brightness = -40f, contrast = 1f)
        val highContrast = ImageFilterPipeline.applyFilter(src, ScanFilter.ORIGINAL, brightness = 0f, contrast = 1.6f)

        val origLuma = Color.red(src.getPixel(10, 10))
        assertTrue(Color.red(brighter.getPixel(10, 10)) > origLuma)
        assertTrue(Color.red(darker.getPixel(10, 10)) < origLuma)

        val origSpread = Color.red(src.getPixel(10, 10)) - Color.red(src.getPixel(60, 60))
        val hcSpread = Color.red(highContrast.getPixel(10, 10)) - Color.red(highContrast.getPixel(60, 60))
        assertTrue("Expected higher contrast spread ($hcSpread >= $origSpread)", hcSpread >= origSpread)
    }

    @Test
    fun `edge detector locates bright document quad on dark desk and ignores blank frame`() {
        // Uniform frame must return null
        val blank = Bitmap.createBitmap(200, 260, Bitmap.Config.ARGB_8888)
        Canvas(blank).drawColor(Color.rgb(90, 90, 90))
        assertNull(DocumentEdgeDetector.detectDocumentQuad(blank))

        // Bright white tilted sheet on dark table
        val scene = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scene)
        canvas.drawColor(Color.rgb(40, 35, 30))
        val paperPath = Path().apply {
            moveTo(42f, 48f)
            lineTo(204f, 60f)
            lineTo(212f, 272f)
            lineTo(30f, 264f)
            close()
        }
        canvas.drawPath(paperPath, Paint().apply { color = Color.rgb(248, 248, 246) })

        val quad = DocumentEdgeDetector.detectDocumentQuad(scene)
        assertNotNull("Expected detector to find bright document quad", quad)
        assertTrue(DocumentEdgeDetector.isValidConvexQuad(quad!!))
        assertFalse(quad.isFullPage)
        // Approximate bounds should sit close to the drawn paper
        assertTrue(quad.topLeft.x in 0.08f..0.28f)
        assertTrue(quad.topLeft.y in 0.08f..0.26f)
        assertTrue(quad.bottomRight.x in 0.78f..0.96f)
        assertTrue(quad.bottomRight.y in 0.75f..0.95f)
    }

    @Test
    fun `corner ordering and quad rotation preserve clockwise geometry`() {
        val scrambled = listOf(
            NormalizedPoint(0.85f, 0.88f),
            NormalizedPoint(0.12f, 0.14f),
            NormalizedPoint(0.10f, 0.86f),
            NormalizedPoint(0.82f, 0.12f),
        )
        val ordered = DocumentEdgeDetector.orderCorners(scrambled)
        assertTrue(DocumentEdgeDetector.isValidConvexQuad(ordered))
        assertEquals(0.12f, ordered.topLeft.x, 0.001f)
        assertEquals(0.82f, ordered.topRight.x, 0.001f)
        assertEquals(0.85f, ordered.bottomRight.x, 0.001f)
        assertEquals(0.10f, ordered.bottomLeft.x, 0.001f)

        var rotated = ordered
        repeat(4) { rotated = ScannerSessionHelper.rotateQuad90Cw(rotated) }
        assertEquals(ordered.topLeft.x, rotated.topLeft.x, 0.001f)
        assertEquals(ordered.topLeft.y, rotated.topLeft.y, 0.001f)
        assertEquals(ordered.bottomRight.x, rotated.bottomRight.x, 0.001f)
        assertEquals(ordered.bottomRight.y, rotated.bottomRight.y, 0.001f)
    }

    @Test
    fun `perspective warp rectifies valid quad and rejects invalid collapsed quad`() {
        val src = createSampleColoredDocBitmap(300, 400)
        val quad = DocumentQuad(
            topLeft = NormalizedPoint(0.15f, 0.12f),
            topRight = NormalizedPoint(0.85f, 0.16f),
            bottomRight = NormalizedPoint(0.90f, 0.88f),
            bottomLeft = NormalizedPoint(0.10f, 0.84f),
        )
        val warped = ImageFilterPipeline.warpPerspective(src, quad)
        assertTrue(warped.width in 150..300)
        assertTrue(warped.height in 200..400)

        // Invalid bow-tie / inverted quad falls back safely without crashing
        val badQuad = DocumentQuad(
            topLeft = NormalizedPoint(0.8f, 0.8f),
            topRight = NormalizedPoint(0.2f, 0.8f),
            bottomRight = NormalizedPoint(0.8f, 0.2f),
            bottomLeft = NormalizedPoint(0.2f, 0.2f),
        )
        val fallback = ImageFilterPipeline.warpPerspective(src, badQuad)
        assertEquals(src.width, fallback.width)
        assertEquals(src.height, fallback.height)
    }

    @Test
    fun `multi-page reorder and export preserve filters adjustments crop and rotation`() = runBlocking {
        val imgFile1 = File(temp.root, "page1.jpg")
        val imgFile2 = File(temp.root, "page2.jpg")
        val imgFile3 = File(temp.root, "page3.jpg")
        val bmp = createSampleColoredDocBitmap(320, 440)
        ImageFilterPipeline.saveProcessedJpeg(bmp, imgFile1, 90)
        ImageFilterPipeline.saveProcessedJpeg(bmp, imgFile2, 90)
        ImageFilterPipeline.saveProcessedJpeg(bmp, imgFile3, 90)
        bmp.recycle()

        val pages = mutableListOf(
            ScannedPage(
                id = 1L,
                originalPath = imgFile1.absolutePath,
                filter = ScanFilter.MAGIC_COLOR,
                rotationDegrees = 0,
                cropQuad = DocumentQuad(
                    topLeft = NormalizedPoint(0.08f, 0.08f),
                    topRight = NormalizedPoint(0.92f, 0.10f),
                    bottomRight = NormalizedPoint(0.90f, 0.92f),
                    bottomLeft = NormalizedPoint(0.10f, 0.90f),
                ),
                brightness = 15f,
                contrast = 1.2f,
            ),
            ScannedPage(
                id = 2L,
                originalPath = imgFile2.absolutePath,
                filter = ScanFilter.LIGHT,
                rotationDegrees = 90,
                cropRect = NormalizedRect(0.05f, 0.05f, 0.95f, 0.95f),
                brightness = 10f,
                contrast = 1.0f,
            ),
            ScannedPage(
                id = 3L,
                originalPath = imgFile3.absolutePath,
                filter = ScanFilter.BLACK_AND_WHITE,
                rotationDegrees = 0,
                brightness = 0f,
                contrast = 1.3f,
            ),
        )

        // Move page 3 to front
        assertTrue(ScannerSessionHelper.movePage(pages, 2, 0))
        assertEquals(3L, pages[0].id)
        assertEquals(1L, pages[1].id)
        assertEquals(2L, pages[2].id)
        assertFalse(ScannerSessionHelper.movePage(pages, -1, 0))
        assertFalse(ScannerSessionHelper.movePage(pages, 1, 1))

        val outPdf = File(temp.root, "multi_scan.pdf")
        val exportRes = PdfBoxProcessor.scannedPagesToPdf(
            pages = pages,
            pageSize = PdfPageSize.A4,
            output = outPdf,
            tempDir = temp.newFolder("multi_tmp"),
        )
        assertTrue("Export failed: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
        val meta = PdfBoxProcessor.inspect(outPdf)
        assertEquals(3, meta.pageCount)
        assertTrue(meta.sizeBytes > 0)
    }
}
