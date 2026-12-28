package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventInstance
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventStatus
import java.time.Instant
import java.time.ZoneId

data class PreviewWindow(val startMillis: Long, val endMillis: Long)

data class CalendarPreview(
    val events: List<CalendarEventInstance>,
    val hiddenAllDayCount: Int,
    val hiddenCancelledCount: Int,
    val isTruncated: Boolean
)

object CalendarPreviewBuilder {

    const val DEFAULT_WINDOW_DAYS = 30L
    const val DEFAULT_MAX_ITEMS = 100

    /** From the start of today (in [zone]) through the end of the day [days] - 1 days later. */
    fun upcomingWindow(
        nowMillis: Long,
        zone: ZoneId,
        days: Long = DEFAULT_WINDOW_DAYS
    ): PreviewWindow {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(days).atStartOfDay(zone).toInstant().toEpochMilli()
        return PreviewWindow(start, end)
    }

    /**
     * Timed, non-cancelled occurrences sorted by start. All-day and cancelled occurrences are
     * excluded by default (they are rarely classes) but counted so the UI can say so.
     */
    fun build(
        instances: List<CalendarEventInstance>,
        maxItems: Int = DEFAULT_MAX_ITEMS
    ): CalendarPreview {
        val cancelled = instances.count { it.status == CalendarEventStatus.CANCELLED }
        val remaining = instances.filter { it.status != CalendarEventStatus.CANCELLED }
        val allDay = remaining.count { it.isAllDay }

        val timed = remaining
            .filter { !it.isAllDay && it.endMillis >= it.beginMillis }
            .sortedWith(compareBy<CalendarEventInstance> { it.beginMillis }.thenBy { it.title })

        return CalendarPreview(
            events = timed.take(maxItems),
            hiddenAllDayCount = allDay,
            hiddenCancelledCount = cancelled,
            isTruncated = timed.size > maxItems
        )
    }
}
