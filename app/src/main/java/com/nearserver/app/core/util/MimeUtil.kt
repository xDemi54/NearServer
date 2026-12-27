package com.nearserver.app.core.util

import android.webkit.MimeTypeMap

/** Resolves MIME types for served files, patching formats Android's map misses. */
object MimeUtil {

    private const val DEFAULT = "application/octet-stream"

    // MimeTypeMap is incomplete for several common media containers.
    private val OVERRIDES = mapOf(
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "flv" to "video/x-flv",
        "ts" to "video/mp2t",
        "m4v" to "video/x-m4v",
        "flac" to "audio/flac",
        "opus" to "audio/opus",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "srt" to "application/x-subrip",
        "vtt" to "text/vtt",
        "apk" to "application/vnd.android.package-archive",
    )

    fun fromExtension(extension: String): String {
        val ext = extension.lowercase()
        OVERRIDES[ext]?.let { return it }
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: DEFAULT
    }

    fun fromPath(path: String): String {
        val ext = path.substringAfterLast('.', "")
        return fromExtension(ext)
    }
}
