package com.nearserver.app.server

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import com.nearserver.app.core.model.ServerState
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-wide owner of the running [LocalStreamServer] and the single source of
 * truth for [ServerState]. The UI observes [state]; the foreground service drives
 * the lifecycle via [start] / [stop]. Kept as an object so the server survives
 * configuration changes and Activity recreation.
 */
object ServerManager {

    private val _state = MutableStateFlow(ServerState())
    val state: StateFlow<ServerState> = _state.asStateFlow()

    /** Files currently exposed by the server. Shared across the app. */
    val registry = MediaRegistry()

    /** Logged-in browser clients (by nickname). */
    val clientRegistry = ClientRegistry()

    private var server: LocalStreamServer? = null

    // ---- Receiving files ("Przyjmuj pliki") ------------------------------------

    private val _uploadSettings = MutableStateFlow(UploadSettings())
    /** Owner settings for files sent by clients. Read live by the server. */
    val uploadSettings: StateFlow<UploadSettings> = _uploadSettings.asStateFlow()

    /** Per-person accounting of received bytes. */
    val uploadQuota = UploadQuota()

    private val _uploadUsage = MutableStateFlow<List<UploadUsage>>(emptyList())
    /** Who sent how much — shown in the receive settings screen. */
    val uploadUsage: StateFlow<List<UploadUsage>> = _uploadUsage.asStateFlow()

    /** Default target: the phone's Downloads folder ("Pobrane"). */
    @Suppress("DEPRECATION")
    val defaultUploadFolder: String
        get() = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath

