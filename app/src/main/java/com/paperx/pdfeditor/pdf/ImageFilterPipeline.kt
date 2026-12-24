package com.paperx.pdfeditor.pdf

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ImageFilterPipeline {
    const val DEFAULT_MAX_DECODE_DIMENSION = 3200
    const val LOW_RAM_MAX_DIMENSION = 1800
    const val MID_RAM_MAX_DIMENSION = 2200
    const val STANDARD_RAM_MAX_DIMENSION = 2560

    @Volatile
    private var deviceIsLowRam: Boolean = false

    @Volatile
    private var deviceMemoryClassMb: Int = 256

    /**
     * Records the current device memory tier so bitmap decoding and processing automatically
     * cap peak allocations on low-RAM hardware without threading [Context] everywhere.
     */
    fun configureDeviceMemoryProfile(context: Context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice ?: false
        // Ignore bogus <32 MB defaults returned by stubbed JVM environments (e.g., Robolectric).
        val reportedMc = am?.memoryClass ?: 256
        val effectiveMc = if (reportedMc >= 32) reportedMc else 256
        configureDeviceMemoryProfile(
            isLowRamDevice = isLowRam,
            memoryClassMb = effectiveMc,
        )
    }

    internal fun configureDeviceMemoryProfile(isLowRamDevice: Boolean, memoryClassMb: Int) {
        deviceIsLowRam = isLowRamDevice
        deviceMemoryClassMb = memoryClassMb.coerceAtLeast(32)
    }

    internal fun resetDeviceMemoryProfileForTest() {
        deviceIsLowRam = false
        deviceMemoryClassMb = 256
    }

    /**
     * Caps [requested] bitmap dimension based on device memory class and low-RAM status.
     */
    fun resolveMaxDimension(
        requested: Int,
        isLowRamDevice: Boolean = deviceIsLowRam,
        memoryClassMb: Int = deviceMemoryClassMb,
    ): Int {
        val safeRequested = requested.coerceAtLeast(16)
        val deviceCap = when {
            isLowRamDevice || memoryClassMb <= 128 -> LOW_RAM_MAX_DIMENSION
            memoryClassMb <= 192 -> MID_RAM_MAX_DIMENSION
            memoryClassMb < 256 -> STANDARD_RAM_MAX_DIMENSION
            else -> DEFAULT_MAX_DECODE_DIMENSION
        }
        return min(safeRequested, deviceCap)
    }

    /**
     * Chooses a safe CameraX capture target resolution that stays sharp for document text
     * while avoiding 12–108 MP JPEG spikes on constrained devices.
     */
    fun recommendedCaptureSize(
        isLowRamDevice: Boolean = deviceIsLowRam,
        memoryClassMb: Int = deviceMemoryClassMb,
    ): Size = when {
        isLowRamDevice || memoryClassMb <= 128 -> Size(1920, 1440)
        memoryClassMb <= 256 -> Size(2560, 1920)
        else -> Size(3264, 2448)
    }

    fun recommendedCaptureSize(context: Context): Size {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice ?: false
        val reportedMc = am?.memoryClass ?: 256
        val effectiveMc = if (reportedMc >= 32) reportedMc else 256
        return recommendedCaptureSize(
            isLowRamDevice = isLowRam,
            memoryClassMb = effectiveMc,
        )
    }

    /**
     * Decodes [file] safely within device-adaptive [maxDimension] limits. Uses power-of-two
     * `inSampleSize` during decode to avoid allocating huge raw bitmaps before scaling.
     */
    fun decodeSampledBitmap(file: File, maxDimension: Int = DEFAULT_MAX_DECODE_DIMENSION): Bitmap? {
        if (!file.exists()) return null
        val effectiveMax = resolveMaxDimension(maxDimension)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        val largest = max(bounds.outWidth, bounds.outHeight)
        while ((largest / (sampleSize * 2)) >= effectiveMax) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val exifDegrees = readExifRotation(file)
        val oriented = if (exifDegrees != 0) {
            try {
                rotateBitmap(raw, exifDegrees, recycleSource = true)
            } catch (t: Throwable) {
                if (!raw.isRecycled) raw.recycle()
                throw t
            }
        } else {
            raw
        }

        val outMax = max(oriented.width, oriented.height)
        val capThreshold = if (deviceIsLowRam || deviceMemoryClassMb <= 128) {
            effectiveMax
        } else {
            (effectiveMax * 1.05f).roundToInt()
        }
        return if (outMax > capThreshold) {
            val scale = effectiveMax.toFloat() / outMax.toFloat()
            val tw = max(1, (oriented.width * scale).roundToInt())
            val th = max(1, (oriented.height * scale).roundToInt())
            try {
                val scaled = Bitmap.createScaledBitmap(oriented, tw, th, true)
                if (scaled !== oriented && !oriented.isRecycled) oriented.recycle()
                scaled
            } catch (t: Throwable) {
                if (!oriented.isRecycled) oriented.recycle()
                throw t
            }
        } else {
            oriented
        }
    }

    internal fun readExifRotation(file: File): Int = runCatching {
        when (ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)

    fun rotateBitmap(source: Bitmap, degrees: Int, recycleSource: Boolean = false): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return source
        val matrix = Matrix().apply { postRotate(norm.toFloat()) }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (recycleSource && rotated !== source) source.recycle()
        return rotated
    }

    fun cropBitmap(source: Bitmap, crop: NormalizedRect, recycleSource: Boolean = false): Bitmap {
        val clamped = crop.clamped()
        if (clamped.isFullPage) return source
        val x = (clamped.left * source.width).roundToInt().coerceIn(0, source.width - 1)
        val y = (clamped.top * source.height).roundToInt().coerceIn(0, source.height - 1)
        val w = ((clamped.right - clamped.left) * source.width).roundToInt().coerceIn(1, source.width - x)
        val h = ((clamped.bottom - clamped.top) * source.height).roundToInt().coerceIn(1, source.height - y)
        val cropped = Bitmap.createBitmap(source, x, y, w, h)
        if (recycleSource && cropped !== source) source.recycle()
        return cropped
    }

    /**
     * Applies high-quality perspective rectification using the 4 normalized clockwise corners
     * in [quad]. Preserves native cropped resolution and aspect ratio.
     */
    fun warpPerspective(
        source: Bitmap,
        quad: DocumentQuad,
        recycleSource: Boolean = false,
    ): Bitmap {
        val clamped = quad.clamped()
        if (clamped.isFullPage || !DocumentEdgeDetector.isValidConvexQuad(clamped)) {
            return source
        }
        val sw = source.width.toFloat()
        val sh = source.height.toFloat()

        val tlx = clamped.topLeft.x * sw
        val tly = clamped.topLeft.y * sh
        val trx = clamped.topRight.x * sw
        val try_ = clamped.topRight.y * sh
        val brx = clamped.bottomRight.x * sw
        val bry = clamped.bottomRight.y * sh
        val blx = clamped.bottomLeft.x * sw
        val bly = clamped.bottomLeft.y * sh

        val topW = hypot(trx - tlx, try_ - tly)
        val bottomW = hypot(brx - blx, bry - bly)
        val leftH = hypot(blx - tlx, bly - tly)
        val rightH = hypot(brx - trx, bry - try_)

        val rawW = max(topW, bottomW)
        val rawH = max(leftH, rightH)
        val correctedAspect = estimatePerspectiveAspectRatio(
            tlx, tly, trx, try_, brx, bry, blx, bly, sw, sh, rawW / rawH.coerceAtLeast(1f),
        )
        val maxSide = max(source.width, source.height).toFloat()
        val (dstWf, dstHf) = if (correctedAspect >= 1f) {
            val w = rawW.coerceIn(16f, maxSide)
            w to (w / correctedAspect).coerceIn(16f, maxSide)
        } else {
            val h = rawH.coerceIn(16f, maxSide)
            (h * correctedAspect).coerceIn(16f, maxSide) to h
        }
        val dstW = dstWf.roundToInt().coerceIn(16, max(source.width, source.height))
        val dstH = dstHf.roundToInt().coerceIn(16, max(source.width, source.height))

        val srcPts = floatArrayOf(tlx, tly, trx, try_, brx, bry, blx, bly)
        val dstPts = floatArrayOf(0f, 0f, dstW.toFloat(), 0f, dstW.toFloat(), dstH.toFloat(), 0f, dstH.toFloat())

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        if (!ok) return cropBitmap(source, clamped.toBoundingRect(), recycleSource = recycleSource)

        val result = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        if (recycleSource && result !== source) source.recycle()
        return result
    }

    /**
     * Estimates the true width/height aspect ratio of a planar rectangle photographed at an angle
     * using Zhang's single-view focal-length geometry centered at the image midpoint.
     * Falls back cleanly to [fallbackAspect] whenever the quad is nearly fronto-parallel or
     * when vanishing-point terms are ill-conditioned.
     *
     * Note: A 4-point planar homography corrects tilt/perspective on flat sheets only;
     * it cannot flatten physically curled or arched pages.
     */
    private fun estimatePerspectiveAspectRatio(
        tlx: Float, tly: Float,
        trx: Float, try_: Float,
        brx: Float, bry: Float,
        blx: Float, bly: Float,
        imgW: Float, imgH: Float,
        fallbackAspect: Float,
    ): Float {
        val u0 = imgW * 0.5
        val v0 = imgH * 0.5
        val m1x = tlx - u0; val m1y = tly - v0
        val m2x = trx - u0; val m2y = try_ - v0
        val m3x = blx - u0; val m3y = bly - v0
        val m4x = brx - u0; val m4y = bry - v0

        fun cross2(ax: Double, ay: Double, bx: Double, by: Double) = ax * by - ay * bx
        val denom1 = cross2(m2x - m4x, m2y - m4y, m3x - m4x, m3y - m4y)
        val denom2 = cross2(m3x - m4x, m3y - m4y, m2x - m4x, m2y - m4y)
        if (abs(denom1) < 1e-3 || abs(denom2) < 1e-3) return fallbackAspect

        val k2 = cross2(m1x - m4x, m1y - m4y, m3x - m4x, m3y - m4y) / denom1
        val k3 = cross2(m1x - m4x, m1y - m4y, m2x - m4x, m2y - m4y) / denom2
        if (abs(k2 - 1.0) < 0.04 && abs(k3 - 1.0) < 0.04) return fallbackAspect

        val a = k2 * m2x - m1x; val b = k2 * m2y - m1y; val c = k2 - 1.0
        val d = k3 * m3x - m1x; val e = k3 * m3y - m1y; val g = k3 - 1.0
        if (abs(c * g) < 1e-4) return fallbackAspect
        val f2 = -((a * d + b * e) / (c * g))
        if (f2 <= 100.0 || !f2.isFinite()) return fallbackAspect

        val num = a * a + b * b + c * c * f2
        val den = d * d + e * e + g * g * f2
        if (num <= 1.0 || den <= 1.0) return fallbackAspect
        val ratio = kotlin.math.sqrt(num / den).toFloat()
        return if (ratio.isFinite() && ratio in (fallbackAspect * 0.55f)..(fallbackAspect * 1.8f)) {
            ratio.coerceIn(0.32f, 3.1f)
        } else {
            fallbackAspect
        }
    }

    /**
     * Builds a combined ColorMatrix for the requested [filter] plus user [brightness] (-100..100)
     * and [contrast] (0.5..2.0) adjustments.
     */
    fun buildColorMatrix(
        filter: ScanFilter,
        brightness: Float = 0f,
        contrast: Float = 1f,
    ): ColorMatrix {
        val base = when (filter) {
            ScanFilter.ORIGINAL -> ColorMatrix()
            ScanFilter.GRAYSCALE -> ColorMatrix().apply { setSaturation(0f) }
            ScanFilter.BLACK_AND_WHITE -> {
                // High-contrast monochrome threshold: crisp black text on pure white paper.
                val c = 3.8f
                val offset = (-0.5f * c + 0.5f) * 255f + 28f
                val gray = ColorMatrix().apply { setSaturation(0f) }
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, offset,
                        0f, c, 0f, 0f, offset,
                        0f, 0f, c, 0f, offset,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ).also { it.postConcat(gray) }
            }
            ScanFilter.ENHANCED -> {
                // Document whitening + crisp contrast boost with subtle saturation preservation.
                val c = 1.38f
                val offset = (-0.5f * c + 0.5f) * 255f + 18f
                val sat = ColorMatrix().apply { setSaturation(1.08f) }
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, offset,
                        0f, c, 0f, 0f, offset,
                        0f, 0f, c, 0f, offset,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ).also { it.postConcat(sat) }
            }
            ScanFilter.LIGHT -> {
                // Brightens dim indoor scans and reduces paper shadows softly.
                val c = 1.12f
                val offset = (-0.5f * c + 0.5f) * 255f + 38f
                val sat = ColorMatrix().apply { setSaturation(0.86f) }
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, offset,
                        0f, c, 0f, 0f, offset,
                        0f, 0f, c, 0f, offset,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ).also { it.postConcat(sat) }
            }
            ScanFilter.MAGIC_COLOR -> {
                // Vibrant CamScanner-style color clarity: white paper, vivid inks/stamps/logos.
                val c = 1.52f
                val offset = (-0.5f * c + 0.5f) * 255f + 24f
                val sat = ColorMatrix().apply { setSaturation(1.48f) }
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, offset,
                        0f, c, 0f, 0f, offset,
                        0f, 0f, c, 0f, offset,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ).also { it.postConcat(sat) }
            }
        }

        val clampedBrightness = brightness.coerceIn(-100f, 100f)
        val clampedContrast = contrast.coerceIn(0.5f, 2.0f)
        val hasAdjustment = abs(clampedBrightness) > 0.5f || abs(clampedContrast - 1f) > 0.01f
        if (hasAdjustment) {
            val translate = (-0.5f * clampedContrast + 0.5f) * 255f + (clampedBrightness * 1.6f)
            val adj = ColorMatrix(
                floatArrayOf(
                    clampedContrast, 0f, 0f, 0f, translate,
                    0f, clampedContrast, 0f, 0f, translate,
                    0f, 0f, clampedContrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
            adj.postConcat(base)
            return adj
        }
        return base
    }

    fun applyFilter(
        source: Bitmap,
        filter: ScanFilter,
        brightness: Float = 0f,
        contrast: Float = 1f,
        recycleSource: Boolean = false,
    ): Bitmap {
        val noChange = filter == ScanFilter.ORIGINAL &&
            abs(brightness) <= 0.5f &&
            abs(contrast - 1f) <= 0.01f
        if (noChange) return source

        if (filter == ScanFilter.BLACK_AND_WHITE) {
            return try {
                applyAdaptiveBlackAndWhite(source, brightness, contrast)
            } finally {
                if (recycleSource && !source.isRecycled) source.recycle()
            }
        }

        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(result)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(buildColorMatrix(filter, brightness, contrast))
            }
            canvas.drawBitmap(source, 0f, 0f, paint)
            result
        } catch (t: Throwable) {
            if (!result.isRecycled) result.recycle()
            throw t
        } finally {
            if (recycleSource && result !== source && !source.isRecycled) source.recycle()
        }
    }

    /**
     * Produces a crisp, high-legibility monochrome scan using Otsu-guided soft thresholding
     * processed strictly **row-by-row** with a single reusable [IntArray] buffer of size `width`.
     * Peak extra heap allocation is `O(width)` instead of `3 * width * height`.
     */
    internal fun applyAdaptiveBlackAndWhite(
        source: Bitmap,
        brightness: Float,
        contrast: Float,
    ): Bitmap {
        val w = source.width
        val h = source.height
        val row = IntArray(w)
        val hist = IntArray(256)

        // Pass 1: build luminance histogram row-by-row without copying full image pixels
        for (y in 0 until h) {
            source.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val p = row[x]
                val luma = ((Color.red(p) * 77 + Color.green(p) * 150 + Color.blue(p) * 29) shr 8).coerceIn(0, 255)
                hist[luma]++
            }
        }

        // Compute Otsu threshold midway between ink and paper class means so thin ink stays pure black
        val total = w.toLong() * h.toLong()
        var sumAll = 0.0
        for (t in 0..255) sumAll += t * hist[t]
        var sumBg = 0.0
        var wBg = 0L
        var maxVar = -1.0
        var bestPivot = 160.0
        for (t in 0..255) {
            wBg += hist[t]
            if (wBg == 0L) continue
            val wFg = total - wBg
            if (wFg == 0L) break
            sumBg += t * hist[t]
            val mBg = sumBg / wBg
            val mFg = (sumAll - sumBg) / wFg
            val between = wBg.toDouble() * wFg.toDouble() * (mBg - mFg) * (mBg - mFg)
            if (between > maxVar) {
                maxVar = between
                bestPivot = (mBg + mFg) * 0.5
            }
        }

        // Precompute 256-entry LUT so pass 2 maps each pixel in O(1)
        val pivot = (bestPivot.toFloat() - brightness.coerceIn(-100f, 100f) * 0.65f).coerceIn(32f, 224f)
        val halfBand = (32f / contrast.coerceIn(0.5f, 2.0f)).coerceIn(10f, 64f)
        val low = pivot - halfBand
        val high = pivot + halfBand
        val span = (high - low).coerceAtLeast(1f)
        val lut = IntArray(256) { yIdx ->
            val y = yIdx.toFloat()
            val v = when {
                y <= low -> 0
                y >= high -> 255
                else -> (((y - low) / span) * 255f).roundToInt().coerceIn(0, 255)
            }
            Color.rgb(v, v, v)
        }

        // Pass 2: write thresholded output row-by-row reusing the same single-row buffer
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            for (y in 0 until h) {
                source.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    val p = row[x]
                    val luma = ((Color.red(p) * 77 + Color.green(p) * 150 + Color.blue(p) * 29) shr 8).coerceIn(0, 255)
                    row[x] = lut[luma]
                }
                result.setPixels(row, 0, w, 0, y, w, 1)
            }
            return result
        } catch (t: Throwable) {
            if (!result.isRecycled) result.recycle()
            throw t
        }
    }

    /**
     * Renders a small thumbnail showing how [source] looks with [filter] applied.
     */
    fun renderFilterThumbnail(source: Bitmap, filter: ScanFilter, maxThumbDim: Int = 112): Bitmap {
        val largest = max(source.width, source.height).coerceAtLeast(1)
        val scale = (maxThumbDim.toFloat() / largest.toFloat()).coerceAtMost(1f)
        val tw = max(1, (source.width * scale).roundToInt())
        val th = max(1, (source.height * scale).roundToInt())
        val thumb = Bitmap.createScaledBitmap(source, tw, th, true)
        return if (filter == ScanFilter.ORIGINAL) {
            thumb
        } else {
            applyFilter(thumb, filter, recycleSource = true)
        }
    }

    /**
     * Renders the cropped/perspective-corrected base bitmap before filter/brightness/contrast.
     * Useful in the editor so slider drags don't re-decode the JPEG every frame.
     */
    fun renderGeometryBase(
        page: ScannedPage,
        maxDimension: Int = 1800,
        applyCrop: Boolean = true,
    ): Bitmap? {
        val base = decodeSampledBitmap(File(page.originalPath), maxDimension) ?: return null
        val rotated = try {
            rotateBitmap(base, page.rotationDegrees, recycleSource = true)
        } catch (t: Throwable) {
            if (!base.isRecycled) base.recycle()
            throw t
        }
        if (!applyCrop) return rotated
        val quad = page.cropQuad
        return try {
            when {
                quad != null && !quad.isFullPage && DocumentEdgeDetector.isValidConvexQuad(quad) ->
                    warpPerspective(rotated, quad, recycleSource = true)
                !page.cropRect.isFullPage ->
                    cropBitmap(rotated, page.cropRect, recycleSource = true)
                else -> rotated
            }
        } catch (t: Throwable) {
            if (!rotated.isRecycled) rotated.recycle()
            throw t
        }
    }

    fun renderProcessedPage(page: ScannedPage, maxDimension: Int = 1800): Bitmap? {
        val geom = renderGeometryBase(page, maxDimension, applyCrop = true) ?: return null
        return applyFilter(
            source = geom,
            filter = page.filter,
            brightness = page.brightness,
            contrast = page.contrast,
            recycleSource = true,
        )
    }

    fun saveProcessedJpeg(bitmap: Bitmap, destFile: File, quality: Int = 88): File {
        destFile.parentFile?.mkdirs()
        FileOutputStream(destFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(25, 100), out)
        }
        return destFile
    }
}
