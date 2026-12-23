package com.example.pdf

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
    ERASER("Erase"),
}

data class InkSwatch(val name: String, val color: Color, val argb: Int)
