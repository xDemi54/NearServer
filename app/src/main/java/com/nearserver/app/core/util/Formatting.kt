package com.nearserver.app.core.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small formatting helpers for the UI. */
object Formatting {

    private val clockFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun clock(epochMillis: Long): String = clockFormat.format(Date(epochMillis))

    fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }
}
