package com.paperx.pdfeditor.pdf

import android.graphics.Bitmap
import android.graphics.Color
import androidx.camera.core.ImageProxy
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin, 100% offline document edge & quadrilateral detector.
 * Works on both captured bitmaps and live CameraX Y-plane preview frames.
 */
object DocumentEdgeDetector {
    private const val ANALYSIS_MAX_DIM = 256
    private const val MIN_AREA_FRACTION = 0.14f
    private const val MAX_AREA_FRACTION = 0.94f
    private const val MIN_SIDE_FRACTION = 0.18f
    private const val MIN_INTERIOR_ANGLE_DEG = 42.0
    private const val MAX_INTERIOR_ANGLE_DEG = 138.0
    private const val MIN_EDGE_SUPPORT_RATIO = 0.45f
    private const val MIN_MEAN_EDGE_GRADIENT = 14f

    /** Result of analyzing a live camera frame, carrying rotated frame dimensions for overlay mapping. */
    data class LiveDetectionResult(
        val quad: DocumentQuad?,
        val frameWidth: Int,
        val frameHeight: Int,
    )

    /**
     * Detects the dominant document quadrilateral in [bitmap], or null if no clear,
     * high-confidence document boundary is found.
     */
    fun detectDocumentQuad(bitmap: Bitmap): DocumentQuad? {
        if (bitmap.width < 16 || bitmap.height < 16) return null
        val scale = min(1f, ANALYSIS_MAX_DIM.toFloat() / max(bitmap.width, bitmap.height).toFloat())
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
     * Y-plane, accounting for [ImageProxy.ImageInfo.rotationDegrees], and returns rotated
     * frame dimensions so callers can align overlays precisely with PreviewView.
     */
    fun detectFromImageProxyWithInfo(image: ImageProxy): LiveDetectionResult {
        val plane = image.planes.firstOrNull()
            ?: return LiveDetectionResult(null, image.width, image.height)
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val srcW = image.width
        val srcH = image.height
        val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360
        val outBaseW = if (rotation == 90 || rotation == 270) srcH else srcW
        val outBaseH = if (rotation == 90 || rotation == 270) srcW else srcH
        if (srcW < 16 || srcH < 16) return LiveDetectionResult(null, outBaseW, outBaseH)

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
        return LiveDetectionResult(
            quad = detectFromLuminance(luma, w, h),
            frameWidth = outBaseW,
            frameHeight = outBaseH,
        )
    }

    /** Backwards-compatible convenience wrapper for CameraX [ImageProxy]. */
    fun detectFromImageProxy(image: ImageProxy): DocumentQuad? =
        detectFromImageProxyWithInfo(image).quad

    /**
     * Maps a normalized [quad] in camera-frame coordinates ([frameWidth] x [frameHeight])
     * into viewport pixel coordinates ([viewWidth] x [viewHeight]) accounting for
     * `PreviewView.ScaleType.FILL_CENTER` center-cropping (or `FIT_CENTER` letterboxing).
     */
    fun mapNormalizedQuadToViewport(
        quad: DocumentQuad,
        frameWidth: Int,
        frameHeight: Int,
        viewWidth: Float,
        viewHeight: Float,
        isFillCenter: Boolean = true,
    ): DocumentQuad {
        if (frameWidth <= 0 || frameHeight <= 0 || viewWidth <= 0f || viewHeight <= 0f) {
            return quad
        }
        val scale = if (isFillCenter) {
            max(viewWidth / frameWidth.toFloat(), viewHeight / frameHeight.toFloat())
        } else {
            min(viewWidth / frameWidth.toFloat(), viewHeight / frameHeight.toFloat())
        }
        val scaledW = frameWidth * scale
        val scaledH = frameHeight * scale
        val offsetX = (viewWidth - scaledW) * 0.5f
        val offsetY = (viewHeight - scaledH) * 0.5f

        fun mapPt(pt: NormalizedPoint): NormalizedPoint {
            val px = pt.x * scaledW + offsetX
            val py = pt.y * scaledH + offsetY
            return NormalizedPoint(px / viewWidth, py / viewHeight)
        }

        return DocumentQuad(
            topLeft = mapPt(quad.topLeft),
            topRight = mapPt(quad.topRight),
            bottomRight = mapPt(quad.bottomRight),
            bottomLeft = mapPt(quad.bottomLeft),
        )
    }

    /**
     * Core luminance-based document detector.
     * Applies smoothing, background-border contrast + Otsu thresholding, morphological
     * opening/closing to suppress noise & thin shadows, largest connected-component quad
     * fitting, geometric angle checks, and gradient edge-alignment verification so cluttered
     * tables or blank surfaces return `null` instead of false-positive rectangles.
     */
    internal fun detectFromLuminance(rawLuma: IntArray, width: Int, height: Int): DocumentQuad? {
        if (width < 16 || height < 16) return null
        val smooth = boxBlur3x3(rawLuma, width, height)
        val borderStats = computeBorderLuminance(smooth, width, height)
        val gradMag = computeGradientMagnitude(smooth, width, height)
        val otsu = computeOtsuThreshold(smooth)

        // Reject completely flat / uniform frames early
        if (computeGlobalRange(smooth) < 28) return null

        // Candidate 1: bright paper over darker desk/surface (most real-world scans).
        val brightThreshold = max(otsu, (borderStats.median + 24).coerceAtMost(245))
        val brightCandidate = runMaskCandidate(
            smooth = smooth,
            width = width,
            height = height,
            gradMag = gradMag,
        ) { lum -> lum >= brightThreshold }
        if (brightCandidate != null) return brightCandidate

        // Candidate 2: colored/tinted paper contrasting against a uniform background border.
        val diffThreshold = max(32, (borderStats.mad * 2.8f).roundToInt())
        if (borderStats.mad <= 26f) {
            val diffCandidate = runMaskCandidate(
                smooth = smooth,
                width = width,
                height = height,
                gradMag = gradMag,
            ) { lum -> abs(lum - borderStats.median) >= diffThreshold }
            if (diffCandidate != null) return diffCandidate
        }

        // No blind full-frame Sobel fallback: return null when confidence is low so UI
        // never falsely claims "Document detected" over desks, shadows, or clutter.
        return null
    }

    private inline fun runMaskCandidate(
        smooth: IntArray,
        width: Int,
        height: Int,
        gradMag: IntArray,
        predicate: (Int) -> Boolean,
    ): DocumentQuad? {
        val rawMask = BooleanArray(smooth.size)
        var fgCount = 0
        for (i in smooth.indices) {
            if (predicate(smooth[i])) {
                rawMask[i] = true
                fgCount++
            }
        }
        val fraction = fgCount.toFloat() / smooth.size.toFloat()
        if (fraction !in 0.12f..0.90f) return null

        // Morphological open (remove isolated noise specks) then close (bridge small dark text/shadow gaps).
        val cleaned = morphClose(morphOpen(rawMask, width, height), width, height)
        val candidate = extractBestComponentQuad(cleaned, width, height) ?: return null
        if (!isValidDocumentQuad(candidate.quad, candidate.componentAreaFraction)) return null

        // Confirm the detected rectangle actually lies along real luminance edges.
        if (!hasStrongEdgeAlignment(candidate.quad, gradMag, width, height)) return null

        // Reject giant border-hugging rectangles that span nearly the whole frame with almost no margin.
        if (isMostlyFrameBorder(candidate.quad) && candidate.componentAreaFraction > 0.86f) return null

        return candidate.quad
    }

    private data class ComponentQuad(val quad: DocumentQuad, val componentAreaFraction: Float)

    private data class Line2D(val nx: Float, val ny: Float, val c: Float) {
        fun distanceTo(x: Float, y: Float): Float = abs(nx * x + ny * y - c)
    }

    private fun extractBestComponentQuad(mask: BooleanArray, width: Int, height: Int): ComponentQuad? {
        val total = width * height
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val maxX = (width - 1).coerceAtLeast(1).toFloat()
        val maxY = (height - 1).coerceAtLeast(1).toFloat()

        var bestScore = -1f
        var bestResult: ComponentQuad? = null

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
            var borderHits = 0
            val boundaryX = ArrayList<Float>(512)
            val boundaryY = ArrayList<Float>(512)

            while (head < tail) {
                val idx = queue[head++]
                val x = idx % width
                val y = idx / width
                val onFrameBorder = x == 0 || y == 0 || x == width - 1 || y == height - 1
                if (onFrameBorder) borderHits++

                val isBoundary = onFrameBorder ||
                    !mask[idx - 1] || !mask[idx + 1] ||
                    !mask[idx - width] || !mask[idx + width]
                if (isBoundary) {
                    boundaryX.add(x.toFloat())
                    boundaryY.add(y.toFloat())
                }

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

            val areaFrac = tail.toFloat() / total.toFloat()
            if (areaFrac < MIN_AREA_FRACTION * 0.72f) continue

            val seedQuad = orderCorners(
                listOf(
                    NormalizedPoint(tlx / maxX, tly / maxY),
                    NormalizedPoint(trx / maxX, try_ / maxY),
                    NormalizedPoint(brx / maxX, bry / maxY),
                    NormalizedPoint(blx / maxX, bly / maxY),
                ),
            )
            val quad = refineQuadByIndependentLineFitting(
                seed = seedQuad,
                boundaryX = boundaryX,
                boundaryY = boundaryY,
                maxX = maxX,
                maxY = maxY,
            ) ?: seedQuad

            if (!isValidConvexQuad(quad)) continue

            val quadArea = abs(polygonArea(quad.asList())).coerceAtLeast(0.001f)
            // Rectangularity: real paper sheets fill almost their entire bounding quad (0.72..1.0),
            // whereas irregular clutter/shadows/L-shapes have low fill ratio.
            val fillRatio = (areaFrac / quadArea).coerceIn(0f, 1.2f)
            if (fillRatio < 0.70f) continue

            // Penalize components bleeding heavily along the outer frame border (background regions).
            val borderFrac = borderHits.toFloat() / (2f * (width + height)).coerceAtLeast(1f)
            if (borderFrac > 0.65f) continue

            val score = areaFrac * fillRatio * (1f - borderFrac * 0.5f)
            if (score > bestScore) {
                bestScore = score
                bestResult = ComponentQuad(quad, areaFrac)
            }
        }
        return bestResult
    }

    /**
     * Fits 4 independent straight lines (top, right, bottom, left) to the component's
     * outer boundary pixels using deterministic trimmed RANSAC + orthogonal least squares,
     * then intersects adjacent lines for crisp, independent TL/TR/BR/BL corners.
     *
     * Because each edge is fitted robustly on its own boundary segment (rejecting up to ~35%
     * outlier pixels), a curved bulge, finger, or shadow protrusion along one edge cannot
     * bend or pull the other 3 edges or unrelated corners.
     */
    private fun refineQuadByIndependentLineFitting(
        seed: DocumentQuad,
        boundaryX: ArrayList<Float>,
        boundaryY: ArrayList<Float>,
        maxX: Float,
        maxY: Float,
    ): DocumentQuad? {
        if (boundaryX.size < 40) return null
        val pts = seed.asList().map { it.x * maxX to it.y * maxY }
        val inlierTol = max(2.2f, max(maxX, maxY) * 0.014f)
        val bandTol = max(10f, max(maxX, maxY) * 0.09f)

        val sideBuckets = Array(4) { ArrayList<Int>(boundaryX.size / 4 + 8) }
        for (i in boundaryX.indices) {
            val px = boundaryX[i]
            val py = boundaryY[i]
            var bestSide = -1
            var bestDist = bandTol
            for (s in 0..3) {
                val (ax, ay) = pts[s]
                val (bx, by) = pts[(s + 1) % 4]
                val abx = bx - ax
                val aby = by - ay
                val lenSq = abx * abx + aby * aby
                if (lenSq < 16f) continue
                val t = ((px - ax) * abx + (py - ay) * aby) / lenSq
                // Skip corner transition zones so rounded corners/bulges don't skew side fits.
                if (t < 0.12f || t > 0.88f) continue
                val projX = ax + t * abx
                val projY = ay + t * aby
                val d = hypot(px - projX, py - projY)
                if (d < bestDist) {
                    bestDist = d
                    bestSide = s
                }
            }
            if (bestSide >= 0) sideBuckets[bestSide].add(i)
        }

        val lines = arrayOfNulls<Line2D>(4)
        for (s in 0..3) {
            val bucket = sideBuckets[s]
            if (bucket.size < 8) return null
            val fitted = fitRobustLine(boundaryX, boundaryY, bucket, inlierTol) ?: return null
            lines[s] = fitted
        }

        val top = lines[0]!!
        val right = lines[1]!!
        val bottom = lines[2]!!
        val left = lines[3]!!

        val tl = intersectLines(left, top) ?: return null
        val tr = intersectLines(top, right) ?: return null
        val br = intersectLines(right, bottom) ?: return null
        val bl = intersectLines(bottom, left) ?: return null

        val rawCorners = listOf(tl, tr, br, bl)
        // Reject wildly extrapolated intersections (e.g., nearly parallel edge fit).
        for ((cx, cy) in rawCorners) {
            val nx = cx / maxX
            val ny = cy / maxY
            if (nx !in -0.06f..1.06f || ny !in -0.06f..1.06f) return null
        }
        val refined = orderCorners(
            rawCorners.map { (cx, cy) -> NormalizedPoint(cx / maxX, cy / maxY) },
        )
        return if (isValidConvexQuad(refined)) refined else null
    }

    /**
     * Deterministic pair-consensus (RANSAC-style) + orthogonal least-squares line refit.
     * Avoids any randomness so live preview corners stay stable frame-to-frame.
     */
    private fun fitRobustLine(
        xs: ArrayList<Float>,
        ys: ArrayList<Float>,
        indices: ArrayList<Int>,
        inlierTol: Float,
    ): Line2D? {
        val n = indices.size
        if (n < 4) return null

        // Sample up to 16 evenly spaced anchor points across the segment (~120 candidate pairs).
        val sampleCount = min(n, 16)
        val step = n.toFloat() / sampleCount.toFloat()
        var bestLine: Line2D? = null
        var bestInliers = 0
        var bestErrorSum = Float.MAX_VALUE

        for (i in 0 until sampleCount) {
            val idxA = indices[(i * step).toInt().coerceIn(0, n - 1)]
            val ax = xs[idxA]
            val ay = ys[idxA]
            for (j in i + 1 until sampleCount) {
                val idxB = indices[(j * step).toInt().coerceIn(0, n - 1)]
                val bx = xs[idxB]
                val by = ys[idxB]
                val dx = bx - ax
                val dy = by - ay
                val len = hypot(dx, dy)
                if (len < 6f) continue
                val nx = -dy / len
                val ny = dx / len
                val c = nx * ax + ny * ay

                var inliers = 0
                var errSum = 0f
                for (k in indices) {
                    val d = abs(nx * xs[k] + ny * ys[k] - c)
                    if (d <= inlierTol) {
                        inliers++
                        errSum += d
                    }
                }
                if (inliers > bestInliers || (inliers == bestInliers && errSum < bestErrorSum)) {
                    bestInliers = inliers
                    bestErrorSum = errSum
                    bestLine = Line2D(nx, ny, c)
                }
            }
        }

        val initial = bestLine ?: return null
        if (bestInliers < max(4, (n * 0.45f).toInt())) return null

        // Orthogonal least-squares (2D PCA) refit strictly on consensus inliers.
        var meanX = 0.0
        var meanY = 0.0
        var count = 0
        for (k in indices) {
            if (initial.distanceTo(xs[k], ys[k]) <= inlierTol) {
                meanX += xs[k]
                meanY += ys[k]
                count++
            }
        }
        if (count < 4) return initial
        meanX /= count
        meanY /= count

        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (k in indices) {
            if (initial.distanceTo(xs[k], ys[k]) <= inlierTol) {
                val dx = xs[k] - meanX
                val dy = ys[k] - meanY
                sxx += dx * dx
                syy += dy * dy
                sxy += dx * dy
            }
        }
        val theta = 0.5 * kotlin.math.atan2(2.0 * sxy, sxx - syy)
        // Tangent is (cos(theta), sin(theta)); unit normal is (-sin(theta), cos(theta)).
        val nx = (-kotlin.math.sin(theta)).toFloat()
        val ny = kotlin.math.cos(theta).toFloat()
        val c = (nx * meanX + ny * meanY).toFloat()
        return Line2D(nx, ny, c)
    }

    private fun intersectLines(a: Line2D, b: Line2D): Pair<Float, Float>? {
        val det = a.nx * b.ny - b.nx * a.ny
        if (abs(det) < 0.12f) return null // Reject near-parallel lines (< ~7 deg apart)
        val x = (a.c * b.ny - b.c * a.ny) / det
        val y = (a.nx * b.c - b.nx * a.c) / det
        return x to y
    }

    private fun isValidDocumentQuad(quad: DocumentQuad, componentAreaFraction: Float): Boolean {
        if (!isValidConvexQuad(quad)) return false
        val pts = quad.asList()
        val quadArea = abs(polygonArea(pts))
        if (quadArea !in MIN_AREA_FRACTION..MAX_AREA_FRACTION) return false
        if (componentAreaFraction / quadArea < 0.70f) return false

        // Reject sharp sliver/diamond shapes: all 4 interior corners must be roughly rectangular.
        for (i in 0..3) {
            val prev = pts[(i + 3) % 4]
            val curr = pts[i]
            val next = pts[(i + 1) % 4]
            val angleDeg = interiorAngleDegrees(prev, curr, next)
            if (angleDeg < MIN_INTERIOR_ANGLE_DEG || angleDeg > MAX_INTERIOR_ANGLE_DEG) {
                return false
            }
        }

        // Aspect ratio sanity check (avoid ultra-thin strips/shadows).
        val topW = hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y)
        val botW = hypot(pts[2].x - pts[3].x, pts[2].y - pts[3].y)
        val leftH = hypot(pts[3].x - pts[0].x, pts[3].y - pts[0].y)
        val rightH = hypot(pts[2].x - pts[1].x, pts[2].y - pts[1].y)
        val avgW = (topW + botW) * 0.5f
        val avgH = (leftH + rightH) * 0.5f
        val aspect = max(avgW, avgH) / min(avgW, avgH).coerceAtLeast(0.01f)
        if (aspect > 3.2f) return false

        return true
    }

