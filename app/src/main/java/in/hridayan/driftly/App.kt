package `in`.hridayan.driftly

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import `in`.hridayan.driftly.calendarsync.work.CalendarSyncScheduler

@HiltAndroidApp
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // Optional calendar sync: refresh imported classes on launch (no-op when it's off).
        CalendarSyncScheduler.enqueueSync(this)
    }
}

