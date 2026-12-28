package `in`.hridayan.driftly.calendarsync.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.android.EntryPointAccessors
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import kotlinx.coroutines.flow.first

/** Background calendar sync. Failures are recorded in the sync status, not retried. */
class CalendarSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(applicationContext, CalendarSyncEntryPoint::class.java)
        entryPoint.coordinator().syncAndRefresh()

        val enabled = entryPoint.settingsRepository()
            .getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED).first()
        if (enabled && inputData.getString(CalendarSyncScheduler.KEY_TRIGGER) == CalendarSyncScheduler.TRIGGER_CHANGE) {
            CalendarSyncScheduler.rearmOnChange(applicationContext)
        }
        return Result.success()
    }
}
