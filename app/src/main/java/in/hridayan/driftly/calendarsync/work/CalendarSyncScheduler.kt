package `in`.hridayan.driftly.calendarsync.work

import android.content.Context
import android.provider.CalendarContract
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.time.Duration

/**
 * When calendar sync runs in the background: on app launch, after reboot or an app update,
 * every 6 hours, and shortly after the device's calendar data changes. Every run goes through
 * the same sync, which changes nothing unless the calendar was read completely.
 */
object CalendarSyncScheduler {
    private const val WORK_NOW = "calendar_sync_now"
    private const val WORK_PERIODIC = "calendar_sync_periodic"
    private const val WORK_ON_CHANGE = "calendar_sync_on_change"
    internal const val KEY_TRIGGER = "trigger"
    internal const val TRIGGER_CHANGE = "change"

    /**
     * A sync as soon as possible. The worker itself does nothing if integration is off. A sync
     * already running may have read the links before a change, so this one runs after it.
     */
    fun enqueueSync(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NOW,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<CalendarSyncWorker>().build()
        )
    }

    fun ensureBackgroundSync(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.enqueueUniquePeriodicWork(
            WORK_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CalendarSyncWorker>(Duration.ofHours(6)).build()
        )
        workManager.enqueueUniqueWork(WORK_ON_CHANGE, ExistingWorkPolicy.KEEP, onChangeRequest())
    }

    /** A content trigger fires once; the worker re-arms it after the current run. */
    internal fun rearmOnChange(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_ON_CHANGE, ExistingWorkPolicy.APPEND_OR_REPLACE, onChangeRequest()
        )
    }

    fun cancelBackgroundSync(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(WORK_PERIODIC)
        workManager.cancelUniqueWork(WORK_ON_CHANGE)
    }

    private fun onChangeRequest() = OneTimeWorkRequestBuilder<CalendarSyncWorker>()
        .setConstraints(
            Constraints.Builder()
                .addContentUriTrigger(CalendarContract.CONTENT_URI, true)
                // Calendar apps write in bursts while syncing; wait for them to settle.
                .setTriggerContentUpdateDelay(Duration.ofMinutes(1))
                .setTriggerContentMaxDelay(Duration.ofMinutes(10))
                .build()
        )
        .setInputData(workDataOf(KEY_TRIGGER to TRIGGER_CHANGE))
        .build()
}
