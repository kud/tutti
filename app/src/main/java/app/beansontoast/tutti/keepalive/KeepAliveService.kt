package app.beansontoast.tutti.keepalive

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
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import app.beansontoast.tutti.MainActivity
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.platform.net.LanRoute
import app.beansontoast.tutti.protocol.net.KeepAliveEnd
import app.beansontoast.tutti.protocol.net.KeepAliveInputs
import app.beansontoast.tutti.protocol.net.KeepAlivePolicy
import app.beansontoast.tutti.quick.notification.QuickNotifications
import app.beansontoast.tutti.sleep.SleepTimers
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the links up for a few minutes after the remote leaves the screen: a `connectedDevice`
 * foreground service (tutti plays nothing, so not a media one) that holds the sessions with
 * [TuttiController.retain] for as long as it runs. [KeepAlivePolicy] says when it ends; the
 * sessions then pause as they do without it.
 *
 * One notification, never two: while the media controls are posted, theirs is the foreground
 * notification and stays when the service ends; otherwise the service posts its own, silent, with
 * a Disconnect action. Everything here runs on the main thread.
 */
@AndroidEntryPoint
class KeepAliveService : Service() {
    @Inject lateinit var controller: TuttiController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var holding = false
    private var onMediaControls = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            end(KeepAliveEnd.DISCONNECT)
        } else if (show() && !holding) {
            // show() first: every startForegroundService is owed a startForeground.
            hold()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        letGo()
        super.onDestroy()
    }

    private fun hold() {
        // Started too late: the sessions have paused, and nothing reopens them out of sight.
        if (!controller.sessionsLive) {
            KeepAlive.log("keep alive: the links had already paused")
            finish()
            return
        }
        holding = true
        controller.retain()
        KeepAlive.log("keep alive: links kept by a foreground service, on ${if (onMediaControls) "the media controls" else "its own notification"}")
        val since = SystemClock.elapsedRealtime()
        scope.launch {
            // Moves only when the links go all down or come back, so its value dates the drop.
            var downSince: Long? = null
            combine(
                AppFront.inFront,
                controller.state.map { it.links.anyLive() }.distinctUntilChanged(),
                LanRoute.blocked,
                SleepTimers.state.map { it != null }.distinctUntilChanged(),
            ) { inFront, live, blocked, timer ->
                KeepAliveInputs(inFront, live, networkBlocked = blocked, sleepTimerActive = timer)
            }.collectLatest { seen ->
                downSince = if (seen.linksLive) null else downSince ?: SystemClock.elapsedRealtime()
                while (true) {
                    val now = SystemClock.elapsedRealtime()
                    val inputs = seen.copy(allLinksDownMs = downSince?.let { now - it }, keptMs = now - since)
                    val why = KeepAlivePolicy.ends(inputs)
                    if (why != null) {
                        end(why)
                        return@collectLatest
                    }
                    delay(KeepAlivePolicy.nextCheckInMs(inputs))
                }
            }
        }
        scope.launch {
            // The media controls went (turned off, or the TV did): carry on with a notification of our own.
            QuickNotifications.posted.collect { posted -> if (posted == null && onMediaControls && holding) show() }
        }
    }

    /** Becomes, or stays, a foreground service on the notification to use now. False when Android refuses. */
    private fun show(): Boolean {
        val media = QuickNotifications.posted.value
        if (media == null) ensureChannel()
        return try {
            ServiceCompat.startForeground(
                this,
                if (media != null) QuickNotifications.NOTIFICATION_ID else OWN_ID,
                media ?: ownNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
            onMediaControls = media != null
            true
        } catch (e: Exception) {
            KeepAlive.refused(e)
            letGo()
            stopSelf()
            false
        }
    }

    private fun end(why: KeepAliveEnd) {
        if (holding) KeepAlive.log("keep alive: ended, ${why.label}")
        letGo()
        finish()
    }

    private fun letGo() {
        if (!holding) return
        holding = false
        controller.release()
    }

    private fun finish() {
        // The media controls outlive the service; our own notification goes with it.
        ServiceCompat.stopForeground(this, if (onMediaControls) ServiceCompat.STOP_FOREGROUND_DETACH else ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.remote_session_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.remote_session_channel_description)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        NotificationManagerCompat.from(this).createNotificationChannel(channel)
    }

    private fun ownNotification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val openApp = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(this, REQUEST_OPEN, openApp, flags)
        val disconnect = PendingIntent.getService(this, REQUEST_DISCONNECT, intent(this, ACTION_DISCONNECT), flags)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.quick_ic_tv)
            .setContentTitle(getString(R.string.remote_session_title))
            .setContentText(getString(R.string.remote_session_text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(open)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_close),
                    getString(R.string.remote_session_disconnect),
                    disconnect,
                ).build(),
            )
            .apply {
                // Android 12 and later hold a foreground notification back for 10 s unless asked to show it at once.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }
            .build()
    }

    companion object {
        const val ACTION_START = "app.beansontoast.tutti.keepalive.START"
        const val ACTION_DISCONNECT = "app.beansontoast.tutti.keepalive.DISCONNECT"
        private const val CHANNEL_ID = "remote_session"
        private const val OWN_ID = 0x5A30
        private const val REQUEST_OPEN = 0x5A31
        private const val REQUEST_DISCONNECT = 0x5A32

        fun intent(context: Context, action: String): Intent = Intent(context, KeepAliveService::class.java).setAction(action)
    }
}
