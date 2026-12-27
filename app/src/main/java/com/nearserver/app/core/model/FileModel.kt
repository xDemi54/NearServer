package com.nearserver.app.core.model

import java.io.File

/**
 * Immutable description of a single filesystem entry (file or directory) living on
 * internal storage, an SD card, or a USB-OTG drive.
 *
 * Checksums and media metadata are nullable and computed lazily (on the properties
 * screen) so that listing a large directory stays cheap.
 */
data class FileModel(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val mimeType: String?,
    val category: MediaCategory,
    val childCount: Int = 0,
    val isHidden: Boolean = false,
    // Lazily populated on the "Properties" screen:
    val md5: String? = null,
    val sha256: String? = null,
) {
    val extension: String
        get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()

    companion object {
        /**
         * Build a [FileModel] from a [File]. Categorisation is extension-based; the
         * actual MIME type is passed in by the caller (resolved via Android's
         * MimeTypeMap) so this stays free of framework dependencies.
         */
        fun from(file: File, mimeType: String? = null): FileModel {
            val isDir = file.isDirectory
            val ext = if (isDir) "" else file.name.substringAfterLast('.', "").lowercase()
            return FileModel(
                path = file.absolutePath,
                name = file.name,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else file.length(),
                lastModified = file.lastModified(),
                mimeType = mimeType,
                category = if (isDir) MediaCategory.OTHER else MediaCategory.fromExtension(ext),
                childCount = if (isDir) (file.list()?.size ?: 0) else 0,
                isHidden = file.isHidden,
            )
        }
    }
}
