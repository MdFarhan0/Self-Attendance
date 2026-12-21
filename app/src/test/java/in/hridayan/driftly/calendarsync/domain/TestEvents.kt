package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventInstance
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventStatus
import `in`.hridayan.driftly.calendarsync.domain.model.EventIdentity
import java.time.LocalDateTime
import java.time.ZoneId

/** Fake calendar data for tests. No real calendar content. */
internal object TestEvents {
    val zone: ZoneId = ZoneId.of("America/New_York")

    fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    fun instance(
        eventId: Long,
        title: String,
        begin: Long,
        minutes: Int = 55,
        calendarId: Long = 1,
        recurring: Boolean = true,
        originalEventId: Long? = null
    ) = CalendarEventInstance(
        eventId = eventId,
        calendarId = calendarId,
        title = title,
        beginMillis = begin,
        endMillis = begin + minutes * 60_000L,
        isAllDay = false,
        eventTimeZone = zone.id,
        location = null,
        status = CalendarEventStatus.CONFIRMED,
        isRecurring = recurring,
        originalEventId = originalEventId,
        originalInstanceTimeMillis = null
    )

    fun identity(
        eventId: Long,
        uid: String? = null,
        syncId: String? = null,
        originalSyncId: String? = null,
        originalEventId: Long? = null
    ) = EventIdentity(eventId, uid, syncId, originalSyncId, originalEventId)

    /** Weekly Mon/Wed 9:10 occurrences of [eventId] for [weeks] weeks from 2027-01-11 (a Monday). */
    fun weeklyLecture(eventId: Long, title: String, weeks: Int, calendarId: Long = 1) =
        (0 until weeks).flatMap { week ->
            listOf(
                instance(eventId, title, at(2027, 1, 11 + week * 7, 9, 10), calendarId = calendarId),
                instance(eventId, title, at(2027, 1, 13 + week * 7, 9, 10), calendarId = calendarId)
            )
        }
}
