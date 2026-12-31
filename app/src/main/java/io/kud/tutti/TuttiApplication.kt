package io.kud.tutti

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import io.kud.tutti.keepalive.AppFront
import io.kud.tutti.platform.diagnostic.AppLog
import io.kud.tutti.platform.diagnostic.CrashLog
import io.kud.tutti.platform.sync.SettingsSync
import io.kud.tutti.protocol.diagnostic.EventLog
import io.kud.tutti.protocol.net.ForegroundTracker
import io.kud.tutti.quick.QuickRuntime
import javax.inject.Inject

@HiltAndroidApp
class TuttiApplication : Application() {
    @Inject lateinit var sync: SettingsSync
    @Inject lateinit var nightHours: io.kud.tutti.auto.NightHoursRunner
    @Inject lateinit var sleepRestore: io.kud.tutti.sleep.SleepRestoreRunner

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        trackForeground()
        QuickRuntime.start(this)
        // Settings sync at every process start: catches a change whose debounce the last process
        // didn't outlive, and another phone's change before any screen opens.
        sync.start()
        sync.request()
        // Sound that follows the hour: watches the window for as long as the process runs.
        nightHours.start()
        // Restores the pre-fade volume once the bar powers back on after a gentle switch-off.
        sleepRestore.start()
    }

    /**
     * Logs when the app goes to the foreground or the background ([ForegroundTracker]), so a link
     * drop in the event log can be lined up with it, and tells [AppFront].
     */
    private fun trackForeground() {
        val tracker = ForegroundTracker()
        fun say(line: String?) {
            AppFront.update(tracker.inFront)
            line ?: return
            Log.i("tutti.app", line)
            AppLog.events.record(EventLog.Kind.CONNECTION, line)
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) = say(tracker.onStarted())
            override fun onActivityStopped(activity: Activity) = say(tracker.onStopped(activity.isChangingConfigurations))
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}