    private fun interiorAngleDegrees(
        a: NormalizedPoint,
        vertex: NormalizedPoint,
        c: NormalizedPoint,
    ): Double {
        val v1x = (a.x - vertex.x).toDouble()
        val v1y = (a.y - vertex.y).toDouble()
        val v2x = (c.x - vertex.x).toDouble()
        val v2y = (c.y - vertex.y).toDouble()
        val mag = hypot(v1x, v1y) * hypot(v2x, v2y)
        if (mag <= 1e-6) return 0.0
        val cosTheta = ((v1x * v2x + v1y * v2y) / mag).coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(cosTheta))
    }

    private fun isMostlyFrameBorder(quad: DocumentQuad): Boolean {
        val margin = 0.025f
        var touching = 0
        for (p in quad.asList()) {
            if (p.x <= margin || p.x >= 1f - margin || p.y <= margin || p.y >= 1f - margin) {
                touching++
            }
        }
        return touching >= 3
    }

    /**
     * Samples the luminance gradient magnitude along each of the 4 quad edges
     * (within a ±2px band) to confirm real paper borders exist rather than shadows/noise.
     */
    private fun hasStrongEdgeAlignment(
        quad: DocumentQuad,
        gradMag: IntArray,
        w: Int,
        h: Int,
    ): Boolean {
        val pts = quad.asList()
        var supportedSides = 0
        var totalMeanGrad = 0f

        for (s in 0..3) {
            val a = pts[s]
            val b = pts[(s + 1) % 4]
            val samples = 18
            var strongCount = 0
            var sideSum = 0f
            for (k in 1 until samples) {
                val t = k.toFloat() / samples.toFloat()
                val px = ((a.x + (b.x - a.x) * t) * (w - 1)).roundToInt().coerceIn(0, w - 1)
                val py = ((a.y + (b.y - a.y) * t) * (h - 1)).roundToInt().coerceIn(0, h - 1)
                var localMax = 0
                for (dy in -2..2) {
                    val yy = (py + dy).coerceIn(0, h - 1)
                    val row = yy * w
                    for (dx in -2..2) {
                        val xx = (px + dx).coerceIn(0, w - 1)
                        val g = gradMag[row + xx]
                        if (g > localMax) localMax = g
                    }
                }
                sideSum += localMax
                if (localMax >= 24) strongCount++
            }
            val avg = sideSum / (samples - 1).toFloat()
            totalMeanGrad += avg
            val supportRatio = strongCount.toFloat() / (samples - 1).toFloat()
            if (supportRatio >= MIN_EDGE_SUPPORT_RATIO) supportedSides++
        }

        val overallMean = totalMeanGrad / 4f
        return supportedSides >= 3 && overallMean >= MIN_MEAN_EDGE_GRADIENT
    }

    private fun computeGradientMagnitude(src: IntArray, w: Int, h: Int): IntArray {
        val mag = IntArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val gx = -src[(y - 1) * w + (x - 1)] + src[(y - 1) * w + (x + 1)] -
                    2 * src[y * w + (x - 1)] + 2 * src[y * w + (x + 1)] -
                    src[(y + 1) * w + (x - 1)] + src[(y + 1) * w + (x + 1)]
                val gy = -src[(y - 1) * w + (x - 1)] - 2 * src[(y - 1) * w + x] - src[(y - 1) * w + (x + 1)] +
                    src[(y + 1) * w + (x - 1)] + 2 * src[(y + 1) * w + x] + src[(y + 1) * w + (x + 1)]
                // Normalize Sobel output to ~0..255 scale
                mag[y * w + x] = (abs(gx) + abs(gy)) / 4
            }
        }
        return mag
    }

    private fun morphOpen(src: BooleanArray, w: Int, h: Int): BooleanArray =
        dilate3x3(erode3x3(src, w, h), w, h)

    private fun morphClose(src: BooleanArray, w: Int, h: Int): BooleanArray =
        erode3x3(dilate3x3(src, w, h), w, h)

    private fun erode3x3(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val dst = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                var all = true
                outer@ for (dy in -1..1) {
                    val row = (y + dy) * w
                    for (dx in -1..1) {
                        if (!src[row + x + dx]) {
                            all = false
                            break@outer
                        }
                    }
                }
                dst[y * w + x] = all
            }
        }
        return dst
    }

    private fun dilate3x3(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val dst = BooleanArray(w * h)
        for (y in 0 until h) {
            val y0 = (y - 1).coerceAtLeast(0)
            val y1 = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val x0 = (x - 1).coerceAtLeast(0)
                val x1 = (x + 1).coerceAtMost(w - 1)
                var any = false
                outer@ for (yy in y0..y1) {
                    val row = yy * w
                    for (xx in x0..x1) {
                        if (src[row + xx]) {
                            any = true
                            break@outer
                        }
                    }
                }
                dst[y * w + x] = any
            }
        }
        return dst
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

    private fun computeGlobalRange(luma: IntArray): Int {
        var minV = 255
        var maxV = 0
        for (v in luma) {
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        return maxV - minV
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
        for (i in 0..3) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (cross <= 0.0005f) return false
        }
        for (i in 0..3) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            if (hypot(b.x - a.x, b.y - a.y) < MIN_SIDE_FRACTION) return false
        }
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

