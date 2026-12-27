package com.nearserver.app.server

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.nearserver.app.MainActivity
import com.nearserver.app.R
import com.nearserver.app.core.model.ServerState
import com.nearserver.app.core.util.Lang
import com.nearserver.app.core.util.NetworkUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that hosts the embedded server. Keeps the process alive under
 * Doze/battery optimisation, advertises the service via mDNS, holds a Wi-Fi + CPU
 * lock while streaming, and shows an ongoing notification with a Stop action.
 */
class StreamingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var statsJob: Job? = null

    private var nsd: NsdHelper? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutdown()
                return START_NOT_STICKY
            }
            else -> startServer(intent)
        }
        return START_STICKY
    }

    private fun startServer(intent: Intent?) {
        Lang.init(this)
        // Prefer the Wi-Fi/Ethernet address; a cellular address is unreachable on the LAN.
        val host = NetworkUtils.getLanIpAddress(this)
        val onLan = host != null
        val port = intent?.getIntExtra(EXTRA_PORT, ServerState.DEFAULT_PORT) ?: ServerState.DEFAULT_PORT

        // Must call startForeground promptly after the service starts.
        startInForeground(host, port)
        acquireLocks()

        val result = ServerManager.start(host, port, onLan)
        if (result.isFailure) {
            shutdown()
            return
        }

        nsd = NsdHelper(this).apply { register(port) }

        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive) {
                ServerManager.refreshStats()
                NotificationManagerCompat.from(this@StreamingService)
                    .notify(NOTIF_ID, buildNotification(running = true, host = host, port = port))
                updatePendingNotification()
                delay(STATS_INTERVAL_MS)
            }
        }
    }

    private fun shutdown() {
        statsJob?.cancel()
        nsd?.unregister()
        nsd = null
        ServerManager.stop()
        releaseLocks()
        NotificationManagerCompat.from(this).cancel(PENDING_NOTIF_ID)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Raise/clear a heads-up notification when clients are waiting for approval. */
    private fun updatePendingNotification() {
        val pending = ServerManager.state.value.pendingClients
        val manager = NotificationManagerCompat.from(this)
        if (pending.isEmpty()) {
            manager.cancel(PENDING_NOTIF_ID)
            return
        }
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = if (pending.size == 1) {
            Lang.tr("${pending[0].nick} czeka na dostęp", "${pending[0].nick} is waiting for access")
        } else {
            Lang.tr("${pending.size} urządzeń czeka na dostęp", "${pending.size} devices waiting for access")
        }
        val localized = Lang.wrapContext(this)
        val notification = NotificationCompat.Builder(this, REQUEST_CHANNEL_ID)
            .setContentTitle(localized.getString(R.string.request_notification_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(openIntent)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        manager.notify(PENDING_NOTIF_ID, notification)
    }

    override fun onDestroy() {
        statsJob?.cancel()
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    /**
     * Android 15+ enforces a daily time limit on `dataSync` foreground services and
     * calls this when it is reached. We must stop promptly here — otherwise the system
     * kills the app with an exception. We shut the server down cleanly and tell the
     * user why, so they can restart it.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Foreground service timed out (type=$fgsType); stopping server")
        notifyAutoStopped()
        shutdown()
    }

    private fun notifyAutoStopped() {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val localized = Lang.wrapContext(this)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(localized.getString(R.string.server_notification_stopped))
            .setContentText(localized.getString(R.string.server_timeout_text))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        NotificationManagerCompat.from(this).notify(TIMEOUT_NOTIF_ID, notification)
    }

    // ---- Notification -----------------------------------------------------------

    private fun startInForeground(host: String?, port: Int) {
        val notification = buildNotification(running = true, host = host, port = port)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIF_ID, notification, type)
    }

    private fun buildNotification(running: Boolean, host: String?, port: Int): Notification =
        buildRunningNotification(this, host, port)

    // ---- Locks ------------------------------------------------------------------

    private fun acquireLocks() {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        wifiLock = wifi?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "NearServer:wifi")
            ?.apply { setReferenceCounted(false); acquire() }

        val power = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NearServer:cpu")
            ?.apply { setReferenceCounted(false); acquire() }
    }

    private fun releaseLocks() {
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wifiLock = null
        wakeLock = null
    }

    companion object {
        private const val TAG = "StreamingService"
        const val CHANNEL_ID = "nearserver_server"
        const val REQUEST_CHANNEL_ID = "nearserver_requests"
        private const val NOTIF_ID = 42
        private const val TIMEOUT_NOTIF_ID = 43
        private const val PENDING_NOTIF_ID = 44
        private const val STATS_INTERVAL_MS = 3_000L

        const val ACTION_START = "com.nearserver.app.action.START"
        const val ACTION_STOP = "com.nearserver.app.action.STOP"
        const val EXTRA_PORT = "extra_port"

        fun start(context: Context, port: Int = ServerState.DEFAULT_PORT) {
            val intent = Intent(context, StreamingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PORT, port)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, StreamingService::class.java).apply { action = ACTION_STOP }
            ContextCompat.startForegroundService(context, intent)
        }

        /** Immediately re-post the ongoing notification (e.g. after switching language). */
        fun refreshNotificationIfRunning(context: Context) {
            val s = ServerManager.state.value
            if (!s.isRunning) return
            NotificationManagerCompat.from(context)
                .notify(NOTIF_ID, buildRunningNotification(context, s.host, s.port))
        }

        private fun buildRunningNotification(context: Context, host: String?, port: Int): Notification {
            val localized = Lang.wrapContext(context)
            val openIntent = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val stopIntent = PendingIntent.getService(
                context, 1,
                Intent(context, StreamingService::class.java).apply { action = ACTION_STOP },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val text = if (host != null) "http://$host:$port" else localized.getString(R.string.app_name)
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle(localized.getString(R.string.server_notification_running))
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(openIntent)
                .addAction(0, localized.getString(R.string.action_stop), stopIntent)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build()
        }
    }
}