    /** Default of version 1.5 before the change; migrated to [defaultUploadFolder]. */
    @Suppress("DEPRECATION")
    private val legacyUploadFolder: String
        get() = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "NearServer",
        ).absolutePath

    private const val CLIENT_WINDOW_MS = 120_000L
    private const val PENDING_WINDOW_MS = 30_000L

    @Volatile
    private var pin: String? = null

    private var appContext: Context? = null

    val isRunning: Boolean get() = server != null

    /** Call once at app startup: restores persisted shares so they survive restarts. */
    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        registry.restore(RegistryStore.load(appContext!!))
        pin = RegistryStore.loadPin(appContext!!)
        clientRegistry.requireApproval = RegistryStore.loadRequireApproval(appContext!!)
        clientRegistry.restoreBlocked(RegistryStore.loadBlocked(appContext!!))
        clientRegistry.onChange = { pushClientState() }
        _uploadSettings.value = RegistryStore.loadUploadSettings(
            appContext!!,
            defaultFolder = defaultUploadFolder,
            legacyDefaults = setOf(legacyUploadFolder),
        )
        uploadQuota.restore(RegistryStore.loadUploadUsage(appContext!!))
        _uploadUsage.value = uploadQuota.snapshot()
        uploadQuota.onChange = {
            val snap = uploadQuota.snapshot()
            _uploadUsage.value = snap
            appContext?.let { RegistryStore.saveUploadUsage(it, snap) }
        }
        _state.update {
            it.copy(
                sharedItemCount = registry.size,
                authEnabled = pin != null,
                requireApproval = clientRegistry.requireApproval,
                blockedClients = clientRegistry.blockedHosts(),
            )
        }
    }

    /** Push the current client/approval/block state into [state]. Safe when stopped. */
    private fun pushClientState() {
        val active = clientRegistry.activeClients(CLIENT_WINDOW_MS)
        val pending = clientRegistry.pendingClients(PENDING_WINDOW_MS)
        _state.update {
            it.copy(
                connectedClients = active.size,
                clients = active,
                pendingClients = pending,
                blockedClients = clientRegistry.blockedHosts(),
                requireApproval = clientRegistry.requireApproval,
            )
        }
    }

    // ---- Client access control --------------------------------------------------

    fun setRequireApproval(enabled: Boolean) {
        clientRegistry.requireApproval = enabled
        if (!enabled) clientRegistry.approveAllPending()
        appContext?.let { RegistryStore.saveRequireApproval(it, enabled) }
        pushClientState()
    }

    fun approveClient(token: String) = clientRegistry.approve(token)

    fun denyClient(token: String) = clientRegistry.deny(token)

    fun blockClient(host: String) {
        clientRegistry.block(host)
        appContext?.let { RegistryStore.saveBlocked(it, clientRegistry.blockedHosts().toSet()) }
    }

    fun unblockClient(host: String) {
        clientRegistry.unblock(host)
        appContext?.let { RegistryStore.saveBlocked(it, clientRegistry.blockedHosts().toSet()) }
    }

    // ---- Receiving files -------------------------------------------------------

    private fun updateUpload(transform: (UploadSettings) -> UploadSettings) {
        val next = transform(_uploadSettings.value)
        _uploadSettings.value = next
        appContext?.let { RegistryStore.saveUploadSettings(it, next, defaultUploadFolder) }
    }

    fun setUploadEnabled(enabled: Boolean) {
        updateUpload { it.copy(enabled = enabled) }
        if (enabled) runCatching { File(_uploadSettings.value.folder).mkdirs() }
    }

    fun setUploadFolder(path: String) = updateUpload { it.copy(folder = path) }

    fun setUploadLimitEnabled(enabled: Boolean) = updateUpload { it.copy(limitEnabled = enabled) }

    fun setUploadLimit(value: Double, unit: SizeUnit) {
        if (value <= 0 || value.isNaN()) return
        updateUpload { it.copy(limitValue = value, limitUnit = unit) }
    }

    fun resetUploadUsage() = uploadQuota.reset()

    /** A client finished sending [file]: let the gallery / other apps see it. */
    private fun onFileReceived(file: File) {
        appContext?.let { ctx ->
            runCatching { MediaScannerConnection.scanFile(ctx, arrayOf(file.absolutePath), null, null) }
        }
    }

    /** Remove `.part` leftovers of uploads interrupted by a crash or a killed process. */
    private fun cleanupPartialUploads() {
        runCatching {
            File(_uploadSettings.value.folder).listFiles { f ->
                f.isFile && f.name.startsWith(".nsupload-") && f.name.endsWith(".part")
            }?.forEach { it.delete() }
        }
    }

    private fun persist() {
        appContext?.let { RegistryStore.save(it, registry.snapshot()) }
    }

    /**
     * Set or clear the access PIN. Existing client sessions are invalidated so that
     * everyone must log in again with the new PIN — no server restart needed.
     */
    fun setPin(newPin: String?) {
        pin = newPin?.ifBlank { null }
        appContext?.let { RegistryStore.savePin(it, pin) }
        clientRegistry.clear()
        _state.update { it.copy(authEnabled = pin != null, connectedClients = 0, clients = emptyList()) }
    }

    /** Start the server bound to all interfaces on [port]. Idempotent. */
    fun start(host: String?, port: Int = ServerState.DEFAULT_PORT, isOnLan: Boolean = true): Result<Unit> {
        server?.let { return Result.success(Unit) }
        return runCatching {
            clientRegistry.clear()
            cleanupPartialUploads()
            val uploads = UploadHandler(
                settings = { _uploadSettings.value },
                quota = uploadQuota,
                onReceived = { file, _, _ -> onFileReceived(file) },
            )
            val srv = LocalStreamServer(port, registry, clientRegistry, uploads) { pin }
            srv.start(LocalStreamServer.READ_TIMEOUT_MS, false)
            server = srv
            _state.update {
                it.copy(
                    isRunning = true,
                    host = host,
                    port = port,
                    startedAtEpoch = System.currentTimeMillis(),
                    authEnabled = pin != null,
                    sharedItemCount = registry.size,
                    isOnLan = isOnLan,
                    lastError = null,
                )
            }
        }.onFailure { e ->
            server = null
            _state.update { it.copy(isRunning = false, lastError = e.message) }
        }
    }

    fun stop() {
        runCatching { server?.stop() }
        server = null
        clientRegistry.clear()
        _state.update { it.copy(isRunning = false, connectedClients = 0, clients = emptyList()) }
    }

    /** Reflect a change to the shared-items registry immediately, and persist it. */
    fun onRegistryChanged() {
        persist()
        _state.update { it.copy(sharedItemCount = registry.size) }
    }

    /** Recompute live counters (called periodically by the service). */
    fun refreshStats() {
        server ?: return
        pushClientState()
        _state.update { it.copy(sharedItemCount = registry.size) }
    }
}
