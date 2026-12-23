package com.example.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageFilterPipeline {
    fun decodeSampledBitmap(file: File, maxDimension: Int = 1800): Bitmap? {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        val largest = max(bounds.outWidth, bounds.outHeight)
        while (largest / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val exifDegrees = readExifRotation(file)
        return if (exifDegrees != 0) rotateBitmap(raw, exifDegrees, recycleSource = true) else raw
    }

    private fun readExifRotation(file: File): Int = runCatching {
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

    fun applyFilter(source: Bitmap, filter: ScanFilter, recycleSource: Boolean = false): Bitmap {
        if (filter == ScanFilter.ORIGINAL) return source
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val matrix = when (filter) {
            ScanFilter.ORIGINAL -> ColorMatrix()
            ScanFilter.GRAYSCALE -> ColorMatrix().apply { setSaturation(0f) }
            ScanFilter.ENHANCED -> {
                // Document whitening + crisp contrast boost
                val contrast = 1.38f
                val offset = (-0.5f * contrast + 0.5f) * 255f + 16f
                ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, offset,
                        0f, contrast, 0f, 0f, offset,
                        0f, 0f, contrast, 0f, offset,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                )
            }
            ScanFilter.BLACK_AND_WHITE -> {
                // High-contrast monochrome document threshold
                val contrast = 3.2f
                val offset = (-0.5f * contrast + 0.5f) * 255f + 24f
                val gray = ColorMatrix().apply { setSaturation(0f) }
                val bw = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, offset,
                        0f, contrast, 0f, 0f, offset,
                        0f, 0f, contrast, 0f, offset,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                )
                bw.postConcat(gray)
                bw
            }
        }
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        if (recycleSource && result !== source) source.recycle()
        return result
    }

    fun renderProcessedPage(page: ScannedPage, maxDimension: Int = 1800): Bitmap? {
        val base = decodeSampledBitmap(File(page.originalPath), maxDimension) ?: return null
        val rotated = rotateBitmap(base, page.rotationDegrees, recycleSource = true)
        val cropped = cropBitmap(rotated, page.cropRect, recycleSource = true)
        return applyFilter(cropped, page.filter, recycleSource = true)
    }

    fun saveProcessedJpeg(bitmap: Bitmap, destFile: File, quality: Int = 88): File {
        destFile.parentFile?.mkdirs()
        FileOutputStream(destFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(25, 100), out)
        }
        return destFile
    }
}
