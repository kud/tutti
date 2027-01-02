package app.beansontoast.tutti

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import app.beansontoast.tutti.keepalive.AppFront
import app.beansontoast.tutti.platform.diagnostic.AppLog
import app.beansontoast.tutti.platform.diagnostic.CrashLog
import app.beansontoast.tutti.platform.sync.SettingsSync
import app.beansontoast.tutti.protocol.diagnostic.EventLog
import app.beansontoast.tutti.protocol.net.ForegroundTracker
import app.beansontoast.tutti.quick.QuickRuntime
import javax.inject.Inject

@HiltAndroidApp
class TuttiApplication : Application() {
    @Inject lateinit var sync: SettingsSync
    @Inject lateinit var nightHours: app.beansontoast.tutti.auto.NightHoursRunner
    @Inject lateinit var sleepRestore: app.beansontoast.tutti.sleep.SleepRestoreRunner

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
