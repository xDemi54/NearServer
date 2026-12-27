package com.nearserver.app.server

import com.nearserver.app.core.util.Lang

/** Unit used for the per-person upload limit. */
enum class SizeUnit(val label: String, val bytes: Long) {
    KB("KB", 1024L),
    MB("MB", 1024L * 1024),
    GB("GB", 1024L * 1024 * 1024),
}

/**
 * Owner-controlled settings for receiving files from browser clients.
 *
 * @param enabled     master switch ("Przyjmuj pliki" / "Receive files").
 * @param folder      absolute path the files are written to.
 * @param limitEnabled whether [limitValue] [limitUnit] is enforced per person (client IP).
 */
data class UploadSettings(
    val enabled: Boolean = false,
    val folder: String = "",
    val limitEnabled: Boolean = false,
    val limitValue: Double = 500.0,
    val limitUnit: SizeUnit = SizeUnit.MB,
) {
    /** Limit in bytes, or null when no per-person limit applies. */
    val limitBytes: Long?
        get() = if (limitEnabled && limitValue > 0) (limitValue * limitUnit.bytes).toLong() else null

    /** "500 MB", "1,5 GB" (PL) / "1.5 GB" (EN) — the limit as typed by the owner. */
    val limitLabel: String
        get() = formatValue(limitValue) + " " + limitUnit.label

    companion object {
        /** 500.0 → "500", 1.5 → "1,5" in Polish or "1.5" in English. */
        fun formatValue(v: Double): String =
            if (v == Math.floor(v)) v.toLong().toString()
            else {
                val plain = v.toBigDecimal().stripTrailingZeros().toPlainString()
                if (Lang.isPolish) plain.replace('.', ',') else plain
            }
    }
}

/** How much one person (client IP) has sent so far. */
data class UploadUsage(val host: String, val nick: String, val bytes: Long, val files: Int)
