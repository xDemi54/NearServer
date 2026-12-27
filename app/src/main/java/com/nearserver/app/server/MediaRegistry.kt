package com.nearserver.app.server

import com.nearserver.app.core.model.MediaCategory
import com.nearserver.app.core.util.MimeUtil
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** A file currently exposed by the server under an unguessable [token]. */
data class SharedItem(
    val token: String,
    val file: File,
    val title: String,
    val mimeType: String,
    val category: MediaCategory,
)

/**
 * Thread-safe registry mapping opaque tokens to local files. The server only ever
 * serves files that were explicitly shared here, so arbitrary-path traversal is
 * impossible from the HTTP layer.
 */
class MediaRegistry {

    private val items = ConcurrentHashMap<String, SharedItem>()

    val size: Int get() = items.size

    /** Expose [file] and return its (possibly pre-existing) share entry. */
    fun share(file: File): SharedItem {
        // Reuse a token if this exact path is already shared.
        items.values.firstOrNull { it.file.absolutePath == file.absolutePath }?.let { return it }

        val ext = file.name.substringAfterLast('.', "")
        val item = SharedItem(
            token = newToken(),
            file = file,
            title = file.name,
            mimeType = MimeUtil.fromExtension(ext),
            category = MediaCategory.fromExtension(ext),
        )
        items[item.token] = item
        return item
    }

    fun shareAll(files: Collection<File>): List<SharedItem> = files.map { share(it) }

    fun get(token: String): SharedItem? = items[token]

    /** The share entry for a given absolute file path, or null if not shared. */
    fun itemForPath(path: String): SharedItem? =
        items.values.firstOrNull { it.file.absolutePath == path }

    /** Absolute paths of all currently shared files. */
    fun sharedPaths(): Set<String> = items.values.mapTo(HashSet()) { it.file.absolutePath }

    fun all(): List<SharedItem> = items.values.sortedBy { it.title.lowercase() }

    fun remove(token: String) { items.remove(token) }

    fun clear() = items.clear()

    /** token → absolute path, for persistence. */
    fun snapshot(): Map<String, String> = items.values.associate { it.token to it.file.absolutePath }

    /** Rebuild the registry from a persisted snapshot, skipping files that no longer exist. */
    fun restore(entries: Map<String, String>) {
        items.clear()
        entries.forEach { (token, path) ->
            val file = File(path)
            if (file.exists() && file.isFile) {
                val ext = file.name.substringAfterLast('.', "")
                items[token] = SharedItem(
                    token = token,
                    file = file,
                    title = file.name,
                    mimeType = MimeUtil.fromExtension(ext),
                    category = MediaCategory.fromExtension(ext),
                )
            }
        }
    }

    private fun newToken(): String =
        UUID.randomUUID().toString().replace("-", "").substring(0, 16)
}
