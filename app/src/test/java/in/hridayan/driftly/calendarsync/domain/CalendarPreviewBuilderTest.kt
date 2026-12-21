package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventInstance
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarPreviewBuilderTest {

    private val zone = ZoneId.of("America/New_York")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun instance(
        title: String,
        begin: Long,
        end: Long = begin + 55 * 60_000,
        allDay: Boolean = false,
        status: CalendarEventStatus = CalendarEventStatus.CONFIRMED,
        eventId: Long = title.hashCode().toLong()
    ) = CalendarEventInstance(
        eventId = eventId,
        calendarId = 1,
        title = title,
        beginMillis = begin,
        endMillis = end,
        isAllDay = allDay,
        eventTimeZone = zone.id,
        location = null,
        status = status,
        isRecurring = false,
        originalEventId = null,
        originalInstanceTimeMillis = null
    )

    @Test
    fun build_sortsByStartThenTitle() {
        val t = at(2027, 1, 12, 9)
        val result = CalendarPreviewBuilder.build(
            listOf(
                instance("Physics Lecture", at(2027, 1, 12, 11)),
                instance("Math Recitation", t),
                instance("Analysis Lecture", t)
            )
        )
        assertEquals(
            listOf("Analysis Lecture", "Math Recitation", "Physics Lecture"),
            result.events.map { it.title }
        )
    }

    @Test
    fun build_excludesAndCountsAllDayAndCancelled() {
        val result = CalendarPreviewBuilder.build(
            listOf(
                instance("Lecture", at(2027, 1, 12, 9)),
                instance("Spring break", at(2027, 3, 8, 0), allDay = true),
                instance("Cancelled lecture", at(2027, 1, 14, 9), status = CalendarEventStatus.CANCELLED),
                instance("Cancelled all-day", at(2027, 1, 15, 0), allDay = true, status = CalendarEventStatus.CANCELLED)
            )
        )
        assertEquals(listOf("Lecture"), result.events.map { it.title })
        assertEquals(1, result.hiddenAllDayCount)
        assertEquals(2, result.hiddenCancelledCount)
    }

    @Test
    fun build_keepsTentativeAndUnknownStatus() {
        val result = CalendarPreviewBuilder.build(
            listOf(
                instance("Tentative", at(2027, 1, 12, 9), status = CalendarEventStatus.TENTATIVE),
                instance("Unknown", at(2027, 1, 12, 10), status = CalendarEventStatus.UNKNOWN)
            )
        )
        assertEquals(2, result.events.size)
    }

    @Test
    fun build_dropsEventsEndingBeforeTheyStart() {
        val start = at(2027, 1, 12, 9)
        val result = CalendarPreviewBuilder.build(listOf(instance("Broken", start, end = start - 1)))
        assertTrue(result.events.isEmpty())
    }

    @Test
    fun build_truncatesAndFlags() {
        val events = (0 until 5).map { instance("E$it", at(2027, 1, 12, 8 + it), eventId = it.toLong()) }
        val truncated = CalendarPreviewBuilder.build(events, maxItems = 3)
        assertEquals(listOf("E0", "E1", "E2"), truncated.events.map { it.title })
        assertTrue(truncated.isTruncated)
        assertFalse(CalendarPreviewBuilder.build(events, maxItems = 5).isTruncated)
    }

    @Test
    fun upcomingWindow_startsAtLocalMidnightAndSpansWholeDays() {
        val now = at(2027, 1, 12, 15, 30)
        val window = CalendarPreviewBuilder.upcomingWindow(now, zone, days = 30)
        assertEquals(at(2027, 1, 12, 0), window.startMillis)
        assertEquals(at(2027, 2, 11, 0), window.endMillis)
    }

    @Test
    fun upcomingWindow_handlesDstTransition() {
        // US DST starts 2027-03-14; the window must still end at local midnight.
        val now = at(2027, 3, 13, 12)
        val window = CalendarPreviewBuilder.upcomingWindow(now, zone, days = 2)
        val end = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(window.endMillis), zone)
        assertEquals(LocalDateTime.of(2027, 3, 15, 0, 0), end.toLocalDateTime())
        assertEquals(47L * 60 * 60 * 1000, window.endMillis - window.startMillis)
    }
}
