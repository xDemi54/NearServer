package com.nearserver.app.server

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Renders PDF pages to JPEG with Android's built-in [PdfRenderer], for browsers that
 * cannot show a PDF inside a page (Chrome on Android, most mobile browsers). Desktop
 * browsers with a PDF viewer get the original file instead.
 *
 * PdfRenderer allows one open page at a time and is memory hungry, so all rendering is
 * serialised through [lock] and the output width is clamped.
 */
object PdfPreview {

    private val lock = Any()
    private const val MAX_PAGES_INFO = 1000
    private const val MIN_WIDTH = 320
    private const val MAX_WIDTH = 1600

    /** `{"pages":N,"sizes":[[w,h],…]}` (sizes in PDF points) or null if unreadable. */
    fun infoJson(file: File): String? = synchronized(lock) {
        runCatching {
            open(file).use { opened ->
                val renderer = opened.renderer
                val n = renderer.pageCount
                val sizes = (0 until minOf(n, MAX_PAGES_INFO)).joinToString(",", "[", "]") { i ->
                    renderer.openPage(i).use { p -> "[${p.width},${p.height}]" }
                }
                """{"pages":$n,"sizes":$sizes}"""
            }
        }.getOrNull()
    }

    /** JPEG of page [index] (0-based) about [width] px wide, or null. */
    fun renderPage(file: File, index: Int, width: Int): ByteArray? = synchronized(lock) {
        runCatching {
            open(file).use { opened ->
                val renderer = opened.renderer
                if (index !in 0 until renderer.pageCount) return@use null
                renderer.openPage(index).use { page ->
                    val w = width.coerceIn(MIN_WIDTH, MAX_WIDTH)
                    val h = (w.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, w * 4)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    try {
                        bmp.eraseColor(Color.WHITE) // PDFs are transparent by default
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        ByteArrayOutputStream().use { out ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                            out.toByteArray()
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
            }
        }.getOrNull()
    }

    /** Descriptor + renderer, closed together. */
    private class Opened(val pfd: ParcelFileDescriptor, val renderer: PdfRenderer) : AutoCloseable {
        override fun close() {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }

    private fun open(file: File): Opened {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return try {
            Opened(pfd, PdfRenderer(pfd))
        } catch (e: Exception) {
            pfd.close()
            throw e
        }
    }
}
