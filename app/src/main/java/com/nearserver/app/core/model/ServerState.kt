package com.nearserver.app.core.model

/**
 * Observable snapshot of the embedded server. Surfaced through
 * [com.nearserver.app.server.ServerManager] as a StateFlow and rendered on the
 * Dashboard.
 */
data class ServerState(
    val isRunning: Boolean = false,
    val host: String? = null,
    val port: Int = DEFAULT_PORT,
    val connectedClients: Int = 0,
    val sharedItemCount: Int = 0,
    val authEnabled: Boolean = false,
    val startedAtEpoch: Long = 0L,
    val lastError: String? = null,
    /** True when [host] is a Wi-Fi/Ethernet LAN address reachable by other devices. */
    val isOnLan: Boolean = true,
    /** Clients currently connected (approved), by nickname. */
    val clients: List<ClientInfo> = emptyList(),
    /** Clients waiting for the owner to approve their access. */
    val pendingClients: List<ClientInfo> = emptyList(),
    /** Hosts (IPs) that have been blocked from connecting. */
    val blockedClients: List<String> = emptyList(),
    /** When true, every new client must be approved in the app before it can connect. */
    val requireApproval: Boolean = false,
) {
    /** Base URL other devices use to reach this server, e.g. http://192.168.1.42:8080 */
    val baseUrl: String?
        get() = host?.let { "http://$it:$port" }

    companion object {
        const val DEFAULT_PORT = 8080
    }
}
