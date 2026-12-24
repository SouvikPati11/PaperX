package com.paperx.pdfeditor.pdf

import androidx.compose.ui.graphics.Color

data class PdfMetadata(
    val pageCount: Int,
    val sizeBytes: Long,
    val isPasswordProtected: Boolean,
    val title: String? = null,
)

data class PdfSearchHit(
    val pageIndex: Int,
    val snippet: String,
    val matchCount: Int,
)

enum class ScanFilter(val label: String) {
    ORIGINAL("Original"),
    BLACK_AND_WHITE("B&W"),
    GRAYSCALE("Grayscale"),
    ENHANCED("Enhanced"),
    LIGHT("Light"),
    MAGIC_COLOR("Magic Color"),
}

/**
 * Normalized rectangle in [0f..1f] coordinates relative to the top-left of a rendered page.
 */
data class NormalizedRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    fun clamped(): NormalizedRect {
        val l = left.coerceIn(0f, 0.9f)
        val t = top.coerceIn(0f, 0.9f)
        val r = right.coerceIn(l + 0.08f, 1f)
        val b = bottom.coerceIn(t + 0.08f, 1f)
        return NormalizedRect(l, t, r, b)
    }

    val isFullPage: Boolean
        get() = left <= 0.01f && top <= 0.01f && right >= 0.99f && bottom >= 0.99f
}

data class NormalizedPoint(val x: Float, val y: Float)

/**
 * Four normalized document corners ordered clockwise: TL, TR, BR, BL.
 */
