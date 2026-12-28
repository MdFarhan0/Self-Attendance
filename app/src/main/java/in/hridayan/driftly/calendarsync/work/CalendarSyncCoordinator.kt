package `in`.hridayan.driftly.calendarsync.work

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.driftly.calendarsync.domain.CalendarSyncEngine
import `in`.hridayan.driftly.calendarsync.domain.CalendarSyncResult
import `in`.hridayan.driftly.calendarsync.reminders.CalendarSessionAlarmScheduler
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import `in`.hridayan.driftly.settings.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** Runs a sync and keeps reminders and background sync in step with the result and settings. */
@Singleton
class CalendarSyncCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val engine: CalendarSyncEngine,
    private val alarmScheduler: CalendarSessionAlarmScheduler,
    private val settingsRepository: SettingsRepository
) {
    /** Syncs, then refreshes reminders whatever the outcome (stored classes are still valid). */
    suspend fun syncAndRefresh(): CalendarSyncResult {
        val result = engine.sync()
        alarmScheduler.refresh()
        updateBackgroundWork()
        return result
    }

    /** After a link change or removal: imported classes changed without a calendar read. */
    suspend fun refreshReminders() = alarmScheduler.refresh()

    /** Schedules or cancels background sync to match the integration switch. */
    suspend fun updateBackgroundWork() {
        if (settingsRepository.getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED).first()) {
            CalendarSyncScheduler.ensureBackgroundSync(context)
        } else {
            CalendarSyncScheduler.cancelBackgroundSync(context)
        }
    }

    /** Requests a sync soon in the background (e.g. after the selection or semester changed). */
    fun requestSync() = CalendarSyncScheduler.enqueueSync(context)
}
