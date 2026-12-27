package com.nearserver.app.server

import java.io.File
import java.util.zip.ZipFile

/**
 * Decides which uploaded files are refused because they can run code.
 *
 * Three independent checks, so renaming a file does not get it through:
 *  1. **Name** – the (sanitised) final extension is on [BLOCKED_EXTENSIONS].
 *  2. **Content signature** – the first bytes identify a native executable or script
 *     (Windows PE "MZ", Linux ELF, Android DEX, macOS Mach-O / Java class, `#!` script,
 *     Windows shortcut), whatever the file is called.
 *  3. **Packaged apps** – a ZIP that is really an APK/AAB/JAR (contains `classes.dex`,
 *     `AndroidManifest.xml` or `META-INF/MANIFEST.MF`) is refused even as `.zip`.
 *
 * Ordinary archives (zip/rar/7z…) with documents or photos are still accepted.
 */
object UploadGuard {

    /** Extensions that are always refused (lower case, without the dot). */
    val BLOCKED_EXTENSIONS: Set<String> = setOf(
        // Android / Java
        "apk", "apks", "apkm", "xapk", "aab", "dex", "odex", "jar", "war", "ear", "class",
        // Windows binaries & installers
        "exe", "com", "scr", "pif", "msi", "msp", "mst", "msix", "msixbundle", "appx",
        "appxbundle", "cpl", "dll", "ocx", "sys", "drv", "efi",
        // Windows scripts & shortcuts
        "bat", "cmd", "ps1", "psm1", "psd1", "vbs", "vbe", "js", "jse", "mjs", "wsf", "wsh",
        "wsc", "hta", "lnk", "url", "reg", "inf", "scf", "sct", "gadget", "application", "jnlp",
        // Linux / Unix
        "sh", "bash", "zsh", "ksh", "csh", "fish", "run", "elf", "so", "ko", "deb", "rpm",
        "appimage", "snap", "flatpak",
        // macOS
        "command", "app", "dmg", "pkg", "mpkg", "workflow", "scpt",
        // Interpreted scripts that run on double-click
        "py", "pyw", "pyc", "pyo", "pl", "rb", "php",
    )

    /** Bytes needed by [isExecutableSignature]. */
    const val SNIFF_BYTES = 8

    /**
     * Make a browser-supplied name safe to use as a single file name inside the
     * upload folder. Drops any directory part (no `../` escape), control and
     * bidi-override characters (no "gpj.exe" disguises), characters Windows/FAT
     * forbid, leading dots (no hidden files) and trailing dots/spaces (Windows would
     * strip them and change the effective extension). Returns null if nothing is left.
     */
    fun sanitizeName(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var name = raw.substringAfterLast('/').substringAfterLast('\\')
        name = buildString {
            for (ch in name) {
                when {
                    ch.code < 0x20 || ch.code == 0x7F -> Unit
                    ch in BIDI_AND_INVISIBLE -> Unit
                    ch in FORBIDDEN_CHARS -> append('_')
                    else -> append(ch)
                }
            }
        }
        name = name.trim().trimStart('.').trimEnd('.', ' ').trim()
        if (name.isEmpty()) return null
        if (name.length > MAX_NAME_CHARS) {
            val ext = extensionOf(name)
            val keep = MAX_NAME_CHARS - (if (ext.isEmpty()) 0 else ext.length + 1)
            name = name.take(keep).trimEnd('.', ' ') + (if (ext.isEmpty()) "" else ".$ext")
        }
        return name
    }

    fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").lowercase()

    fun isBlockedName(name: String): Boolean = extensionOf(name) in BLOCKED_EXTENSIONS

    /** True if the first bytes of a file identify executable content. */
    fun isExecutableSignature(head: ByteArray, len: Int): Boolean {
        fun b(i: Int) = if (i < len) head[i].toInt() and 0xFF else -1
        if (len >= 2 && b(0) == 'M'.code && b(1) == 'Z'.code) return true              // Windows PE / DOS
        if (len >= 4 && b(0) == 0x7F && b(1) == 'E'.code && b(2) == 'L'.code && b(3) == 'F'.code) return true // ELF
        if (len >= 4 && b(0) == 'd'.code && b(1) == 'e'.code && b(2) == 'x'.code && b(3) == 0x0A) return true // DEX
        if (len >= 2 && b(0) == '#'.code && b(1) == '!'.code) return true              // #! script
        if (len >= 4) {
            val magic = (b(0) shl 24) or (b(1) shl 16) or (b(2) shl 8) or b(3)
            if (magic in MACH_O_MAGICS) return true                                    // Mach-O / Java class
            if (magic == 0x4C000000 && b(4) == 0x01 && b(5) == 0x14) return true      // .lnk shortcut
        }
        return false
    }

    fun isZipSignature(head: ByteArray, len: Int): Boolean =
        len >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() &&
            head[2] == 3.toByte() && head[3] == 4.toByte()

    /** True if [file] starts with the ZIP local-file signature. */
    fun isZipCandidate(file: File): Boolean = runCatching {
        val head = ByteArray(4)
        val n = file.inputStream().use { it.read(head) }
        isZipSignature(head, n)
    }.getOrDefault(false)

    /**
     * For a ZIP file: true when it is actually an Android app (APK/AAB/APKS bundle)
     * or a Java program (JAR). Unreadable/corrupt ZIPs are not treated as executables.
     */
    fun isPackagedExecutable(file: File): Boolean = runCatching {
        ZipFile(file).use { zip ->
            val entries = zip.entries()
            var checked = 0
            while (entries.hasMoreElements() && checked < MAX_ZIP_ENTRIES) {
                val n = entries.nextElement().name
                checked++
                val lower = n.lowercase()
                if (lower.endsWith(".dex")) return@use true
                if (n.endsWith("AndroidManifest.xml")) return@use true
                if (n == "META-INF/MANIFEST.MF") return@use true
                val ext = extensionOf(lower.substringAfterLast('/'))
                if (ext == "apk") return@use true // .apks / .xapk split bundles
            }
            false
        }
    }.getOrDefault(false)

    private const val MAX_NAME_CHARS = 150
    private const val MAX_ZIP_ENTRIES = 20_000

    private val FORBIDDEN_CHARS = setOf('<', '>', ':', '"', '|', '?', '*')

    /** Bidi overrides/isolates, zero-width and BOM characters used to disguise names. */
    private val BIDI_AND_INVISIBLE: Set<Char> = buildSet {
        addAll(listOf('​', '‌', '‍', '‎', '‏', '؜', '﻿'))
        for (c in 0x202A..0x202E) add(c.toChar())
        for (c in 0x2066..0x2069) add(c.toChar())
    }

    private val MACH_O_MAGICS = setOf(
        0xFEEDFACE.toInt(), 0xFEEDFACF.toInt(), 0xCEFAEDFE.toInt(), 0xCFFAEDFE.toInt(),
        0xCAFEBABE.toInt(),
    )
}
