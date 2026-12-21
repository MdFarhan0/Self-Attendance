package `in`.hridayan.driftly.calendarsync.reminders

import android.content.Context
import dagger.hilt.android.EntryPointAccessors
import `in`.hridayan.driftly.calendarsync.domain.ScheduleResolver
import `in`.hridayan.driftly.calendarsync.work.CalendarSyncEntryPoint
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** Lets the manual timetable's reminders skip a class an imported class replaced or cancelled. */
object ManualClassOverrides {
    /**
     * True if, on [date], an imported class of the same subject overlaps this manual class (it
     * either replaces it, with its own reminder, or cancels it). False when calendar integration
     * is off or on any error, so a manual reminder is never lost because of calendar sync.
     */
    suspend fun isOverridden(
        context: Context,
        subjectId: Int,
        startTime: String,
        endTime: String,
        date: LocalDate = LocalDate.now()
    ): Boolean = try {
        val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, CalendarSyncEntryPoint::class.java)
        val enabled = entryPoint.settingsRepository().getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED).first()
        val start = ScheduleResolver.parseTime(startTime)
        val end = ScheduleResolver.parseTime(endTime)
        enabled && start != null && end != null && ScheduleResolver.isManualOverridden(
            start, end, entryPoint.calendarSyncDao().getSessionsForSubjectOnDate(subjectId, date.toString())
        )
    } catch (_: Exception) {
        false
    }
}
