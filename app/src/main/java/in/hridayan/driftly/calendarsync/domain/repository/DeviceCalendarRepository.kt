package `in`.hridayan.driftly.calendarsync.domain.repository

import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventInstance
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarReadResult
import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar
import `in`.hridayan.driftly.calendarsync.domain.model.EventIdentity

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

    /**
     * Stable identifiers for the given events. Columns the provider does not expose are
     * returned as null rather than failing the whole read.
     */
    suspend fun getEventIdentities(eventIds: Set<Long>): CalendarReadResult<Map<Long, EventIdentity>>
}
