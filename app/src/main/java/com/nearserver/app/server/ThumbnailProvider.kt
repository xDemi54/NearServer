package com.nearserver.app.server

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import com.nearserver.app.core.model.MediaCategory
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Generates small JPEG thumbnails for the browser landing page so clients load a tiny
 * preview (≈256 px) instead of the full-resolution file. Results are cached in memory.
 */
object ThumbnailProvider {

    private const val MAX_DIM = 256
    private const val JPEG_QUALITY = 70

    private val cache = object : LruCache<String, ByteArray>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    /** JPEG bytes for the item's thumbnail, or null if it has no visual preview. */
    fun get(token: String, file: File, category: MediaCategory): ByteArray? {
        cache.get(token)?.let { return it }

        val bitmap = when (category) {
            MediaCategory.IMAGE -> decodeImage(file)
            MediaCategory.VIDEO -> decodeVideoFrame(file)
            else -> null
        } ?: return null

        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        bitmap.recycle()
        val bytes = out.toByteArray()
        cache.put(token, bytes)
        return bytes
    }

    private fun decodeImage(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0) return null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_DIM)
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        return scaleDown(decoded, MAX_DIM)
    }

    private fun decodeVideoFrame(file: File): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val frame = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            frame?.let { scaleDown(it, MAX_DIM) }
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun sampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w / 2 >= target && h / 2 >= target) {
            w /= 2
            h /= 2
            sample *= 2
        }
        return sample
    }

    private fun scaleDown(src: Bitmap, max: Int): Bitmap {
        val largest = maxOf(src.width, src.height)
        if (largest <= max) return src
        val scale = max.toFloat() / largest
        val nw = (src.width * scale).toInt().coerceAtLeast(1)
        val nh = (src.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, nw, nh, true)
        if (scaled != src) src.recycle()
        return scaled
    }

    fun clear() = cache.evictAll()
}
