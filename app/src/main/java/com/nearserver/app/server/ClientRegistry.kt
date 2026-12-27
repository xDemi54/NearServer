package com.nearserver.app.server

import com.nearserver.app.core.model.ClientInfo
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class SessionStatus { PENDING, ACTIVE, DENIED }

/** Result of reserving a PIN-verification slot for a client IP. */
enum class LoginPermit { OK, LOCKED, BUSY }

/**
 * Tracks browser clients by session cookie.
 *
 * When [requireApproval] is on, a new login is created as [SessionStatus.PENDING] and
 * cannot access content until the owner approves it in the app; the client's browser
 * waits on a polling page. Devices can also be blocked by host (IP). [onChange] is
 * invoked on every state change so the app can refresh the Dashboard and raise a
 * "request waiting" notification promptly.
 */
class ClientRegistry {

    private class Entry(
        val token: String,
        val nick: String,
        val host: String,
        val firstSeen: Long,
    ) {
        @Volatile var lastSeen: Long = firstSeen
        @Volatile var status: SessionStatus = SessionStatus.ACTIVE
    }

    private val sessions = ConcurrentHashMap<String, Entry>()
    private val blocked = Collections.synchronizedSet(LinkedHashSet<String>())

    @Volatile
    var requireApproval: Boolean = false

    @Volatile
    var onChange: (() -> Unit)? = null

    // ---- Blocking ---------------------------------------------------------------

    fun isBlocked(host: String): Boolean = blocked.contains(host)

    fun blockedHosts(): List<String> = synchronized(blocked) { blocked.toList() }

    /** Add hosts silently at startup (no callback, no session changes). */
    fun restoreBlocked(hosts: Collection<String>) {
        synchronized(blocked) { blocked.addAll(hosts) }
    }

    fun block(host: String) {
        synchronized(blocked) { blocked.add(host) }
        sessions.values.filter { it.host == host }.forEach { sessions.remove(it.token) }
        onChange?.invoke()
    }

    fun unblock(host: String) {
        synchronized(blocked) { blocked.remove(host) }
        onChange?.invoke()
    }

    // ---- Login / sessions -------------------------------------------------------

    /** Create a session at login. Returns its token, or null if the host is blocked. */
    fun login(nick: String, host: String): String? {
        if (isBlocked(host)) return null
        pruneDenied()
        pruneStale()
        val token = UUID.randomUUID().toString().replace("-", "")
        val entry = Entry(token, nick, host, System.currentTimeMillis())
        entry.status = if (requireApproval) SessionStatus.PENDING else SessionStatus.ACTIVE
        sessions[token] = entry
        onChange?.invoke()
        return token
    }

    fun status(token: String): SessionStatus? = sessions[token]?.status

    /** Nickname the client logged in with (for the received-files list). */
    fun nick(token: String): String? = sessions[token]?.nick

    /** Keep-alive + status read for the waiting page (any status). */
    fun poll(token: String): SessionStatus? {
        val e = sessions[token] ?: return null
        e.lastSeen = System.currentTimeMillis()
        return e.status
    }

    /** Content access: true only for ACTIVE sessions; refreshes lastSeen. */
    fun touch(token: String): Boolean {
        val e = sessions[token] ?: return false
        if (e.status != SessionStatus.ACTIVE) return false
        e.lastSeen = System.currentTimeMillis()
        return true
    }

    fun approve(token: String) {
        sessions[token]?.let { it.status = SessionStatus.ACTIVE; it.lastSeen = System.currentTimeMillis() }
        onChange?.invoke()
    }

    fun deny(token: String) {
        sessions[token]?.let { it.status = SessionStatus.DENIED }
        onChange?.invoke()
    }

    /** Approve everyone waiting — used when the approval requirement is turned off. */
    fun approveAllPending() {
        var changed = false
        sessions.values.forEach {
            if (it.status == SessionStatus.PENDING) {
                it.status = SessionStatus.ACTIVE
                it.lastSeen = System.currentTimeMillis()
                changed = true
            }
        }
        if (changed) onChange?.invoke()
    }

    fun activeClients(windowMs: Long): List<ClientInfo> = snapshot(SessionStatus.ACTIVE, windowMs)
    fun pendingClients(windowMs: Long): List<ClientInfo> = snapshot(SessionStatus.PENDING, windowMs)

    /** Drop a single session (client pressed "Wyloguj"). */
    fun logout(token: String) {
        if (sessions.remove(token) != null) onChange?.invoke()
    }

    /** Clear sessions (keeps the block list). */
    fun clear() {
        sessions.clear()
        onChange?.invoke()
    }

    private fun snapshot(status: SessionStatus, windowMs: Long): List<ClientInfo> {
        val cutoff = System.currentTimeMillis() - windowMs
        return sessions.values
            .filter { it.status == status && it.lastSeen >= cutoff }
            .sortedByDescending { it.lastSeen }
            .map { ClientInfo(it.token, it.nick, it.host, it.firstSeen, it.lastSeen) }
    }

    private fun pruneDenied() {
        val now = System.currentTimeMillis()
        sessions.values.removeIf { it.status == SessionStatus.DENIED && now - it.lastSeen > 60_000 }
    }

    /** Drop sessions idle past [STALE_SESSION_MS] so a /login flood can't grow the map. */
    private fun pruneStale() {
        val cutoff = System.currentTimeMillis() - STALE_SESSION_MS
        sessions.values.removeIf { it.lastSeen < cutoff }
    }

    // ---- PIN brute-force throttle (per client IP) -------------------------------
    //
    // Guesses are serialised per IP and locked out after too many misses, so an
    // attacker cannot defeat the limit by firing many parallel /login requests.

    private class FailState {
        var count = 0
        var lockUntil = 0L
        var inFlight = false
    }

    private val failsLock = Any()
    private val fails = HashMap<String, FailState>()

    /**
     * Reserve a PIN-verification slot for [host]:
     *  - [LoginPermit.LOCKED] while the host is inside a lock-out window,
     *  - [LoginPermit.BUSY] if another guess from the same host is already being checked
     *    (only one in-flight attempt per IP, so N parallel guesses can't all slip through),
     *  - [LoginPermit.OK] otherwise. Every OK must be paired with exactly one [endLogin].
     */
    fun beginLogin(host: String): LoginPermit {
        val now = System.currentTimeMillis()
        synchronized(failsLock) {
            val s = fails.getOrPut(host) { FailState() }
            if (s.lockUntil > now) return LoginPermit.LOCKED
            if (s.inFlight) return LoginPermit.BUSY
            s.inFlight = true
            return LoginPermit.OK
        }
    }

    /** Record the outcome of a reserved attempt and release the slot. */
    fun endLogin(host: String, success: Boolean) {
        synchronized(failsLock) {
            val s = fails[host] ?: return
            s.inFlight = false
            if (success) {
                s.count = 0
                s.lockUntil = 0L
            } else {
                s.count++
                if (s.count >= MAX_PIN_FAILS) {
                    s.lockUntil = System.currentTimeMillis() + LOCKOUT_MS
                    s.count = 0
                }
            }
        }
    }

    companion object {
        /** Consecutive wrong PINs from one IP before it is locked out. */
        private const val MAX_PIN_FAILS = 5

        /** Lock-out duration after [MAX_PIN_FAILS] misses. */
        private const val LOCKOUT_MS = 60_000L

        /** Sessions idle longer than this are pruned on the next login. */
        private const val STALE_SESSION_MS = 6 * 60 * 60 * 1000L
    }
}
