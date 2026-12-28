package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.TestEvents.at
import `in`.hridayan.driftly.calendarsync.domain.TestEvents.identity
import `in`.hridayan.driftly.calendarsync.domain.TestEvents.instance
import `in`.hridayan.driftly.calendarsync.domain.TestEvents.weeklyLecture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

class EventSeriesGrouperTest {

    private val calendars = mapOf(1L to "cal-semester", 2L to "cal-personal")

    @Test
    fun groupsRecurringOccurrencesIntoOneSeries() {
        val series = EventSeriesGrouper.group(
            weeklyLecture(10, "MATH 4552 Lecture", weeks = 3),
            mapOf(10L to identity(10, syncId = "g-lecture")),
            calendars
        )
        assertEquals(1, series.size)
        assertEquals(6, series.single().occurrences.size)
        assertEquals(SeriesIdentitySource.SYNC_ID, series.single().identitySource)
        assertTrue(series.single().isRecurring)
    }

    @Test
    fun keyIsStableWhenProviderRowIdsChange() {
        val before = EventSeriesGrouper.group(
            weeklyLecture(10, "Lecture", 1), mapOf(10L to identity(10, syncId = "g1")), calendars
        )
        val afterResync = EventSeriesGrouper.group(
            weeklyLecture(777, "Lecture", 1), mapOf(777L to identity(777, syncId = "g1")), calendars
        )
        assertEquals(before.single().key, afterResync.single().key)
    }

    @Test
    fun prefersIcalUidThenSyncIdThenTitle() {
        val events = listOf(
            instance(1, "A", at(2027, 1, 11, 9), recurring = false),
            instance(2, "B", at(2027, 1, 11, 10), recurring = false),
            instance(3, "C", at(2027, 1, 11, 11), recurring = false)
        )
        val ids = mapOf(
            1L to identity(1, uid = "ical-1", syncId = "g-1"),
            2L to identity(2, syncId = "g-2"),
            3L to identity(3)
        )
        val sources = EventSeriesGrouper.group(events, ids, calendars).associate { it.title to it.identitySource }
        assertEquals(SeriesIdentitySource.ICAL_UID, sources["A"])
        assertEquals(SeriesIdentitySource.SYNC_ID, sources["B"])
        assertEquals(SeriesIdentitySource.TITLE, sources["C"])
    }

    @Test
    fun recurrenceExceptionJoinsItsParentSeries() {
        // One Wednesday lecture moved to Thursday: the provider stores it as exception row 11.
        val moved = instance(11, "Lecture", at(2027, 1, 14, 14), originalEventId = 10)
        val series = EventSeriesGrouper.group(
            weeklyLecture(10, "Lecture", 1).take(1) + moved,
            mapOf(
                10L to identity(10, syncId = "g-lecture"),
                11L to identity(11, syncId = "g-lecture_20270113T141000Z", originalSyncId = "g-lecture", originalEventId = 10)
            ),
            calendars
        )
        assertEquals(1, series.size)
        assertEquals(2, series.single().occurrences.size)
    }

    @Test
    fun exceptionUsesOriginalSyncIdWhenParentRowWasNotRead() {
        val regular = EventSeriesGrouper.group(
            weeklyLecture(10, "Lecture", 1), mapOf(10L to identity(10, syncId = "g-lecture")), calendars
        ).single()
        val exceptionOnly = EventSeriesGrouper.group(
            listOf(instance(11, "Lecture (moved)", at(2027, 1, 14, 14), originalEventId = 10)),
            mapOf(11L to identity(11, syncId = "x", originalSyncId = "g-lecture", originalEventId = 10)),
            calendars
        ).single()
        assertEquals(regular.key, exceptionOnly.key)
    }

    @Test
    fun sameEventIdInDifferentCalendarsStaysSeparate() {
        val events = weeklyLecture(10, "Lecture", 1, calendarId = 1) +
                weeklyLecture(20, "Lecture", 1, calendarId = 2)
        val ids = mapOf(10L to identity(10, syncId = "same"), 20L to identity(20, syncId = "same"))
        val series = EventSeriesGrouper.group(events, ids, calendars)
        assertEquals(2, series.size)
        assertNotEquals(series[0].key, series[1].key)
    }

    @Test
    fun lectureAndRecitationAreSeparateSeries() {
        val events = weeklyLecture(10, "MATH 4552 Lecture", 2) +
                listOf(instance(20, "MATH 4552 Recitation", at(2027, 1, 15, 13)))
        val ids = mapOf(10L to identity(10, syncId = "lec"), 20L to identity(20, syncId = "rec"))
        assertEquals(2, EventSeriesGrouper.group(events, ids, calendars).size)
    }

    @Test
    fun oneOffEventIsNotRecurring() {
        val series = EventSeriesGrouper.group(
            listOf(instance(30, "Makeup session", at(2027, 2, 6, 10), recurring = false)),
            mapOf(30L to identity(30, syncId = "makeup")),
            calendars
        ).single()
        assertFalse(series.isRecurring)
    }

    @Test
    fun eventsFromUnknownCalendarsAreIgnored() {
        val series = EventSeriesGrouper.group(
            weeklyLecture(10, "Lecture", 1, calendarId = 99), emptyMap(), calendars
        )
        assertTrue(series.isEmpty())
    }

    @Test
    fun representativeTitleIsTheMostCommon() {
        val events = weeklyLecture(10, "Lecture", 2) +
                instance(11, "Lecture - Room change", at(2027, 1, 27, 9, 10), originalEventId = 10)
        val series = EventSeriesGrouper.group(
            events,
            mapOf(10L to identity(10, syncId = "g"), 11L to identity(11, originalEventId = 10)),
            calendars
        ).single()
        assertEquals("Lecture", series.title)
        assertEquals(5, series.occurrences.size)
    }

    @Test
    fun nextOccurrenceSkipsPastOnes() {
        val series = EventSeriesGrouper.group(
            weeklyLecture(10, "Lecture", 2), mapOf(10L to identity(10, syncId = "g")), calendars
        ).single()
        val next = series.nextOccurrence(at(2027, 1, 14, 12))
        assertEquals(at(2027, 1, 18, 9, 10), next?.beginMillis)
        assertEquals(null, series.nextOccurrence(at(2027, 3, 1, 0)))
    }

    @Test
    fun weeklyPatternGroupsDaysSharingATime() {
        val occurrences = weeklyLecture(10, "Lecture", 3) +
                instance(10, "Lecture", at(2027, 1, 15, 13), minutes = 50)
        val slots = WeeklyPattern.summarize(occurrences, TestEvents.zone)
        assertEquals(2, slots.size)
        assertEquals(listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), slots[0].days)
        assertEquals(LocalTime.of(9, 10), slots[0].start)
        assertEquals(LocalTime.of(10, 5), slots[0].end)
        assertEquals(6, slots[0].occurrenceCount)
        assertEquals(listOf(DayOfWeek.FRIDAY), slots[1].days)
    }

    @Test
    fun weeklyPatternKeepsLocalTimeAcrossDst() {
        // 2027-03-08 (before DST) and 2027-03-15 (after) are both 9:10 local.
        val occurrences = listOf(
            instance(10, "Lecture", at(2027, 3, 8, 9, 10)),
            instance(10, "Lecture", at(2027, 3, 15, 9, 10))
        )
        val slots = WeeklyPattern.summarize(occurrences, TestEvents.zone)
        assertEquals(1, slots.size)
        assertEquals(2, slots.single().occurrenceCount)
    }
}
