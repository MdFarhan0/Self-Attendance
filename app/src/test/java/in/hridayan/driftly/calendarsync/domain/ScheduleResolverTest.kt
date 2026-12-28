package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

/** Fake timetable and calendar data only. */
class ScheduleResolverTest {

    private fun t(value: String) = LocalTime.parse(value)

    private fun manual(subjectId: Int, start: String, end: String, scheduleId: Int = subjectId) =
        ManualClass(subjectId, t(start), t(end), location = "Room $subjectId", scheduleId = scheduleId)

    private fun session(
        id: Long, subjectId: Int, start: String, end: String,
        cancelled: Boolean = false, startMillis: Long = 0
    ) = CalendarSessionEntity(
        id = id, seriesKey = "cal\u001Euid:$subjectId", occurrenceKey = "t:$id", subjectId = subjectId,
        title = "Fake", location = "Hall", startMillis = startMillis, endMillis = startMillis + 1,
        date = "2027-01-11", startTime = start, endTime = end, cancelled = cancelled
    )

    @Test
    fun classDayIsHeldCancelledOrNone() {
        assertEquals(ClassDay.HELD, ScheduleResolver.classDay(listOf(manual(1, "09:10", "10:05")), emptyList()))
        assertEquals(ClassDay.HELD, ScheduleResolver.classDay(emptyList(), listOf(session(1, 1, "09:10", "10:05"))))
        // The imported cancellation removes the overlapping manual class: nothing is held.
        assertEquals(
            ClassDay.CANCELLED,
            ScheduleResolver.classDay(listOf(manual(1, "09:10", "10:05")), listOf(session(1, 1, "09:10", "10:05", cancelled = true)))
        )
        // A cancelled imported class next to a held manual one: still a class day.
        assertEquals(
            ClassDay.HELD,
            ScheduleResolver.classDay(listOf(manual(1, "14:00", "15:00")), listOf(session(1, 1, "09:10", "10:05", cancelled = true)))
        )
        assertEquals(null, ScheduleResolver.classDay(emptyList(), emptyList()))
    }

    @Test
    fun withoutImportedClassesTheManualTimetableIsUnchanged() {
        val day = ScheduleResolver.resolveDay(listOf(manual(1, "09:10", "10:05"), manual(2, "11:00", "12:00")), emptyList())

        assertEquals(listOf(1, 2), day.map { it.subjectId })
        assertTrue(day.all { it.sessionId == null })
    }

    @Test
    fun overlappingImportedClassReplacesTheManualOne() {
        val day = ScheduleResolver.resolveDay(
            listOf(manual(1, "09:10", "10:05")),
            listOf(session(7, 1, "09:15", "10:05"))
        )

        assertEquals(1, day.size)
        assertEquals(7L, day.single().sessionId)
        assertEquals("Hall", day.single().location)
    }

    @Test
    fun cancelledImportedClassRemovesTheOverlappingManualOne() {
        val day = ScheduleResolver.resolveDay(
            listOf(manual(1, "09:10", "10:05"), manual(2, "11:00", "12:00")),
            listOf(session(7, 1, "09:10", "10:05", cancelled = true))
        )

        assertEquals(listOf(2), day.map { it.subjectId })
    }

    @Test
    fun importedClassOfAnotherSubjectOrTimeDoesNotAffectManualClasses() {
        val day = ScheduleResolver.resolveDay(
            listOf(manual(1, "09:10", "10:05")),
            listOf(session(7, 2, "09:10", "10:05"), session(8, 1, "14:00", "15:00", cancelled = true))
        )

        assertEquals(listOf(1, 2), day.map { it.subjectId }.sorted())
        assertTrue(day.any { it.subjectId == 1 && it.sessionId == null })
    }

    @Test
    fun touchingTimesDoNotOverlap() {
        assertFalse(ScheduleResolver.overlaps(t("09:00"), t("10:00"), t("10:00"), t("11:00")))
        assertTrue(ScheduleResolver.overlaps(t("09:00"), t("10:01"), t("10:00"), t("11:00")))
    }

    @Test
    fun resultIsSortedByStartTime() {
        val day = ScheduleResolver.resolveDay(
            listOf(manual(1, "13:00", "14:00")),
            listOf(session(7, 2, "08:00", "09:00"))
        )

        assertEquals(listOf(t("08:00"), t("13:00")), day.map { it.start })
    }

    @Test
    fun alarmPlanSkipsCancelledPastFarAndOrphanedClasses() {
        val now = 1_000_000L
        val day = 24L * 60 * 60 * 1000
        val sessions = listOf(
            session(1, 1, "09:00", "10:00", startMillis = now + 60_000),            // planned
            session(2, 1, "09:00", "10:00", startMillis = now - 60_000),            // started
            session(3, 1, "09:00", "10:00", startMillis = now + 8 * day),           // beyond 7 days
            session(4, 1, "09:00", "10:00", cancelled = true, startMillis = now + 60_000),
            session(5, 9, "09:00", "10:00", startMillis = now + 60_000),            // subject deleted
            session(6, 1, "09:00", "10:00", startMillis = now + 2 * day)            // planned
        )

        val plan = SessionAlarmPlanner.plan(sessions, now, existingSubjectIds = setOf(1))

        assertEquals(listOf(1L, 6L), plan.map { it.id })
    }

    @Test
    fun notificationIdsStayClearOfScheduleIdsAndActionRequestCodes() {
        val id = SessionAlarmPlanner.notificationId(123_456_789_012L)
        assertTrue(id >= 150_000_000)
        // NotificationHelper derives action request codes as id * 10 + n; must not overflow.
        assertTrue(id.toLong() * 10 + 3 <= Int.MAX_VALUE)
    }
}
