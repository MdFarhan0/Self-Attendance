package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.model.CalendarReadResult
import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar
import `in`.hridayan.driftly.calendarsync.domain.repository.DeviceCalendarRepository
import javax.inject.Inject

/** Event series read from the selected calendars, with counts of events left out. */
data class LoadedEvents(
    val series: List<EventSeries>,
    val hiddenAllDayCount: Int,
    val hiddenCancelledCount: Int
)

/**
 * Reads the selected calendars' timed, non-cancelled events in [PreviewWindow] and groups them
 * into series. Shared by the settings page and sync so both see the same series keys.
 * Returns [CalendarReadResult.Success] only if every read succeeded.
 */
class CalendarSeriesReader @Inject constructor(
    private val calendarRepository: DeviceCalendarRepository
) {
    suspend fun read(
        allCalendars: List<DeviceCalendar>,
        calendarIds: Set<Long>,
        window: PreviewWindow
    ): CalendarReadResult<LoadedEvents> {
        if (calendarIds.isEmpty()) {
            return CalendarReadResult.Success(LoadedEvents(emptyList(), 0, 0))
        }

        val instances = when (
            val result = calendarRepository.getInstances(calendarIds, window.startMillis, window.endMillis)
        ) {
            is CalendarReadResult.Success -> result.data
            CalendarReadResult.PermissionMissing -> return CalendarReadResult.PermissionMissing
            CalendarReadResult.Unavailable -> return CalendarReadResult.Unavailable
        }

        val filtered = CalendarPreviewBuilder.build(instances, maxItems = Int.MAX_VALUE)
        val eventIds = filtered.events.flatMap { listOfNotNull(it.eventId, it.originalEventId) }.toSet()

        // Without identities, series would be keyed by title and saved links could appear
        // lost, so a failed identity read fails the whole read.
        val identities = when (val result = calendarRepository.getEventIdentities(eventIds)) {
            is CalendarReadResult.Success -> result.data
            CalendarReadResult.PermissionMissing -> return CalendarReadResult.PermissionMissing
            CalendarReadResult.Unavailable -> return CalendarReadResult.Unavailable
        }

        return CalendarReadResult.Success(
            LoadedEvents(
                series = EventSeriesGrouper.group(
                    instances = filtered.events,
                    identities = identities,
                    calendarKeys = allCalendars.associate { it.id to it.stableKey }
                ),
                hiddenAllDayCount = filtered.hiddenAllDayCount,
                hiddenCancelledCount = filtered.hiddenCancelledCount
            )
        )
    }
}
