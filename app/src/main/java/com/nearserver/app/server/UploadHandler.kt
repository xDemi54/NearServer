package com.nearserver.app.server

import android.util.Log
import com.nearserver.app.core.util.Lang
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import fi.iki.elonen.NanoHTTPD.Response.Status
import fi.iki.elonen.NanoHTTPD.newFixedLengthResponse
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/**
 * Receives files from logged-in browser clients when the owner enabled "Przyjmuj pliki".
 *
 *  - `GET  /upload/info` → current state for the web UI (enabled, limit, what is left).
 *  - `POST /upload?name=<file name>` with the raw file as the body (no multipart), so it
 *    is streamed straight to disk with flat RAM use and real progress in the browser.
 *
 * Every upload: must carry `X-NearServer: 1` (blocks cross-site form posts), must
 * declare `Content-Length`, is checked against the per-person quota *before* any byte
 * is stored, is written to a hidden `.part` file in the target folder, is refused if
 * its name or content is executable ([UploadGuard]), and only then is renamed to a
 * unique final name (never overwrites an existing file).
 */
class UploadHandler(
    private val settings: () -> UploadSettings,
    private val quota: UploadQuota,
    private val onReceived: (file: File, host: String, nick: String?) -> Unit,
) {

    fun info(host: String): Response {
        val s = settings()
        val limit = s.limitBytes
        val remaining = if (limit == null) -1L else quota.remaining(host, limit)
        val blocked = UploadGuard.BLOCKED_EXTENSIONS.sorted().joinToString(",", "[", "]") { "\"$it\"" }
        return json(
            Status.OK,
            """{"enabled":${s.enabled},"limit":${limit ?: -1},"limitLabel":${str(s.limitLabel)},""" +
                """"used":${quota.usedBy(host)},"remaining":$remaining,"blocked":$blocked}""",
        )
    }

    fun upload(session: IHTTPSession, host: String, nick: String?): Response {
        if (session.method != Method.POST) {
            return fail(Status.METHOD_NOT_ALLOWED, Lang.tr("Dozwolona tylko metoda POST.", "Only POST method is allowed."))
        }

        val s = settings()
        if (!s.enabled) {
            return fail(Status.FORBIDDEN, Lang.tr("Właściciel serwera wyłączył przyjmowanie plików.", "The server owner has disabled file receiving."))
        }
        if (session.headers["x-nearserver"] != "1") {
            return fail(Status.FORBIDDEN, Lang.tr("Brak nagłówka żądania.", "Missing request header."))
        }

        val name = UploadGuard.sanitizeName(session.parameters["name"]?.firstOrNull())
            ?: return fail(Status.BAD_REQUEST, Lang.tr("Nieprawidłowa nazwa pliku.", "Invalid file name."))
        if (UploadGuard.isBlockedName(name)) {
            val ext = UploadGuard.extensionOf(name)
            return fail(
                Status.UNSUPPORTED_MEDIA_TYPE,
                Lang.tr(
                    "Pliki wykonywalne (.$ext) nie są przyjmowane.",
                    "Executable files (.$ext) are not accepted.",
                ),
            )
        }

        val length = session.headers["content-length"]?.trim()?.toLongOrNull()
            ?: return fail(Status.LENGTH_REQUIRED, Lang.tr("Brak rozmiaru pliku (Content-Length).", "Missing file size (Content-Length)."))
        if (length < 0) return fail(Status.BAD_REQUEST, Lang.tr("Nieprawidłowy rozmiar pliku.", "Invalid file size."))

        val limit = s.limitBytes
        if (!quota.reserve(host, length, limit)) {
            val left = quota.remaining(host, limit)
            return fail(
                Status.PAYLOAD_TOO_LARGE,
                Lang.tr(
                    "Przekroczono limit ${s.limitLabel} na osobę. Pozostało: ${humanSize(left)}.",
                    "Exceeded the ${s.limitLabel} limit per person. Remaining: ${humanSize(left)}.",
                ),
            )
        }

        val dir = File(s.folder)
        var temp: File? = null
        try {
            if (!dir.isDirectory && !dir.mkdirs()) {
                quota.release(host, length)
                return fail(Status.INTERNAL_ERROR, Lang.tr("Folder docelowy jest niedostępny.", "Destination folder is unavailable."))
            }
            if (!dir.canWrite()) {
                quota.release(host, length)
                return fail(Status.INTERNAL_ERROR, Lang.tr("Brak prawa zapisu w folderze docelowym.", "No write permission in destination folder."))
            }
            if (dir.usableSpace < length + FREE_SPACE_RESERVE) {
                quota.release(host, length)
                return fail(INSUFFICIENT_STORAGE, Lang.tr("Za mało miejsca na telefonie.", "Not enough free space on the phone."))
            }

            val part = File(dir, ".nsupload-${UUID.randomUUID()}.part")
            temp = part
            val received = receive(session, part, length)
            when (received.result) {
                ReceiveResult.OK -> Unit
                ReceiveResult.EXECUTABLE -> {
                    quota.release(host, length)
                    part.delete()
                    drain(session, received.unread)
                    return fail(
                        Status.UNSUPPORTED_MEDIA_TYPE,
                        Lang.tr(
                            "Plik wygląda na program wykonywalny i został odrzucony.",
                            "The file looks like an executable program and was rejected.",
                        ),
                    )
                }
                ReceiveResult.DISABLED -> {
                    quota.release(host, length)
                    part.delete()
                    return fail(
                        Status.FORBIDDEN,
                        Lang.tr(
                            "Przyjmowanie plików zostało wyłączone w trakcie wysyłania.",
                            "File receiving was disabled during upload.",
                        ),
                    )
                }
                ReceiveResult.INCOMPLETE -> {
                    quota.release(host, length)
                    part.delete()
                    return fail(Status.BAD_REQUEST, Lang.tr("Przesyłanie zostało przerwane.", "Upload was interrupted."))
                }
            }

            if (UploadGuard.isZipCandidate(part) && UploadGuard.isPackagedExecutable(part)) {
                quota.release(host, length)
                part.delete()
                return fail(
                    Status.UNSUPPORTED_MEDIA_TYPE,
                    Lang.tr(
                        "Archiwum jest aplikacją (APK/JAR) i zostało odrzucone.",
                        "The archive is an app (APK/JAR) and was rejected.",
                    ),
                )
            }

            val target = synchronized(RENAME_LOCK) {
                val t = uniqueTarget(dir, name)
                if (!part.renameTo(t)) throw IOException("rename failed")
                t
            }
            quota.commit(host, length, nick)
            runCatching { onReceived(target, host, nick) }
            val left = if (limit == null) -1L else quota.remaining(host, limit)
            return json(Status.CREATED, """{"ok":true,"name":${str(target.name)},"remaining":$left}""")
        } catch (e: Exception) {
            Log.e(TAG, "upload failed", e)
            quota.release(host, length)
            temp?.delete()
            return fail(Status.INTERNAL_ERROR, Lang.tr("Nie udało się zapisać pliku.", "Could not save the file."))
        }
    }

    private enum class ReceiveResult { OK, EXECUTABLE, DISABLED, INCOMPLETE }

    /** Outcome of [receive]; [unread] = body bytes still waiting on the socket. */
    private class Received(val result: ReceiveResult, val unread: Long = 0L)

    /**
     * Copy exactly [length] body bytes to [dest]. The first bytes are sniffed for an
     * executable signature before anything substantial is written.
     */
    private fun receive(session: IHTTPSession, dest: File, length: Long): Received {
        val input = session.inputStream
        val buf = ByteArray(BUFFER)
        var left = length
        var sniffed = false
        val head = ByteArray(UploadGuard.SNIFF_BYTES)
        var headLen = 0
        var sinceCheck = 0L
        FileOutputStream(dest).use { out ->
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) return Received(ReceiveResult.INCOMPLETE)
                if (n == 0) continue
                if (!sniffed) {
                    val take = minOf(n, head.size - headLen)
                    System.arraycopy(buf, 0, head, headLen, take)
                    headLen += take
                    if (headLen >= head.size || left - n == 0L) {
                        sniffed = true
                        if (UploadGuard.isExecutableSignature(head, headLen)) {
                            return Received(ReceiveResult.EXECUTABLE, unread = left - n)
                        }
                    }
                }
                out.write(buf, 0, n)
                left -= n
                sinceCheck += n
                if (sinceCheck >= SETTINGS_CHECK_BYTES) {
                    sinceCheck = 0
                    if (!settings().enabled) return Received(ReceiveResult.DISABLED)
                }
            }
            out.fd.sync()
        }
        return Received(ReceiveResult.OK)
    }

    /**
     * Read and discard the rest of a refused body when it is small, so the browser
     * receives the error message instead of a reset connection. Big leftovers are
     * not worth the transfer: the connection is simply closed.
     */
    private fun drain(session: IHTTPSession, bytes: Long) {
        if (bytes <= 0 || bytes > MAX_DRAIN_BYTES) return
        runCatching {
            val input = session.inputStream
            val buf = ByteArray(BUFFER)
            var left = bytes
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                left -= n
            }
        }
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val ext = name.substringAfterLast('.', "")
        val base = if (ext.isEmpty()) name else name.dropLast(ext.length + 1)
        var i = 1
        while (f.exists()) {
            f = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            i++
        }
        return f
    }

    /**
     * Error response. NanoHTTPD keeps connections alive, but the request body was not
     * read, so the connection is closed — otherwise the leftover bytes would be parsed
     * as the next request.
     */
    private fun fail(status: Response.IStatus, message: String): Response {
        return json(status, """{"ok":false,"error":${str(message)}}""").apply { closeConnection(true) }
    }

    private fun json(status: Response.IStatus, body: String): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", body)
            .apply { addHeader("Cache-Control", "no-store") }

    private fun str(s: String): String = buildString {
        append('"')
        for (ch in s) when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '<' -> append("\\u003c")
            else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
        }
        append('"')
    }

    private fun humanSize(b: Long): String = com.nearserver.app.core.util.Formatting.size(b)

    companion object {
        private const val TAG = "UploadHandler"
        private const val BUFFER = 64 * 1024
        private const val MAX_DRAIN_BYTES = 32L * 1024 * 1024
        private const val SETTINGS_CHECK_BYTES = 4L * 1024 * 1024
        /** Keep this much free on the phone after the upload. */
        private const val FREE_SPACE_RESERVE = 200L * 1024 * 1024
        private val RENAME_LOCK = Any()

        private val INSUFFICIENT_STORAGE = object : Response.IStatus {
            override fun getDescription() = "507 Insufficient Storage"
            override fun getRequestStatus() = 507
        }
    }
}
