package com.nearserver.app.server

import android.util.Log
import com.nearserver.app.core.util.Lang
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import fi.iki.elonen.NanoHTTPD.Response.Status
import fi.iki.elonen.NanoHTTPD.newFixedLengthResponse
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream

/**
 * Lightweight embedded HTTP server.
 *
 *  - Serves shared local files with full HTTP `Range` support (206 Partial Content),
 *    so TVs/browsers can seek in a 30 GB 4K file without downloading it.
 *  - Cookie-based login: every client enters a nickname (mandatory when a PIN is set,
 *    optional otherwise). Sessions feed the Dashboard client list via [clients].
 *  - Serves a browser landing page, HTML5 player, and file download.
 *
 * Only files registered in [registry] are reachable, so there is no path traversal.
 *
 * @param pinProvider returns the current PIN, or null when auth is disabled. Read on
 *        every request so the PIN can be toggled live without restarting the server.
 */
class LocalStreamServer(
    port: Int,
    private val registry: MediaRegistry,
    private val clients: ClientRegistry,
    private val uploads: UploadHandler,
    private val pinProvider: () -> String?,
) : NanoHTTPD(BIND_ALL, port) {

    override fun serve(session: IHTTPSession): Response {
        // DNS-rebinding guard: a browser pointed at an attacker hostname that resolves
        // to this device would carry that hostname in Host. Clients reach the server by
        // IP (or an mDNS *.local name), so anything else is rejected outright.
        if (!isHostAllowed(session.headers["host"])) {
            return newFixedLengthResponse(Status.FORBIDDEN, "text/plain", "Forbidden").closeIfBodyUnread(session)
        }
        return try {
            when (val uri = session.uri) {
                "/health" -> json("""{"status":"ok"}""")
                "/favicon.svg" -> newFixedLengthResponse(Status.OK, "image/svg+xml", WebPages.FAVICON_SVG)
                "/favicon.ico" -> newFixedLengthResponse(Status.NO_CONTENT, "image/x-icon", "")
                "/login" -> if (session.method == Method.POST) handleLogin(session) else loginPage(null)
                "/await" -> serveAwait(session)
                "/wait" -> serveWait(session)
                "/logout" -> handleLogout(session)
                else -> serveAuthenticated(uri, session)
            }
        } catch (e: Exception) {
            Log.e(TAG, "serve() failed for ${session.uri}", e)
            newFixedLengthResponse(Status.INTERNAL_ERROR, "text/plain", "Internal Server Error")
        }
    }

    /** Routes that require an approved (ACTIVE) session cookie. */
    private fun serveAuthenticated(uri: String, session: IHTTPSession): Response {
        val token = sessionToken(session)
        when (token?.let { clients.status(it) }) {
            SessionStatus.PENDING -> return redirect("/wait").closeIfBodyUnread(session)
            SessionStatus.ACTIVE -> clients.touch(token!!)
            else -> return redirect("/login").closeIfBodyUnread(session)
        }
        val host = session.remoteIpAddress ?: "?"
        return when {
            uri == "" || uri == "/" -> html(WebPages.landingPage(registry.all()))
            uri == "/upload/info" -> uploads.info(host)
            uri == "/upload" -> uploads.upload(session, host, clients.nick(token!!))
            uri == "/player" -> servePlayer(session)
            uri.startsWith("/stream/") -> serveStream(uri.removePrefix("/stream/"), session)
            uri.startsWith("/thumb/") -> serveThumb(uri.removePrefix("/thumb/"))
            uri.startsWith("/doc/") -> serveDoc(uri.removePrefix("/doc/"))
            uri.startsWith("/pdf/") -> servePdf(uri.removePrefix("/pdf/"), session)
            else -> notFound().closeIfBodyUnread(session)
        }
    }

    private fun handleLogin(session: IHTTPSession): Response {
        runCatching { session.parseBody(HashMap()) }
        val nick = session.parameters["nick"]?.firstOrNull()?.trim().orEmpty()
        val pinInput = session.parameters["pin"]?.firstOrNull()?.trim().orEmpty()
        val requiredPin = pinProvider()

        val host = session.remoteIpAddress ?: "?"
        if (clients.isBlocked(host)) return html(WebPages.blockedPage())

        if (requiredPin != null) {
            // Reserve a guess slot: locks out after repeated misses and allows only one
            // in-flight check per IP, so parallel guesses can't beat the counter.
            when (clients.beginLogin(host)) {
                LoginPermit.LOCKED -> return loginPage(
                    Lang.tr(
                        "Za dużo prób. Odczekaj chwilę i spróbuj ponownie.",
                        "Too many attempts. Wait a moment and try again.",
                    ),
                )
                LoginPermit.BUSY -> return loginPage(
                    Lang.tr(
                        "Trwa już inna próba logowania z tego urządzenia.",
                        "Another login attempt is already in progress from this device.",
                    ),
                )
                LoginPermit.OK -> Unit
            }
            val pinOk = constantTimeEquals(pinInput, requiredPin)
            clients.endLogin(host, pinOk)
            if (!pinOk) return loginPage(Lang.tr("Nieprawidłowy PIN", "Invalid PIN"))
            if (nick.isBlank()) return loginPage(Lang.tr("Nick jest wymagany", "Nickname is required"))
        }

        val finalNick = if (nick.isBlank()) Lang.tr("Anonimowe urządzenie", "Anonymous device") else nick
        val token = clients.login(finalNick, host) ?: return html(WebPages.blockedPage())
        val destination = if (clients.status(token) == SessionStatus.PENDING) "/wait" else "/"
        return redirect(destination).apply {
            addHeader("Set-Cookie", "$COOKIE=$token; Path=/; HttpOnly; SameSite=Lax")
        }
    }

    private fun handleLogout(session: IHTTPSession): Response {
        sessionToken(session)?.let { clients.logout(it) }
        return redirect("/login").apply {
            addHeader("Set-Cookie", "$COOKIE=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax")
        }
    }

    /** Status endpoint the waiting page polls. */
    private fun serveAwait(session: IHTTPSession): Response {
        val token = sessionToken(session)
        val status = token?.let { clients.poll(it) }
        val value = when (status) {
            SessionStatus.ACTIVE -> "active"
            SessionStatus.PENDING -> "pending"
            SessionStatus.DENIED -> "denied"
            null -> if (clients.isBlocked(session.remoteIpAddress ?: "")) "blocked" else "none"
        }
        return json("""{"status":"$value"}""")
    }

    /** The waiting page shown to a client whose login awaits approval. */
    private fun serveWait(session: IHTTPSession): Response {
        return when (sessionToken(session)?.let { clients.status(it) }) {
            SessionStatus.ACTIVE -> redirect("/")
            SessionStatus.PENDING, SessionStatus.DENIED -> html(WebPages.waitPage())
            null -> redirect("/login")
        }
    }

    private fun servePlayer(session: IHTTPSession): Response {
        val token = session.parameters["t"]?.firstOrNull() ?: return notFound()
        val item = registry.get(token) ?: return notFound()
        return html(WebPages.playerPage(item))
    }

    private fun serveStream(token: String, session: IHTTPSession): Response {
        val item = registry.get(token) ?: return notFound()
        val asAttachment = session.parameters["dl"]?.firstOrNull() == "1"
        return serveFileWithRange(item.file, item.mimeType, item.title, asAttachment, session)
    }

    private fun serveThumb(token: String): Response {
        val item = registry.get(token) ?: return notFound()
        val bytes = ThumbnailProvider.get(token, item.file, item.category) ?: return notFound()
        return newFixedLengthResponse(Status.OK, "image/jpeg", ByteArrayInputStream(bytes), bytes.size.toLong())
            .apply { addHeader("Cache-Control", "max-age=86400") }
    }

    /**
     * Office document (docx/xlsx/pptx/odt/ods/odp) converted to a static HTML page.
     * Sent with a CSP sandbox (no scripts, no external loads, only inline styles and
     * data: pictures), and the client additionally puts it in a sandboxed iframe.
     */
    private fun serveDoc(token: String): Response {
        val item = registry.get(token) ?: return notFound()
        if (!OfficeConverter.isSupported(item.file.name)) {
            return newFixedLengthResponse(
                Status.BAD_REQUEST,
                "text/plain; charset=utf-8",
                Lang.tr("Ten typ pliku nie ma podglądu.", "This file type has no preview."),
            )
        }
        if (!docSlots.tryAcquire()) {
            return newFixedLengthResponse(
                Status.TOO_MANY_REQUESTS,
                "text/plain; charset=utf-8",
                Lang.tr("Serwer jest zajęty, spróbuj za chwilę.", "Server is busy, try again in a moment."),
            )
        }
        return try {
            val page = OfficeConverter.toHtmlPage(item.file, item.title)
            newFixedLengthResponse(Status.OK, "text/html; charset=utf-8", page).apply {
                addHeader("Content-Security-Policy", DOC_CSP)
                addHeader("X-Content-Type-Options", "nosniff")
                addHeader("Cache-Control", "no-store")
            }
        } catch (e: OfficeConverter.PreviewException) {
            newFixedLengthResponse(
                UNPROCESSABLE,
                "text/plain; charset=utf-8",
                e.message ?: Lang.tr("Błąd podglądu", "Preview error"),
            )
        } catch (e: OutOfMemoryError) {
            newFixedLengthResponse(
                UNPROCESSABLE,
                "text/plain; charset=utf-8",
                Lang.tr("Dokument jest zbyt duży do podglądu.", "Document is too large to preview."),
            )
        } finally {
            docSlots.release()
        }
    }

    /** `/pdf/<token>/info` → page sizes; `/pdf/<token>/<n>?w=<px>` → JPEG of page n (0-based). */
    private fun servePdf(rest: String, session: IHTTPSession): Response {
        val token = rest.substringBefore('/')
        val what = rest.substringAfter('/', "")
        val item = registry.get(token) ?: return notFound()
        if (!item.file.name.endsWith(".pdf", ignoreCase = true)) return notFound()
        if (what == "info") {
            val info = PdfPreview.infoJson(item.file)
                ?: return newFixedLengthResponse(
                    UNPROCESSABLE,
                    "application/json",
                    """{"error":"${Lang.tr("Nie udało się otworzyć PDF.", "Could not open PDF.")}"}""",
                )
            return json(info)
        }
        val index = what.toIntOrNull() ?: return notFound()
        val width = session.parameters["w"]?.firstOrNull()?.toIntOrNull() ?: 1000
        val bytes = PdfPreview.renderPage(item.file, index, width) ?: return notFound()
        return newFixedLengthResponse(Status.OK, "image/jpeg", ByteArrayInputStream(bytes), bytes.size.toLong())
            .apply { addHeader("Cache-Control", "max-age=3600") }
    }

    /**
     * Serve [file] honouring the `Range` header. NanoHTTPD reads exactly [contentLength]
     * bytes from the positioned stream, so RAM stays flat regardless of file size.
     */
    private fun serveFileWithRange(
        file: File,
        mime: String,
        downloadName: String,
        asAttachment: Boolean,
        session: IHTTPSession,
    ): Response {
        if (!file.exists() || !file.isFile) return notFound()

        val fileLen = file.length()
        val rangeHeader = session.headers["range"]
        val isRange = rangeHeader != null && rangeHeader.startsWith("bytes=")

        var start = 0L
        var end = fileLen - 1

        if (isRange) {
            val spec = rangeHeader!!.substring("bytes=".length).substringBefore(",").trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val s = spec.substring(0, dash).trim()
                val e = spec.substring(dash + 1).trim()
                when {
                    s.isEmpty() && e.isNotEmpty() -> {
                        val n = e.toLongOrNull() ?: fileLen
                        start = (fileLen - n).coerceAtLeast(0)
                    }
                    else -> {
                        start = s.toLongOrNull() ?: 0L
                        if (e.isNotEmpty()) end = e.toLongOrNull() ?: end
                    }
                }
            }
        }

        if (end > fileLen - 1) end = fileLen - 1
        if (start < 0) start = 0

        if (start > end || start >= fileLen) {
            return newFixedLengthResponse(Status.RANGE_NOT_SATISFIABLE, "text/plain", "")
                .apply { addHeader("Content-Range", "bytes */$fileLen") }
        }

        val contentLength = end - start + 1
        val stream = FileInputStream(file).apply { channel.position(start) }

        val status = if (isRange) Status.PARTIAL_CONTENT else Status.OK
        return newFixedLengthResponse(status, mime, stream, contentLength).apply {
            addHeader("Accept-Ranges", "bytes")
            if (isRange) addHeader("Content-Range", "bytes $start-$end/$fileLen")
            if (asAttachment) addHeader("Content-Disposition", contentDisposition(downloadName))
        }
    }

    /**
     * Build a safe `Content-Disposition` value. NanoHTTPD writes headers as US-ASCII,
     * so non-ASCII names (e.g. Polish characters) are sent via RFC 5987 `filename*`,
     * with a sanitised ASCII `filename` fallback. Quotes/backslashes/control chars in
     * the fallback are neutralised so they cannot break the header.
     */
    private fun contentDisposition(name: String): String {
        val asciiFallback = buildString {
            for (c in name) append(if (c.code in 32..126 && c != '"' && c != '\\') c else '_')
        }
        return "attachment; filename=\"$asciiFallback\"; filename*=UTF-8''${rfc5987(name)}"
    }

    private fun rfc5987(name: String): String {
        val sb = StringBuilder()
        for (b in name.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val unreserved = c in 'A'.code..'Z'.code || c in 'a'.code..'z'.code ||
                c in '0'.code..'9'.code || c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code
            if (unreserved) sb.append(c.toChar()) else sb.append('%').append("%02X".format(c))
        }
        return sb.toString()
    }

    /**
     * A POST/PUT whose body we did not read must not keep the connection alive:
     * NanoHTTPD would parse the leftover body bytes as the next request.
     */
    private fun Response.closeIfBodyUnread(session: IHTTPSession): Response = apply {
        if (session.method == Method.POST || session.method == Method.PUT) closeConnection(true)
    }

    // ---- Security helpers -------------------------------------------------------

    /** Length-independent comparison so a wrong PIN can't be timed character by character. */
    private fun constantTimeEquals(a: String, b: String): Boolean =
        java.security.MessageDigest.isEqual(
            a.toByteArray(Charsets.UTF_8),
            b.toByteArray(Charsets.UTF_8),
        )

    /**
     * Accept only a Host that names this device directly: an IPv4/IPv6 literal,
     * `localhost`, or an mDNS `*.local` name. Any real DNS hostname is refused, which
     * is what blocks DNS-rebinding (the attacker's page carries its own hostname).
     */
    private fun isHostAllowed(hostHeader: String?): Boolean {
        if (hostHeader.isNullOrBlank()) return false
        val name = stripPort(hostHeader.trim()).lowercase()
        if (name.isEmpty()) return false
        if (name == "localhost" || name.endsWith(".local")) return true
        return isIpLiteral(name)
    }

    /** Strip the `:port` (handling a bracketed `[IPv6]:port`) from a Host value. */
    private fun stripPort(h: String): String {
        if (h.startsWith("[")) {
            val end = h.indexOf(']')
            return if (end >= 0) h.substring(1, end) else h.substring(1)
        }
        val colon = h.indexOf(':')
        return if (colon >= 0) h.substring(0, colon) else h
    }

    private fun isIpLiteral(host: String): Boolean {
        if (IPV4.matches(host)) return true
        // De-bracketed IPv6: hex groups and colons only (zone/IPv4-mapped parts allowed).
        return host.contains(':') &&
            host.all { it == ':' || it == '.' || it == '%' || it.digitToIntOrNull(16) != null }
    }

    // ---- Session helpers --------------------------------------------------------

    private fun sessionToken(session: IHTTPSession): String? {
        val cookie = session.headers["cookie"] ?: return null
        return cookie.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$COOKIE=") }
            ?.substringAfter("=")
            ?.takeIf { it.isNotBlank() }
    }

    private fun loginPage(error: String?): Response =
        html(WebPages.loginPage(pinRequired = pinProvider() != null, error = error))

    private fun redirect(location: String): Response =
        newFixedLengthResponse(Status.REDIRECT_SEE_OTHER, "text/html", "").apply {
            addHeader("Location", location)
        }

    // ---- Small helpers ----------------------------------------------------------

    private fun html(body: String) =
        newFixedLengthResponse(Status.OK, "text/html; charset=utf-8", body)
            .apply { addHeader("Cache-Control", "no-store, must-revalidate") }

    private fun json(body: String) =
        newFixedLengthResponse(Status.OK, "application/json", body)

    private fun notFound() =
        newFixedLengthResponse(Status.NOT_FOUND, "text/html; charset=utf-8", WebPages.notFound())

    companion object {
        private const val TAG = "LocalStreamServer"
        private const val BIND_ALL = "0.0.0.0"
        private const val COOKIE = "ns_session"

        private val IPV4 = Regex(
            """^(25[0-5]|2[0-4]\d|1?\d?\d)(\.(25[0-5]|2[0-4]\d|1?\d?\d)){3}$""",
        )

        /** At most two Office conversions at once (CPU + memory on the phone). */
        private val docSlots = java.util.concurrent.Semaphore(2)

        private const val DOC_CSP =
            "sandbox; default-src 'none'; style-src 'unsafe-inline'; img-src data:"

        private val UNPROCESSABLE = object : Response.IStatus {
            override fun getDescription() = "422 Unprocessable Entity"
            override fun getRequestStatus() = 422
        }

        /** Socket read timeout. Generous so long seeks on big files don't get cut. */
        const val READ_TIMEOUT_MS = 15_000
    }
}
