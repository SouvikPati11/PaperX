package com.example.pdf

import android.graphics.Bitmap
import android.graphics.Color
import androidx.camera.core.ImageProxy
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin, 100% offline document edge & quadrilateral detector.
 * Works on both captured bitmaps and live CameraX Y-plane preview frames.
 */
object DocumentEdgeDetector {
    private const val ANALYSIS_MAX_DIM = 180
    private const val MIN_AREA_FRACTION = 0.14f
    private const val MAX_AREA_FRACTION = 0.96f
    private const val MIN_SIDE_FRACTION = 0.18f

    /**
     * Detects the dominant document quadrilateral in [bitmap], or null if no clear
     * document boundary is found.
     */
    fun detectDocumentQuad(bitmap: Bitmap): DocumentQuad? {
        if (bitmap.width < 16 || bitmap.height < 16) return null
        val scale = ANALYSIS_MAX_DIM.toFloat() / max(bitmap.width, bitmap.height).toFloat()
        val w = max(16, (bitmap.width * scale).roundToInt())
        val h = max(16, (bitmap.height * scale).roundToInt())
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
        return try {
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            val luma = IntArray(w * h)
            for (i in pixels.indices) {
                val p = pixels[i]
                luma[i] = (Color.red(p) * 77 + Color.green(p) * 150 + Color.blue(p) * 29) shr 8
            }
            detectFromLuminance(luma, w, h)
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    /**
     * Detects a document quadrilateral directly from a CameraX YUV_420_888 [ImageProxy]
     * Y-plane, accounting for [ImageProxy.ImageInfo.rotationDegrees].
     */
    fun detectFromImageProxy(image: ImageProxy): DocumentQuad? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val srcW = image.width
        val srcH = image.height
        if (srcW < 16 || srcH < 16) return null

        val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360
        val outBaseW = if (rotation == 90 || rotation == 270) srcH else srcW
        val outBaseH = if (rotation == 90 || rotation == 270) srcW else srcH
        val scale = min(1f, ANALYSIS_MAX_DIM.toFloat() / max(outBaseW, outBaseH).toFloat())
        val w = max(16, (outBaseW * scale).roundToInt())
        val h = max(16, (outBaseH * scale).roundToInt())
        val luma = IntArray(w * h)

        for (y in 0 until h) {
            val ny = y.toFloat() / (h - 1).coerceAtLeast(1)
            for (x in 0 until w) {
                val nx = x.toFloat() / (w - 1).coerceAtLeast(1)
                val (snx, sny) = when (rotation) {
                    90 -> ny to (1f - nx)
                    180 -> (1f - nx) to (1f - ny)
                    270 -> (1f - ny) to nx
                    else -> nx to ny
                }
                val sx = (snx * (srcW - 1)).roundToInt().coerceIn(0, srcW - 1)
                val sy = (sny * (srcH - 1)).roundToInt().coerceIn(0, srcH - 1)
                val offset = sy * rowStride + sx * pixelStride
                luma[y * w + x] = if (offset in 0 until buffer.capacity()) {
                    buffer.get(offset).toInt() and 0xFF
                } else {
                    0
                }
            }
        }
        return detectFromLuminance(luma, w, h)
    }

    /**
     * Core luminance-based document detector. Uses a smooth 3x3 box filter,
     * background-border brightness contrast + Otsu threshold, largest foreground
     * connected component, and extreme-corner quadrilateral fitting.
     */
    internal fun detectFromLuminance(rawLuma: IntArray, width: Int, height: Int): DocumentQuad? {
        if (width < 12 || height < 12) return null
        val smooth = boxBlur3x3(rawLuma, width, height)
        val borderStats = computeBorderLuminance(smooth, width, height)
        val otsu = computeOtsuThreshold(smooth)

        // Check whether the document appears brighter than the surrounding surface.
        val brightMask = BooleanArray(width * height)
        val brightThreshold = max(otsu, (borderStats.median + 22).coerceAtMost(245))
        var brightCount = 0
        for (i in smooth.indices) {
            if (smooth[i] >= brightThreshold) {
                brightMask[i] = true
                brightCount++
            }
        }
        val brightFraction = brightCount.toFloat() / smooth.size.toFloat()

        // Try bright foreground component first (most real-world scans).
        val quadFromBright = if (brightFraction in 0.12f..0.94f) {
            extractLargestQuad(brightMask, width, height)
        } else {
            null
        }
        if (quadFromBright != null && isValidConvexQuad(quadFromBright)) {
            return quadFromBright
        }

        // Fallback: contrast deviation from border luminance (handles colored pages or mid-tone desks).
        val diffMask = BooleanArray(width * height)
        var diffCount = 0
        val diffThreshold = max(28, (borderStats.mad * 2.5f).roundToInt())
        for (i in smooth.indices) {
            if (abs(smooth[i] - borderStats.median) >= diffThreshold) {
                diffMask[i] = true
                diffCount++
            }
        }
        val diffFraction = diffCount.toFloat() / smooth.size.toFloat()
        if (diffFraction in 0.12f..0.94f) {
            val quadFromDiff = extractLargestQuad(diffMask, width, height)
            if (quadFromDiff != null && isValidConvexQuad(quadFromDiff)) {
                return quadFromDiff
            }
        }

        // Final fallback: high-gradient edge hull (handles faint paper on near-white background).
        val edgeMask = sobelEdgeMask(smooth, width, height)
        val edgeQuad = extractExtremeQuadFromMask(edgeMask, width, height)
        return if (edgeQuad != null && isValidConvexQuad(edgeQuad)) edgeQuad else null
    }

    private fun extractLargestQuad(mask: BooleanArray, width: Int, height: Int): DocumentQuad? {
        val total = width * height
        val visited = BooleanArray(total)
        val queue = IntArray(total)

        var bestLabelSize = 0
        var bestTLX = 0
        var bestTLY = 0
        var bestTRX = 0
        var bestTRY = 0
        var bestBRX = 0
        var bestBRY = 0
        var bestBLX = 0
        var bestBLY = 0

        for (start in 0 until total) {
            if (!mask[start] || visited[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true

            var minSum = Int.MAX_VALUE
            var maxSum = Int.MIN_VALUE
            var minDiff = Int.MAX_VALUE
            var maxDiff = Int.MIN_VALUE
            var tlx = 0; var tly = 0
            var trx = 0; var try_ = 0
            var brx = 0; var bry = 0
            var blx = 0; var bly = 0

            while (head < tail) {
                val idx = queue[head++]
                val x = idx % width
                val y = idx / width
                val sum = x + y
                val diff = x - y

                if (sum < minSum) { minSum = sum; tlx = x; tly = y }
                if (diff > maxDiff) { maxDiff = diff; trx = x; try_ = y }
                if (sum > maxSum) { maxSum = sum; brx = x; bry = y }
                if (diff < minDiff) { minDiff = diff; blx = x; bly = y }

                if (x > 0) {
                    val n = idx - 1
                    if (mask[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
                }
                if (x + 1 < width) {
                    val n = idx + 1
                    if (mask[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
                }
                if (y > 0) {
                    val n = idx - width
                    if (mask[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
                }
                if (y + 1 < height) {
                    val n = idx + width
                    if (mask[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
                }
            }

            if (tail > bestLabelSize) {
                bestLabelSize = tail
                bestTLX = tlx; bestTLY = tly
                bestTRX = trx; bestTRY = try_
                bestBRX = brx; bestBRY = bry
                bestBLX = blx; bestBLY = bly
            }
        }

        if (bestLabelSize < total * MIN_AREA_FRACTION) return null
        val maxX = (width - 1).coerceAtLeast(1).toFloat()
        val maxY = (height - 1).coerceAtLeast(1).toFloat()
        return orderCorners(
            listOf(
                NormalizedPoint(bestTLX / maxX, bestTLY / maxY),
                NormalizedPoint(bestTRX / maxX, bestTRY / maxY),
                NormalizedPoint(bestBRX / maxX, bestBRY / maxY),
                NormalizedPoint(bestBLX / maxX, bestBLY / maxY),
            ),
        )
    }

    private fun extractExtremeQuadFromMask(mask: BooleanArray, width: Int, height: Int): DocumentQuad? {
        var count = 0
        var minSum = Int.MAX_VALUE
        var maxSum = Int.MIN_VALUE
        var minDiff = Int.MAX_VALUE
        var maxDiff = Int.MIN_VALUE
        var tlx = 0; var tly = 0
        var trx = 0; var try_ = 0
        var brx = 0; var bry = 0
        var blx = 0; var bly = 0

        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                if (!mask[row + x]) continue
                count++
                val sum = x + y
                val diff = x - y
                if (sum < minSum) { minSum = sum; tlx = x; tly = y }
                if (diff > maxDiff) { maxDiff = diff; trx = x; try_ = y }
                if (sum > maxSum) { maxSum = sum; brx = x; bry = y }
                if (diff < minDiff) { minDiff = diff; blx = x; bly = y }
            }
        }
        if (count < (width + height) * 1.2f) return null
        val maxX = (width - 1).coerceAtLeast(1).toFloat()
        val maxY = (height - 1).coerceAtLeast(1).toFloat()
        return orderCorners(
            listOf(
                NormalizedPoint(tlx / maxX, tly / maxY),
                NormalizedPoint(trx / maxX, try_ / maxY),
                NormalizedPoint(brx / maxX, bry / maxY),
                NormalizedPoint(blx / maxX, bly / maxY),
            ),
        )
    }

    private fun boxBlur3x3(src: IntArray, w: Int, h: Int): IntArray {
        val dst = IntArray(w * h)
        for (y in 0 until h) {
            val y0 = (y - 1).coerceAtLeast(0)
            val y1 = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val x0 = (x - 1).coerceAtLeast(0)
                val x1 = (x + 1).coerceAtMost(w - 1)
                var sum = 0
                var count = 0
                for (yy in y0..y1) {
                    val row = yy * w
                    for (xx in x0..x1) {
                        sum += src[row + xx]
                        count++
                    }
                }
                dst[y * w + x] = sum / count
            }
        }
        return dst
    }

    private fun sobelEdgeMask(src: IntArray, w: Int, h: Int): BooleanArray {
        val mag = IntArray(w * h)
        var sum = 0L
        var count = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val gx = -src[(y - 1) * w + (x - 1)] + src[(y - 1) * w + (x + 1)] -
                    2 * src[y * w + (x - 1)] + 2 * src[y * w + (x + 1)] -
                    src[(y + 1) * w + (x - 1)] + src[(y + 1) * w + (x + 1)]
                val gy = -src[(y - 1) * w + (x - 1)] - 2 * src[(y - 1) * w + x] - src[(y - 1) * w + (x + 1)] +
                    src[(y + 1) * w + (x - 1)] + 2 * src[(y + 1) * w + x] + src[(y + 1) * w + (x + 1)]
                val m = abs(gx) + abs(gy)
                mag[y * w + x] = m
                sum += m
                count++
            }
        }
        val avg = if (count > 0) (sum / count).toInt() else 0
        val thresh = max(90, avg * 3)
        val mask = BooleanArray(w * h)
        for (i in mag.indices) {
            if (mag[i] >= thresh) mask[i] = true
        }
        return mask
    }

    private data class BorderStats(val median: Int, val mad: Float)

    private fun computeBorderLuminance(luma: IntArray, w: Int, h: Int): BorderStats {
        val samples = ArrayList<Int>(2 * (w + h))
        for (x in 0 until w) {
            samples.add(luma[x])
            samples.add(luma[(h - 1) * w + x])
        }
        for (y in 1 until h - 1) {
            samples.add(luma[y * w])
            samples.add(luma[y * w + (w - 1)])
        }
        samples.sort()
        val median = samples[samples.size / 2]
        val deviations = samples.map { abs(it - median) }.sorted()
        val mad = deviations[deviations.size / 2].toFloat()
        return BorderStats(median, mad)
    }

    private fun computeOtsuThreshold(luma: IntArray): Int {
        val hist = IntArray(256)
        for (v in luma) hist[v.coerceIn(0, 255)]++
        val total = luma.size
        var sumAll = 0.0
        for (t in 0..255) sumAll += t * hist[t]
        var sumBg = 0.0
        var wBg = 0
        var maxVar = -1.0
        var bestT = 140
        for (t in 0..255) {
            wBg += hist[t]
            if (wBg == 0) continue
            val wFg = total - wBg
            if (wFg == 0) break
            sumBg += t * hist[t]
            val mBg = sumBg / wBg
            val mFg = (sumAll - sumBg) / wFg
            val between = wBg.toDouble() * wFg.toDouble() * (mBg - mFg) * (mBg - mFg)
            if (between > maxVar) {
                maxVar = between
                bestT = t
            }
        }
        return bestT
    }

    /**
     * Orders any 4 corner points deterministically into TL, TR, BR, BL.
     */
    fun orderCorners(points: List<NormalizedPoint>): DocumentQuad {
        require(points.size == 4) { "Expected exactly 4 corner points." }
        val tl = points.minBy { it.x + it.y }
        val br = points.maxBy { it.x + it.y }
        val remaining = points.filter { it !== tl && it !== br }
        val (tr, bl) = if (remaining.size == 2) {
            val a = remaining[0]
            val b = remaining[1]
            if (a.x - a.y >= b.x - b.y) a to b else b to a
        } else {
            points.maxBy { it.x - it.y } to points.minBy { it.x - it.y }
        }
        return DocumentQuad(tl, tr, br, bl).clamped()
    }

    /**
     * Validates that a quad is strictly convex (clockwise in top-left screen coordinates),
     * has reasonable side lengths, and covers a realistic document fraction of the frame.
     */
    fun isValidConvexQuad(quad: DocumentQuad): Boolean {
        val pts = quad.asList()
        // Check clockwise cross-products (y increases downward)
        for (i in 0..3) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (cross <= 0.0005f) return false
        }
        // Check side lengths
        for (i in 0..3) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            if (hypot(b.x - a.x, b.y - a.y) < MIN_SIDE_FRACTION) return false
        }
        // Shoelace area
        val area = abs(polygonArea(pts))
        return area in MIN_AREA_FRACTION..MAX_AREA_FRACTION
    }

    fun polygonArea(pts: List<NormalizedPoint>): Float {
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += a.x * b.y - b.x * a.y
        }
        return sum * 0.5f
    }
}
