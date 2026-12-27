package com.nearserver.app.core.files

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.nearserver.app.core.model.FileModel
import com.nearserver.app.core.model.MediaCategory
import com.nearserver.app.core.util.Lang
import java.io.File

/** A top-level storage volume the user can browse. */
data class StorageRoot(
    val name: String,
    val path: String,
    val removable: Boolean = false,
)

/** Reads the device filesystem for the File Manager (requires all-files access). */
object FileRepository {

    /** Localized label for a storage root (safe across language switches / surviving ViewModels). */
    fun displayName(root: StorageRoot): String =
        if (root.removable) Lang.tr("Karta SD / USB", "SD card / USB")
        else Lang.tr("Pamięć wewnętrzna", "Internal storage")

    /** Browsable roots: internal shared storage + any removable (SD/USB) volumes. */
    fun roots(context: Context): List<StorageRoot> {
        val result = mutableListOf<StorageRoot>()

        Environment.getExternalStorageDirectory()?.let {
            result.add(StorageRoot(Lang.tr("Pamięć wewnętrzna", "Internal storage"), it.absolutePath, removable = false))
        }

        runCatching {
            context.getExternalFilesDirs(null)
                .filterNotNull()
                .drop(1)
                .forEach { dir ->
                    val root = dir.absolutePath.substringBefore("/Android/")
                    if (root.isNotBlank() && File(root).exists()) {
                        result.add(StorageRoot(Lang.tr("Karta SD / USB", "SD card / USB"), root, removable = true))
                    }
                }
        }

        return result.distinctBy { it.path }
    }

    /** List a directory: folders first, then files, alphabetically. */
    fun list(dir: File, showHidden: Boolean = false): List<FileModel> {
        val children = dir.listFiles() ?: return emptyList()
        return children.asSequence()
            .filter { showHidden || !it.isHidden }
            .map { FileModel.from(it) }
            .sortedWith(
                compareByDescending<FileModel> { it.isDirectory }.thenBy { it.name.lowercase() },
            )
            .toList()
    }

    fun canList(path: String): Boolean = runCatching { File(path).canRead() }.getOrDefault(false)

    /**
     * All files of a category across the whole device. Images/video/audio come from
     * MediaStore; documents are collected from the Documents + Downloads folders.
     */
    fun queryCategory(context: Context, category: MediaCategory): List<FileModel> = when (category) {
        MediaCategory.IMAGE -> queryMediaStore(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        MediaCategory.VIDEO -> queryMediaStore(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        MediaCategory.AUDIO -> queryMediaStore(context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
        MediaCategory.DOCUMENT -> queryDocuments()
        else -> emptyList()
    }

    @Suppress("DEPRECATION")
    private fun queryMediaStore(context: Context, uri: Uri): List<FileModel> {
        val projection = arrayOf(MediaStore.MediaColumns.DATA)
        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        val out = ArrayList<FileModel>()
        runCatching {
            context.contentResolver.query(uri, projection, null, null, sortOrder)?.use { cursor ->
                val dataIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataIdx) ?: continue
                    val file = File(path)
                    if (file.exists() && file.isFile) out.add(FileModel.from(file))
                }
            }
        }
        return out
    }

    @Suppress("DEPRECATION")
    private fun queryDocuments(): List<FileModel> {
        val dirs = listOfNotNull(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        )
        val out = ArrayList<FileModel>()
        dirs.forEach { walkForDocuments(it, depth = 4, out = out) }
        return out
    }

    private fun walkForDocuments(dir: File, depth: Int, out: MutableList<FileModel>) {
        if (depth < 0) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isHidden) continue
            if (child.isDirectory) {
                walkForDocuments(child, depth - 1, out)
            } else {
                val model = FileModel.from(child)
                if (model.category == MediaCategory.DOCUMENT) out.add(model)
            }
        }
    }
}
