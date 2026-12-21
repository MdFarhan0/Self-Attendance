package `in`.hridayan.driftly.calendarsync.domain.repository

import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventInstance
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarReadResult
import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar

/**
 * Read-only access to calendars stored on the device. Implementations must never write to
 * the Calendar Provider.
 */
interface DeviceCalendarRepository {
    fun hasReadPermission(): Boolean

    suspend fun getCalendars(): CalendarReadResult<List<DeviceCalendar>>

    /**
     * Occurrences overlapping [startMillis, endMillis) in the given calendars, sorted by start.
     */
    suspend fun getInstances(
        calendarIds: Set<Long>,
        startMillis: Long,
        endMillis: Long
    ): CalendarReadResult<List<CalendarEventInstance>>
}
