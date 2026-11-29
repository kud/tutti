package io.kud.tutti.keepalive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import io.kud.tutti.MainActivity
import io.kud.tutti.R
import io.kud.tutti.controller.TuttiController
import io.kud.tutti.platform.diagnostic.AppLog
import io.kud.tutti.protocol.diagnostic.EventLog
import io.kud.tutti.protocol.net.FgsHost
import io.kud.tutti.quick.notification.QuickNotifications
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * What keeps the links honest while the app is out of sight: a `connectedDevice` foreground
 * service, started by the controller's link policy ([io.kud.tutti.protocol.net.LinkRunPolicy])
 * the moment the last screen stops while links are live and the release linger runs. tutti plays
 * nothing, so it is not a media service.
 *
 * One notification, never two: with the media-control notification posted, that one becomes the
 * foreground notification (same id, adopted by `startForeground`, detached again when the service
 * ends, so the controls stay); otherwise the service posts its own, silent and ongoing, with one
 * Disconnect action. Without the notification permission it runs all the same.
 */
@AndroidEntryPoint
class RemoteSessionService : Service() {
    @Inject lateinit var controller: TuttiController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var onMediaNotification = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = this
    }

    override fun onDestroy() {
        running = null
        scope.cancel()
        RemoteSession.set { it.copy(active = false, starting = false) }
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> begin(intent.getStringExtra(EXTRA_HOST)?.let { runCatching { FgsHost.valueOf(it) }.getOrNull() } ?: FgsHost.OWN)
            ACTION_DISCONNECT -> {
                controller.disconnectFromBackground()
                end()
            }
            // A restart without an intent, or an unknown action: nothing asked for it.
            else -> {
                // A started service owes startForeground, even to stop at once.
                if (!RemoteSession.state.value.active) begin(FgsHost.OWN)
                end()
            }
        }
        return START_NOT_STICKY
    }

    /** `startForeground` within seconds of the start, on the media notification when it is posted. */
    private fun begin(host: FgsHost) {
        val media = if (host == FgsHost.MEDIA_CONTROLS) QuickNotifications.current() else null
        val notification = media ?: ownNotification(this)
        val id = if (media != null) QuickNotifications.NOTIFICATION_ID else OWN_ID
        if (media == null) ensureChannel(this)
        try {
            ServiceCompat.startForeground(this, id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: Exception) {
            RemoteSession.refuse(e.javaClass.simpleName)
            stopSelf()
            return
        }
        onMediaNotification = media != null
        RemoteSession.set { it.copy(active = true, starting = false) }
        AppLog.events.record(
            EventLog.Kind.CONNECTION,
            "remote session: foreground service running on ${if (onMediaNotification) "the media controls notification" else "its own notification"}",
        )
        if (onMediaNotification) {
            // The media notification went away (turned off, no TV): the service keeps a notification of its own.
            scope.launch {
                QuickNotifications.posted.drop(1).collect { posted ->
                    if (!posted && onMediaNotification) {
                        ensureChannel(this@RemoteSessionService)
                        runCatching {
                            ServiceCompat.startForeground(
                                this@RemoteSessionService,
                                OWN_ID,
                                ownNotification(this@RemoteSessionService),
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                            )
                        }
                        onMediaNotification = false
                    }
                }
            }
        }
    }

    /** Stops the foreground state: the media notification stays (detached), our own goes. */
    internal fun end() {
        ServiceCompat.stopForeground(this, if (onMediaNotification) ServiceCompat.STOP_FOREGROUND_DETACH else ServiceCompat.STOP_FOREGROUND_REMOVE)
        RemoteSession.set { it.copy(active = false, starting = false) }
        stopSelf()
    }

    companion object {
        const val ACTION_START = "io.kud.tutti.keepalive.START"
        const val ACTION_DISCONNECT = "io.kud.tutti.keepalive.DISCONNECT"
        const val EXTRA_HOST = "host"
        const val CHANNEL_ID = "remote_session"
        private const val OWN_ID = 0x5A30
        private const val REQUEST_OPEN = 0x5A31
        private const val REQUEST_DISCONNECT = 0x5A32

        @Volatile internal var running: RemoteSessionService? = null

        fun intent(context: Context, action: String): Intent = Intent(context, RemoteSessionService::class.java).setAction(action)

        private fun ensureChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.remote_session_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.remote_session_channel_description)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            NotificationManagerCompat.from(context).createNotificationChannel(channel)
        }

        private fun ownNotification(context: Context): Notification {
            val open = PendingIntent.getActivity(
                context,
                REQUEST_OPEN,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val disconnect = PendingIntent.getService(
                context,
                REQUEST_DISCONNECT,
                intent(context, ACTION_DISCONNECT),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.quick_ic_tv)
                .setContentTitle(context.getString(R.string.remote_session_title))
                .setContentText(context.getString(R.string.remote_session_text))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setContentIntent(open)
                .addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_close), context.getString(R.string.remote_session_disconnect), disconnect).build())
                .apply {
                    // Android 12+ defers a foreground notification by 10 s unless asked to show at once.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
                .build()
        }
    }
}