/**
 * Temporal stabilizer for live camera document detection.
 * Prevents corner flickering using exponential moving average smoothing and hysteresis
 * (requires [confirmFrames] consecutive detections to show, holds briefly across [holdMissFrames]).
 */
class DocumentQuadSmoother(
    private val alpha: Float = 0.35f,
    private val confirmFrames: Int = 2,
    private val holdMissFrames: Int = 3,
    private val snapJumpThreshold: Float = 0.18f,
) {
    private var smoothed: DocumentQuad? = null
    private var pending: DocumentQuad? = null
    private var hitStreak = 0
    private var missStreak = 0

    fun update(detected: DocumentQuad?): DocumentQuad? {
        if (detected == null) {
            missStreak++
            if (missStreak >= holdMissFrames) {
                smoothed = null
                pending = null
                hitStreak = 0
            }
            return smoothed
        }

        missStreak = 0
        val current = smoothed
        if (current == null) {
            val prevPending = pending
            pending = detected
            hitStreak = if (prevPending != null && averageCornerShift(prevPending, detected) < snapJumpThreshold) {
                hitStreak + 1
            } else {
                1
            }
            if (hitStreak >= confirmFrames) {
                smoothed = detected
                pending = null
            }
            return smoothed
        }

        val shift = averageCornerShift(current, detected)
        smoothed = if (shift > snapJumpThreshold) {
            // Camera moved sharply to a new document — snap cleanly instead of lagging behind.
            detected
        } else {
            DocumentQuad(
                topLeft = lerp(current.topLeft, detected.topLeft, alpha),
                topRight = lerp(current.topRight, detected.topRight, alpha),
                bottomRight = lerp(current.bottomRight, detected.bottomRight, alpha),
                bottomLeft = lerp(current.bottomLeft, detected.bottomLeft, alpha),
            )
        }
        return smoothed
    }

    fun reset() {
        smoothed = null
        pending = null
        hitStreak = 0
        missStreak = 0
    }

    private fun lerp(a: NormalizedPoint, b: NormalizedPoint, t: Float) = NormalizedPoint(
        x = a.x + (b.x - a.x) * t,
        y = a.y + (b.y - a.y) * t,
    )

    private fun averageCornerShift(a: DocumentQuad, b: DocumentQuad): Float {
        val pa = a.asList()
        val pb = b.asList()
        var sum = 0f
        for (i in 0..3) {
            sum += hypot(pa[i].x - pb[i].x, pa[i].y - pb[i].y)
        }
        return sum * 0.25f
    }
}
