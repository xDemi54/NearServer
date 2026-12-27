package com.nearserver.app.ui.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.nearserver.app.core.model.ServerState
import com.nearserver.app.server.ServerManager
import com.nearserver.app.server.StreamingService
import kotlinx.coroutines.flow.StateFlow

/**
 * Backs the Dashboard. Server state is owned by [ServerManager]; this VM only
 * forwards user intents to the foreground service and exposes the shared state flow.
 */
class DashboardViewModel(app: Application) : AndroidViewModel(app) {

    val state: StateFlow<ServerState> = ServerManager.state

    /** Start the server if stopped, stop it if running. */
    fun toggleServer() {
        val context = getApplication<Application>()
        if (ServerManager.isRunning) {
            StreamingService.stop(context)
        } else {
            StreamingService.start(context, ServerState.DEFAULT_PORT)
        }
    }

    /** Apply (or clear, when [pin] is blank/null) the access PIN. */
    fun applyPin(pin: String?) = ServerManager.setPin(pin)

    /** Toggle the "every client must be approved" requirement. */
    fun setRequireApproval(enabled: Boolean) = ServerManager.setRequireApproval(enabled)

    fun approveClient(token: String) = ServerManager.approveClient(token)
    fun denyClient(token: String) = ServerManager.denyClient(token)
    fun blockClient(host: String) = ServerManager.blockClient(host)
    fun unblockClient(host: String) = ServerManager.unblockClient(host)
}
