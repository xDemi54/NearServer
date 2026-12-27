package com.nearserver.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.nearserver.app.core.util.Lang
import com.nearserver.app.server.ServerManager
import com.nearserver.app.server.StreamingService

/**
 * Application entry point — creates the foreground-service notification channel and
 * configures Coil so the File Manager can show both image and **video** thumbnails.
 */
class NearServerApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        Lang.init(this)
        createChannels(this)
        // Restore shares persisted from a previous session.
        ServerManager.init(this)
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()

    companion object {
        /** Create or update notification channel names/descriptions in the active language. */
        fun createChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val localized = Lang.wrapContext(context)
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

                val serverChannel = NotificationChannel(
                    StreamingService.CHANNEL_ID,
                    localized.getString(R.string.server_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = localized.getString(R.string.server_channel_desc)
                    setShowBadge(false)
                }

                // Separate, higher-importance channel so access requests actually alert.
                val requestChannel = NotificationChannel(
                    StreamingService.REQUEST_CHANNEL_ID,
                    localized.getString(R.string.request_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = localized.getString(R.string.request_channel_desc)
                }

                manager.createNotificationChannel(serverChannel)
                manager.createNotificationChannel(requestChannel)
            }
        }
    }
}
