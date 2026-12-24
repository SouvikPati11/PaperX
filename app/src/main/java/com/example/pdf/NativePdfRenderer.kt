package com.example.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Thread-safe wrapper around Android native [PdfRenderer] with bounded LRU bitmap caching.
 */
class NativePdfRenderer(file: File) : Closeable {
    private val mutex = Mutex()
    private val pfd: ParcelFileDescriptor =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer: PdfRenderer = PdfRenderer(pfd)

    val pageCount: Int = renderer.pageCount

    private val cacheSizeKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 8L)
        .toInt()
        .coerceIn(8 * 1024, 36 * 1024)

    private val bitmapCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    suspend fun getPageAspectRatios(): List<Float> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val ratios = MutableList(pageCount) { 1.414f }
            for (i in 0 until pageCount) {
                runCatching {
                    renderer.openPage(i).use { page ->
                        if (page.width > 0 && page.height > 0) {
                            ratios[i] = page.height.toFloat() / page.width.toFloat()
                        }
                    }
                }
            }
            ratios
        }
    }

    suspend fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int = 1080,
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (pageIndex !in 0 until pageCount) return@withContext null
        val clampedWidth = targetWidthPx.coerceIn(180, 2400)
        val cacheKey = "${pageIndex}_$clampedWidth"
        bitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        mutex.withLock {
            bitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withLock it }
            runCatching {
                renderer.openPage(pageIndex).use { page ->
                    val ratio = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                    val width = clampedWidth
                    val height = max(1, (width * ratio).roundToInt())
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmapCache.put(cacheKey, bitmap)
                    bitmap
                }
            }.getOrNull()
        }
    }

    override fun close() {
        runCatching { bitmapCache.evictAll() }
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}