data class DocumentQuad(
    val topLeft: NormalizedPoint = NormalizedPoint(0f, 0f),
    val topRight: NormalizedPoint = NormalizedPoint(1f, 0f),
    val bottomRight: NormalizedPoint = NormalizedPoint(1f, 1f),
    val bottomLeft: NormalizedPoint = NormalizedPoint(0f, 1f),
) {
    fun asList(): List<NormalizedPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun clamped(): DocumentQuad = DocumentQuad(
        topLeft = NormalizedPoint(topLeft.x.coerceIn(0f, 1f), topLeft.y.coerceIn(0f, 1f)),
        topRight = NormalizedPoint(topRight.x.coerceIn(0f, 1f), topRight.y.coerceIn(0f, 1f)),
        bottomRight = NormalizedPoint(bottomRight.x.coerceIn(0f, 1f), bottomRight.y.coerceIn(0f, 1f)),
        bottomLeft = NormalizedPoint(bottomLeft.x.coerceIn(0f, 1f), bottomLeft.y.coerceIn(0f, 1f)),
    )

    val isFullPage: Boolean
        get() = topLeft.x <= 0.02f && topLeft.y <= 0.02f &&
            topRight.x >= 0.98f && topRight.y <= 0.02f &&
            bottomRight.x >= 0.98f && bottomRight.y >= 0.98f &&
            bottomLeft.x <= 0.02f && bottomLeft.y >= 0.98f

    fun toBoundingRect(): NormalizedRect {
        val xs = listOf(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
        val ys = listOf(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)
        return NormalizedRect(xs.min(), ys.min(), xs.max(), ys.max()).clamped()
    }

    companion object {
        fun fullPage(): DocumentQuad = DocumentQuad()

        fun fromRect(rect: NormalizedRect): DocumentQuad {
            val r = rect.clamped()
            return DocumentQuad(
                topLeft = NormalizedPoint(r.left, r.top),
                topRight = NormalizedPoint(r.right, r.top),
                bottomRight = NormalizedPoint(r.right, r.bottom),
                bottomLeft = NormalizedPoint(r.left, r.bottom),
            )
        }
    }
}

enum class ExportQuality(
    val label: String,
    val maxDimension: Int,
    val jpegQuality: Int,
    val losslessBw: Boolean,
    val description: String,
) {
    HIGH_QUALITY("High Quality", 3200, 90, true, "Sharp text & balanced size (recommended)"),
    STANDARD("Standard", 2000, 78, false, "Great clarity with smaller file size"),
    COMPACT("Smaller File", 1400, 56, false, "Compact file for quick sharing"),
}

enum class SharePdfQuality(
    val label: String,
    val maxDimension: Int,
    val jpegQuality: Int,
    val description: String,
) {
    HIGH("High Quality", 3000, 90, "Crisp text & full detail for printing or archiving"),
    MEDIUM("Medium Quality", 1800, 72, "Balanced clarity and smaller size for sharing"),
    LOW("Low Quality", 1150, 48, "Compact file size with readable text"),
}

enum class WatermarkStyle(val label: String) {
    SIMPLE_TEXT("Simple Text"),
    CENTERED("Centered"),
    DIAGONAL("Diagonal"),
    TILED("Repeated/Tiled"),
    TOP_LEFT("Top-left"),
    TOP_RIGHT("Top-right"),
    BOTTOM_LEFT("Bottom-left"),
    BOTTOM_RIGHT("Bottom-right"),
    CUSTOM("Custom Position"),
}

enum class WatermarkFontStyle(val label: String) {
    HELVETICA("Helvetica"),
    HELVETICA_BOLD("Bold"),
    HELVETICA_OBLIQUE("Italic"),
    TIMES_ROMAN("Serif"),
    TIMES_BOLD("Serif Bold"),
    COURIER_BOLD("Mono"),
}

enum class WatermarkPosition(val label: String) {
    CENTER("Center"),
    TOP_LEFT("Top Left"),
    TOP_RIGHT("Top Right"),
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_RIGHT("Bottom Right"),
    TILED("Tiled"),
}

data class WatermarkConfig(
    val text: String,
    val colorArgb: Int,
    val fontSizePt: Float = 42f,
    val opacity: Float = 0.30f,
    val rotationDegrees: Float = 45f,
    val position: WatermarkPosition = WatermarkPosition.CENTER,
    /** Zero-based page indices to watermark, or null to apply to all pages. */
    val targetPages: Set<Int>? = null,
    val style: WatermarkStyle? = null,
    val fontStyle: WatermarkFontStyle = WatermarkFontStyle.HELVETICA_BOLD,
    /** Normalized custom anchor (0..1 from top-left) used when style == CUSTOM. */
    val customXNorm: Float = 0.5f,
    val customYNorm: Float = 0.5f,
    /** Normalized spacing fraction between tiled watermark repetitions (0.18..0.55). */
    val tileSpacingNorm: Float = 0.34f,
) {
    val effectiveStyle: WatermarkStyle
        get() = style ?: when (position) {
            WatermarkPosition.TILED -> WatermarkStyle.TILED
            WatermarkPosition.TOP_LEFT -> WatermarkStyle.TOP_LEFT
            WatermarkPosition.TOP_RIGHT -> WatermarkStyle.TOP_RIGHT
            WatermarkPosition.BOTTOM_LEFT -> WatermarkStyle.BOTTOM_LEFT
            WatermarkPosition.BOTTOM_RIGHT -> WatermarkStyle.BOTTOM_RIGHT
            WatermarkPosition.CENTER -> WatermarkStyle.CENTERED
        }
}

data class ManagedPdfPage(
    val id: Long,
    val sourceFilePath: String,
    val sourcePageIndex: Int,
    val addedRotation: Int = 0,
    val cropRect: NormalizedRect? = null,
    val isDeleted: Boolean = false,
)

enum class EraseMode(val label: String) {
    ANNOTATIONS("Erase Edits"),
    REDACT("Visual Cover"),
}

sealed class EditorAnnotation(open val id: Long, open val pageIndex: Int) {
    data class HighlightRect(
        override val id: Long,
        override val pageIndex: Int,
        val rect: NormalizedRect,
        val colorArgb: Int,
        val alpha: Float = 0.35f,
    ) : EditorAnnotation(id, pageIndex)

    data class FreehandStroke(
        override val id: Long,
        override val pageIndex: Int,
        val points: List<NormalizedPoint>,
        val colorArgb: Int,
        val strokeWidthNorm: Float = 0.006f,
    ) : EditorAnnotation(id, pageIndex)

    data class RedactionStroke(
        override val id: Long,
        override val pageIndex: Int,
        val points: List<NormalizedPoint>,
        val colorArgb: Int = 0xFFFFFFFF.toInt(),
        val strokeWidthNorm: Float = 0.045f,
    ) : EditorAnnotation(id, pageIndex)

    data class TextNote(
        override val id: Long,
        override val pageIndex: Int,
        val xNorm: Float,
        val yNorm: Float,
        val text: String,
        val colorArgb: Int,
        val fontSizePt: Float = 16f,
    ) : EditorAnnotation(id, pageIndex)

    data class SignatureStamp(
        override val id: Long,
        override val pageIndex: Int,
        val rect: NormalizedRect,
        val pngPath: String,
    ) : EditorAnnotation(id, pageIndex)
}

data class ScannedPage(
    val id: Long,
    val originalPath: String,
    val filter: ScanFilter = ScanFilter.ORIGINAL,
    val rotationDegrees: Int = 0,
    val cropRect: NormalizedRect = NormalizedRect(),
    val cropQuad: DocumentQuad? = null,
    /** Brightness offset in [-100f..100f]. */
    val brightness: Float = 0f,
    /** Contrast multiplier in [0.5f..2.0f]. */
    val contrast: Float = 1f,
)

data class PdfCompressionResult(
    val originalBytes: Long,
    val compressedBytes: Long,
    val imagesRecompressed: Int,
)

enum class EditorTool(val label: String) {
    HIGHLIGHT("Highlight"),
    TEXT("Text"),
    DRAW("Draw"),
    SIGNATURE("Signature"),
    WATERMARK("Watermark"),
    ERASER("Erase"),
}

data class InkSwatch(val name: String, val color: Color, val argb: Int)
