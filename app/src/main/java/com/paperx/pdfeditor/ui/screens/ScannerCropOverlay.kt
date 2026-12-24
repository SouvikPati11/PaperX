package com.paperx.pdfeditor.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.paperx.pdfeditor.pdf.DocumentEdgeDetector
import com.paperx.pdfeditor.pdf.DocumentQuad
import com.paperx.pdfeditor.pdf.NormalizedPoint
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import kotlin.math.hypot
import kotlin.math.min

/**
 * Interactive 4-corner perspective crop overlay aligned precisely to the fitted image bounds.
 */
@Composable
fun ScannerCropOverlay(
    bitmap: Bitmap,
    quad: DocumentQuad,
    onQuadChange: (DocumentQuad) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val currentQuad by rememberUpdatedState(quad)
    val currentOnChange by rememberUpdatedState(onQuadChange)
    var activeCorner by remember { mutableIntStateOf(-1) }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().testTag("scanner_crop_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        val imgRect = remember(boxW, boxH, bitmap.width, bitmap.height) {
            computeFitRect(boxW, boxH, bitmap.width.toFloat(), bitmap.height.toFloat())
        }
        val handleHitPx = with(density) { 42.dp.toPx() }
        val handleOuterPx = with(density) { 12.dp.toPx() }
        val handleInnerPx = with(density) { 6.dp.toPx() }
        val strokePx = with(density) { 2.5.dp.toPx() }
        val gridPx = with(density) { 1.dp.toPx() }

        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Document crop preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imgRect) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val pts = currentQuad.asList().map { pt ->
                                Offset(
                                    x = imgRect.left + pt.x * imgRect.width,
                                    y = imgRect.top + pt.y * imgRect.height,
                                )
                            }
                            var closestIdx = -1
                            var closestDist = handleHitPx
                            pts.forEachIndexed { idx, p ->
                                val d = hypot(start.x - p.x, start.y - p.y)
                                if (d <= closestDist) {
                                    closestDist = d
                                    closestIdx = idx
                                }
                            }
                            activeCorner = closestIdx
                        },
                        onDragEnd = { activeCorner = -1 },
                        onDragCancel = { activeCorner = -1 },
                        onDrag = { change, _ ->
                            val idx = activeCorner
                            if (idx !in 0..3 || imgRect.width <= 1f || imgRect.height <= 1f) return@detectDragGestures
                            change.consume()
                            val nx = ((change.position.x - imgRect.left) / imgRect.width).coerceIn(0f, 1f)
                            val ny = ((change.position.y - imgRect.top) / imgRect.height).coerceIn(0f, 1f)
                            val updated = when (idx) {
                                0 -> currentQuad.copy(topLeft = NormalizedPoint(nx, ny))
                                1 -> currentQuad.copy(topRight = NormalizedPoint(nx, ny))
                                2 -> currentQuad.copy(bottomRight = NormalizedPoint(nx, ny))
                                else -> currentQuad.copy(bottomLeft = NormalizedPoint(nx, ny))
                            }
                            if (DocumentEdgeDetector.isValidConvexQuad(updated)) {
                                currentOnChange(updated)
                            }
                        },
                    )
                },
        ) {
            val tl = Offset(imgRect.left + currentQuad.topLeft.x * imgRect.width, imgRect.top + currentQuad.topLeft.y * imgRect.height)
            val tr = Offset(imgRect.left + currentQuad.topRight.x * imgRect.width, imgRect.top + currentQuad.topRight.y * imgRect.height)
            val br = Offset(imgRect.left + currentQuad.bottomRight.x * imgRect.width, imgRect.top + currentQuad.bottomRight.y * imgRect.height)
            val bl = Offset(imgRect.left + currentQuad.bottomLeft.x * imgRect.width, imgRect.top + currentQuad.bottomLeft.y * imgRect.height)

            // Dim outside the document quad
            val scrimPath = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(imgRect)
                moveTo(tl.x, tl.y)
                lineTo(tr.x, tr.y)
                lineTo(br.x, br.y)
                lineTo(bl.x, bl.y)
                close()
            }
            drawPath(scrimPath, color = Color.Black.copy(alpha = 0.52f))

            // Subtle thirds guide while dragging
            if (activeCorner >= 0) {
                for (f in listOf(1f / 3f, 2f / 3f)) {
                    val leftMid = Offset(tl.x + (bl.x - tl.x) * f, tl.y + (bl.y - tl.y) * f)
                    val rightMid = Offset(tr.x + (br.x - tr.x) * f, tr.y + (br.y - tr.y) * f)
                    val topMid = Offset(tl.x + (tr.x - tl.x) * f, tl.y + (tr.y - tl.y) * f)
                    val botMid = Offset(bl.x + (br.x - bl.x) * f, bl.y + (br.y - bl.y) * f)
                    drawLine(PaperXWhite.copy(alpha = 0.45f), leftMid, rightMid, gridPx)
                    drawLine(PaperXWhite.copy(alpha = 0.45f), topMid, botMid, gridPx)
                }
            }

            // Quad border
            val quadPath = Path().apply {
                moveTo(tl.x, tl.y)
                lineTo(tr.x, tr.y)
                lineTo(br.x, br.y)
                lineTo(bl.x, bl.y)
                close()
            }
            drawPath(quadPath, color = PaperXRed, style = Stroke(width = strokePx))

            // Corner handles
            listOf(tl, tr, br, bl).forEachIndexed { idx, pt ->
                val isDragging = idx == activeCorner
                drawCircle(
                    color = if (isDragging) PaperXRed else PaperXWhite,
                    radius = if (isDragging) handleOuterPx * 1.25f else handleOuterPx,
                    center = pt,
                )
                drawCircle(
                    color = if (isDragging) PaperXWhite else PaperXRed,
                    radius = handleInnerPx,
                    center = pt,
                )
            }
        }
    }
}

internal fun computeFitRect(containerW: Float, containerH: Float, imgW: Float, imgH: Float): Rect {
    if (containerW <= 0f || containerH <= 0f || imgW <= 0f || imgH <= 0f) {
        return Rect(0f, 0f, containerW, containerH)
    }
    val scale = min(containerW / imgW, containerH / imgH)
    val drawW = imgW * scale
    val drawH = imgH * scale
    val left = (containerW - drawW) / 2f
    val top = (containerH - drawH) / 2f
    return Rect(left, top, left + drawW, top + drawH)
}
