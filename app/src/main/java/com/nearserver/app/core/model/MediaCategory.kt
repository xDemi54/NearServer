package com.nearserver.app.core.model

/**
 * High-level classification of a file, used for automatic categorisation in the
 * File Manager and Media modules.
 */
enum class MediaCategory {
    VIDEO,
    AUDIO,
    IMAGE,
    DOCUMENT,
    ARCHIVE,
    APK,
    OTHER;

    companion object {
        private val VIDEO_EXT = setOf("mp4", "mkv", "avi", "webm", "mov", "flv", "wmv", "m4v", "3gp", "ts", "mpg", "mpeg")
        private val AUDIO_EXT = setOf("mp3", "flac", "aac", "wav", "ogg", "m4a", "opus", "wma", "amr")
        private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "tiff", "svg")
        private val DOC_EXT = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "rtf", "odt", "epub")
        private val ARCHIVE_EXT = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
        private val APK_EXT = setOf("apk", "apks", "xapk", "apkm")

        /** Resolve a category from a bare file extension (without the leading dot). */
        fun fromExtension(extension: String): MediaCategory = when (extension.lowercase()) {
            in VIDEO_EXT -> VIDEO
            in AUDIO_EXT -> AUDIO
            in IMAGE_EXT -> IMAGE
            in DOC_EXT -> DOCUMENT
            in ARCHIVE_EXT -> ARCHIVE
            in APK_EXT -> APK
            else -> OTHER
        }
    }
}
