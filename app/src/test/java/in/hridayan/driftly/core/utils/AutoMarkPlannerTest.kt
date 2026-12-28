package `in`.hridayan.driftly.core.utils

import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import `in`.hridayan.driftly.core.data.model.ClassScheduleEntity
import `in`.hridayan.driftly.core.domain.model.AttendanceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Fake timetable and calendar data only. */
class AutoMarkPlannerTest {

    // Monday 2027-01-18; "yesterday" is Sunday 01-17, Friday is 01-15.
    private val today = LocalDate.of(2027, 1, 18)
    private val friday = "2027-01-15"
    private fun millis(date: String, time: String) =
        LocalDateTime.parse("${date}T$time").toInstant(ZoneOffset.UTC).toEpochMilli()

    private val afterEverything = millis("2027-01-18", "07:00")

    private fun schedule(subjectId: Int, dayOfWeek: Int, start: String = "09:10", end: String = "10:05") =
        ClassScheduleEntity(id = subjectId * 10 + dayOfWeek, subjectId = subjectId, dayOfWeek = dayOfWeek, startTime = start, endTime = end)

    private fun session(
        id: Long, subjectId: Int, date: String, start: String = "09:10", end: String = "10:05",
        cancelled: Boolean = false, importedAt: Long = millis("2027-01-01", "00:00"),
        confirmedAt: Long = afterEverything
    ) = CalendarSessionEntity(
        id = id, seriesKey = "cal\u001Euid:s$subjectId", occurrenceKey = "t:$id", subjectId = subjectId,
        title = "Fake", startMillis = millis(date, start), endMillis = millis(date, end),
        date = date, startTime = start, endTime = end, cancelled = cancelled, importedAtMillis = importedAt,
        confirmedAtMillis = confirmedAt
    )

    private fun plan(
        schedules: List<ClassScheduleEntity> = emptyList(),
        sessions: List<CalendarSessionEntity> = emptyList(),
        subjects: Set<Int> = setOf(1, 2),
        existing: Set<Pair<Int, String>> = emptySet(),
        status: AttendanceStatus = AttendanceStatus.ABSENT
    ) = planAutoMarks(today, status, subjects, schedules, existing, sessions, daysBack = 7)

    @Test
    fun manualOnlyBehaviourIsUnchanged() {
        // Friday classes for subject 1, within the last 7 days: one Friday.
        val marks = plan(schedules = listOf(schedule(1, 5)))

        assertEquals(listOf(1 to friday), marks.map { it.subjectId to it.date })
        assertEquals(AttendanceStatus.ABSENT, marks.single().status)
    }

    @Test
    fun alreadyMarkedDaysAreLeftAlone() {
        assertTrue(plan(schedules = listOf(schedule(1, 5)), existing = setOf(1 to friday)).isEmpty())
    }

    @Test
    fun deletedSubjectsAreNotMarked() {
        assertTrue(plan(schedules = listOf(schedule(9, 5))).isEmpty())
    }

    @Test
    fun calendarOnlySubjectIsMarkedFromImportedClass() {
        val marks = plan(sessions = listOf(session(1, 2, friday)))

        assertEquals(listOf(2 to friday), marks.map { it.subjectId to it.date })
        assertEquals(AttendanceStatus.ABSENT, marks.single().status)
    }

    @Test
    fun classCancelledInTheCalendarIsMarkedCancelledNotAbsent() {
        val marks = plan(schedules = listOf(schedule(1, 5)), sessions = listOf(session(1, 1, friday, cancelled = true)))

        assertEquals(AttendanceStatus.CANCELLED, marks.single().status)
    }

    @Test
    fun oneCancelledAndOneHeldClassMarksTheDayWithTheChosenStatus() {
        val marks = plan(
            sessions = listOf(
                session(1, 2, friday, "09:10", "10:05", cancelled = true),
                session(2, 2, friday, "14:00", "15:00")
            ),
            status = AttendanceStatus.PRESENT
        )

        assertEquals(AttendanceStatus.PRESENT, marks.single().status)
    }

    @Test
    fun classNotYetConfirmedAfterItEndedIsLeftForLater() {
        val unconfirmed = session(1, 2, friday, confirmedAt = 0)

        assertTrue(plan(sessions = listOf(unconfirmed)).isEmpty())
        // The unconfirmed class also holds back the subject's overlapping manual class.
        assertTrue(plan(schedules = listOf(schedule(2, 5)), sessions = listOf(unconfirmed)).isEmpty())
        // A cancelled one waits too.
        assertTrue(plan(sessions = listOf(session(1, 2, friday, cancelled = true, confirmedAt = 0))).isEmpty())
    }

    @Test
    fun anUnconfirmedClassOnlyHoldsBackItsOwnSubject() {
        val marks = plan(schedules = listOf(schedule(1, 5)), sessions = listOf(session(1, 2, friday, confirmedAt = 0)))

        assertEquals(listOf(1), marks.map { it.subjectId })
    }

    @Test
    fun classImportedAfterItEndedIsNotBackfilled() {
        val lateImport = millis("2027-01-17", "12:00")

        assertTrue(plan(sessions = listOf(session(1, 2, friday, importedAt = lateImport))).isEmpty())
        assertTrue(plan(sessions = listOf(session(1, 2, friday, cancelled = true, importedAt = lateImport))).isEmpty())
    }

    @Test
    fun backfilledClassStillStopsTheOverlappingManualClassBeingMarked() {
        val lateImport = millis("2027-01-17", "12:00")
        val marks = plan(
            schedules = listOf(schedule(1, 5)),
            sessions = listOf(session(1, 1, friday, cancelled = true, importedAt = lateImport))
        )

        assertTrue(marks.isEmpty())
    }

    @Test
    fun manualClassOfAnotherSubjectIsUnaffectedByImportedClasses() {
        val marks = plan(schedules = listOf(schedule(1, 5)), sessions = listOf(session(1, 2, friday, cancelled = true)))

        assertEquals(
            mapOf(1 to AttendanceStatus.ABSENT, 2 to AttendanceStatus.CANCELLED),
            marks.associate { it.subjectId to it.status }
        )
    }
}
