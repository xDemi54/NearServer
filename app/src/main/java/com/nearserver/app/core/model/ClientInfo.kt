package com.nearserver.app.core.model

/**
 * A client known to the server, identified by the nickname it supplied at login
 * (or "Anonimowe urządzenie" when none was given and no PIN is required). [token] is
 * the session cookie id, used to approve/deny a pending request.
 */
data class ClientInfo(
    val token: String,
    val nick: String,
    val host: String,
    val firstSeenEpoch: Long,
    val lastSeenEpoch: Long,
)
