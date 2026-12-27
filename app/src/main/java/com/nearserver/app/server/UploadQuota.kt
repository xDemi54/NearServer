package com.nearserver.app.server

/**
 * Per-person (client IP) accounting of received bytes.
 *
 * An upload first [reserve]s its declared size, so several parallel uploads from one
 * device cannot together exceed the limit; the reservation is then either [commit]ted
 * (file stored) or [release]d (failed / refused). [onChange] fires after every commit
 * or reset so the owner's UI and persistence can follow.
 */
class UploadQuota {

    private class Usage(var bytes: Long = 0, var files: Int = 0, var nick: String = "")

    private val lock = Any()
    private val used = HashMap<String, Usage>()
    private val reserved = HashMap<String, Long>()

    @Volatile
    var onChange: (() -> Unit)? = null

    /** Bytes [host] may still send under [limit] (null = unlimited → [Long.MAX_VALUE]). */
    fun remaining(host: String, limit: Long?): Long {
        if (limit == null) return Long.MAX_VALUE
        synchronized(lock) {
            val taken = (used[host]?.bytes ?: 0L) + (reserved[host] ?: 0L)
            return (limit - taken).coerceAtLeast(0L)
        }
    }

    fun usedBy(host: String): Long = synchronized(lock) { used[host]?.bytes ?: 0L }

    /** Reserve [bytes] for [host]; false if that would exceed [limit]. */
    fun reserve(host: String, bytes: Long, limit: Long?): Boolean {
        synchronized(lock) {
            val taken = (used[host]?.bytes ?: 0L) + (reserved[host] ?: 0L)
            if (limit != null && bytes > limit - taken) return false
            reserved[host] = (reserved[host] ?: 0L) + bytes
            return true
        }
    }

    fun release(host: String, bytes: Long) {
        synchronized(lock) {
            val left = (reserved[host] ?: 0L) - bytes
            if (left > 0) reserved[host] = left else reserved.remove(host)
        }
    }

    /** Turn a reservation into stored usage. */
    fun commit(host: String, bytes: Long, nick: String?) {
        synchronized(lock) {
            val left = (reserved[host] ?: 0L) - bytes
            if (left > 0) reserved[host] = left else reserved.remove(host)
            val u = used.getOrPut(host) { Usage() }
            u.bytes += bytes
            u.files += 1
            if (!nick.isNullOrBlank()) u.nick = nick
        }
        onChange?.invoke()
    }

    fun reset() {
        synchronized(lock) { used.clear() }
        onChange?.invoke()
    }

    fun snapshot(): List<UploadUsage> = synchronized(lock) {
        used.map { (host, u) -> UploadUsage(host, u.nick, u.bytes, u.files) }
            .sortedByDescending { it.bytes }
    }

    /** Load persisted usage silently at startup. */
    fun restore(items: List<UploadUsage>) {
        synchronized(lock) {
            used.clear()
            items.forEach { used[it.host] = Usage(it.bytes, it.files, it.nick) }
        }
    }
}
