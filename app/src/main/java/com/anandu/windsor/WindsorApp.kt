package com.anandu.windsor

import android.app.Application
import com.anandu.windsor.store.Settings
import com.anandu.windsor.work.Notifier
import com.anandu.windsor.work.Scheduler
import kotlinx.coroutines.launch

class WindsorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        com.anandu.windsor.work.LiveCharge.createChannel(this)
        // KEEP: an already-running schedule is left alone, so this is cheap on every start.
        if (Settings.get(this).account.value != null) {
            Scheduler.start(this)
            com.anandu.windsor.work.DailyJobs.schedule(this)
            // After an app update the widget shows its loading spinner until something redraws it.
            kotlinx.coroutines.MainScope().launch { com.anandu.windsor.widget.WidgetUpdater.refresh(this@WindsorApp) }
        }
    }
}
