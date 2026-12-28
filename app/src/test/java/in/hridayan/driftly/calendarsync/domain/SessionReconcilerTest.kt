package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import `in`.hridayan.driftly.calendarsync.domain.TestEvents.at
import `in`.hridayan.driftly.calendarsync.domain.TestEvents.zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fake calendar data only. */
class SessionReconcilerTest {

    private val cal = "google␟student@example.edu␟sync:cal1"
    private val otherCal = "google␟student@example.edu␟sync:cal2"
    private val series = "$cal\u001Euid:lecture-1"

    // "Now" is Monday 2027-01-18 08:00; semester window covers January to the end of April.
    private val now = at(2027, 1, 18, 8)
    private val scope = SyncScope(
        windowStartMillis = at(2027, 1, 11, 0),
        windowEndMillis = at(2027, 5, 1, 0),
        selectedCalendarKeys = setOf(cal),
        readCalendarKeys = setOf(cal),
        activeSeriesKeys = setOf(series)
    )

    private fun source(start: Long, key: String = "t:$start", subjectId: Int = 1, title: String = "MATH 101") =
        SessionSource(series, key, subjectId, title, location = null, startMillis = start, endMillis = start + 55 * 60_000L)

    /** Stores [sources] as a sync would, giving them ids. */
    private fun stored(vararg sources: SessionSource): List<CalendarSessionEntity> =
        SessionReconciler.reconcile(emptyList(), sources.toList(), scope, now, zone)
            .inserts.mapIndexed { i, e -> e.copy(id = i + 1L) }

    /** Stored by a sync that ran before the classes ended, so not yet confirmed. */
    private fun storedBeforeItEnded(vararg sources: SessionSource) =
        stored(*sources).map { it.copy(confirmedAtMillis = 0) }

    @Test
    fun classImportedAfterItEndedIsConfirmedByThatRead() {
        val session = stored(source(at(2027, 1, 13, 9, 10))).single()
        assertEquals(now, session.confirmedAtMillis)
        assertEquals(0L, stored(source(at(2027, 1, 20, 9, 10))).single().confirmedAtMillis)
    }

    private fun reconcile(existing: List<CalendarSessionEntity>, desired: List<SessionSource>, s: SyncScope = scope) =
        SessionReconciler.reconcile(existing, desired, s, now, zone)

    /** Applies [changes] to [existing] like the DAO would. */
    private fun apply(existing: List<CalendarSessionEntity>, changes: SessionChanges): List<CalendarSessionEntity> {
        val updated = changes.updates.associateBy { it.id }
        val next = existing.filter { it.id !in changes.deleteIds }.map { updated[it.id] ?: it }
        val maxId = existing.maxOfOrNull { it.id } ?: 0
        return next + changes.inserts.mapIndexed { i, e -> e.copy(id = maxId + i + 1) }
    }

    @Test
    fun newOccurrencesAreAddedWithLocalDateAndTimes() {
        val changes = reconcile(emptyList(), listOf(source(at(2027, 1, 20, 9, 10))))

        val session = changes.inserts.single()
        assertEquals("2027-01-20", session.date)
        assertEquals("09:10", session.startTime)
        assertEquals("10:05", session.endTime)
        assertFalse(session.cancelled)
    }

    @Test
    fun pastOccurrencesInTheWindowAreAddedOnFirstSync() {
        val changes = reconcile(emptyList(), listOf(source(at(2027, 1, 11, 9, 10))))
        assertEquals(1, changes.addedCount)
    }

    @Test
    fun syncingTheSameReadTwiceChangesNothing() {
        val desired = listOf(source(at(2027, 1, 11, 9, 10)), source(at(2027, 1, 20, 9, 10)))
        val first = apply(emptyList(), reconcile(emptyList(), desired))

        assertTrue(reconcile(first, desired).isEmpty)
    }

    @Test
    fun movedOccurrenceIsUpdatedInPlace() {
        val original = at(2027, 1, 20, 9, 10)
        val existing = stored(source(original))

        // Same occurrence key (original start), new time.
        val moved = source(at(2027, 1, 21, 14), key = "t:$original")
        val changes = reconcile(existing, listOf(moved))

        assertEquals(0, changes.addedCount)
        assertEquals(1, changes.changedCount)
        assertEquals(existing.single().id, changes.updates.single().id)
        assertEquals("2027-01-21", changes.updates.single().date)
        assertEquals("14:00", changes.updates.single().startTime)
    }

    @Test
    fun futureOccurrenceMissingFromTheReadIsCancelledNotDeleted() {
        val existing = stored(source(at(2027, 1, 20, 9, 10)), source(at(2027, 1, 25, 9, 10)))

        val changes = reconcile(existing, listOf(source(at(2027, 1, 25, 9, 10))))

        assertEquals(1, changes.cancelledCount)
        assertTrue(changes.updates.single().cancelled)
        assertTrue(changes.deleteIds.isEmpty())
    }

    @Test
    fun cancelledOccurrenceThatReappearsIsRestored() {
        val start = at(2027, 1, 20, 9, 10)
        val existing = stored(source(start)).map { it.copy(cancelled = true) }

        val changes = reconcile(existing, listOf(source(start)))

        assertFalse(changes.updates.single().cancelled)
        assertEquals(0, changes.cancelledCount)
    }

    @Test
    fun settledSessionsAreNeverChanged() {
        // Ended 10 days before "now": past the 7-day settling period.
        val wide = scope.copy(windowStartMillis = at(2027, 1, 1, 0))
        val existing = SessionReconciler.reconcile(emptyList(), listOf(source(at(2027, 1, 8, 9, 10))), wide, now, zone)
            .inserts.mapIndexed { i, e -> e.copy(id = i + 1L) }

        // Missing from the read, renamed, or unlinked: all ignored for a settled session.
        assertTrue(reconcile(existing, emptyList(), wide).isEmpty)
        assertTrue(reconcile(existing, listOf(source(at(2027, 1, 8, 9, 10), title = "Renamed")), wide).isEmpty)
        assertTrue(reconcile(existing, emptyList(), wide.copy(activeSeriesKeys = emptySet())).isEmpty)
    }

    @Test
    fun recentlyEndedClassCanStillBeCancelled() {
        // Ended 5 days before "now": a late cancellation is still recorded.
        val existing = stored(source(at(2027, 1, 13, 9, 10)))

        val changes = reconcile(existing, emptyList())

        assertEquals(1, changes.cancelledCount)
        assertTrue(changes.updates.single().cancelled)
    }

    @Test
    fun startedClassesAreKeptWhenUnlinkedOrDeselected() {
        val existing = stored(source(at(2027, 1, 13, 9, 10)))

        assertTrue(reconcile(existing, emptyList(), scope.copy(activeSeriesKeys = emptySet())).isEmpty)
        assertTrue(
            reconcile(existing, emptyList(), scope.copy(selectedCalendarKeys = setOf(otherCal), readCalendarKeys = setOf(otherCal))).isEmpty
        )
    }

    @Test
    fun newSessionsRecordWhenTheyWereImportedAndUpdatesKeepIt() {
        val start = at(2027, 1, 20, 9, 10)
        val existing = stored(source(start))
        assertEquals(now, existing.single().importedAtMillis)

        val later = now + 60 * 60_000L
        val moved = SessionReconciler.reconcile(existing, listOf(source(start + 60_000, key = "t:$start")), scope, later, zone)

        assertEquals(now, moved.updates.single().importedAtMillis)
    }

    @Test
    fun sessionsOutsideTheReadWindowAreNotCancelled() {
        val existing = stored(source(at(2027, 5, 3, 9, 10)))

        assertTrue(reconcile(existing, emptyList()).isEmpty)
    }

    @Test
    fun sessionsOfASelectedCalendarThatWasNotReadAreKept() {
        val existing = stored(source(at(2027, 1, 20, 9, 10)))

        // The calendar is still selected but was missing from the device (e.g. account removed).
        val changes = reconcile(existing, emptyList(), scope.copy(readCalendarKeys = emptySet()))

        assertTrue(changes.isEmpty)
    }

    @Test
    fun futureSessionsOfADeselectedCalendarAreRemoved() {
        val existing = stored(source(at(2027, 1, 13, 9, 10)), source(at(2027, 1, 20, 9, 10)))

        val changes = reconcile(
            existing, emptyList(),
            scope.copy(selectedCalendarKeys = setOf(otherCal), readCalendarKeys = setOf(otherCal))
        )

        assertEquals(listOf(existing[1].id), changes.deleteIds)
    }

    @Test
    fun futureSessionsOfAnUnlinkedSeriesAreRemoved() {
        val existing = stored(source(at(2027, 1, 13, 9, 10)), source(at(2027, 1, 20, 9, 10)))

        val changes = reconcile(existing, emptyList(), scope.copy(activeSeriesKeys = emptySet()))

        assertEquals(listOf(existing[1].id), changes.deleteIds)
        assertEquals(0, changes.cancelledCount)
    }

    @Test
    fun relinkingMovesFutureSessionsToTheNewSubject() {
        val existing = stored(source(at(2027, 1, 13, 9, 10)), source(at(2027, 1, 20, 9, 10)))

        val changes = reconcile(
            existing,
            listOf(source(at(2027, 1, 13, 9, 10), subjectId = 2), source(at(2027, 1, 20, 9, 10), subjectId = 2))
        )

        // Both the recently ended and the future class move to the new subject.
        assertEquals(listOf(2, 2), changes.updates.map { it.subjectId })
        assertEquals(existing.map { it.id }, changes.updates.map { it.id })
    }

    @Test
    fun desiredSessionsOnlyForSeriesLinkedToExistingSubjects() {
        val grouped = EventSeriesGrouper.group(
            instances = TestEvents.weeklyLecture(1, "MATH 101", weeks = 2) +
                TestEvents.weeklyLecture(2, "CHEM 110", weeks = 2) +
                TestEvents.weeklyLecture(3, "PHYS 211", weeks = 2),
            identities = mapOf(
                1L to TestEvents.identity(1, uid = "math"),
                2L to TestEvents.identity(2, uid = "chem"),
                3L to TestEvents.identity(3, uid = "phys")
            ),
            calendarKeys = mapOf(1L to cal)
        )
        val keyOf = grouped.associate { it.title to it.key }
        val mappings = mapOf(
            keyOf.getValue("MATH 101") to SeriesMapping(keyOf.getValue("MATH 101"), "MATH 101", subjectId = 1),
            keyOf.getValue("CHEM 110") to SeriesMapping(keyOf.getValue("CHEM 110"), "CHEM 110", excluded = true),
            keyOf.getValue("PHYS 211") to SeriesMapping(keyOf.getValue("PHYS 211"), "PHYS 211", subjectId = 99)
        )

        val desired = SessionReconciler.desiredSessions(grouped, mappings, existingSubjectIds = setOf(1))

        assertEquals(4, desired.size)
        assertTrue(desired.all { it.subjectId == 1 && it.seriesKey == keyOf.getValue("MATH 101") })
        assertEquals(setOf(keyOf.getValue("MATH 101")), SessionReconciler.activeSeriesKeys(mappings, setOf(1)))
    }

    @Test
    fun exceptionKeepsTheKeyOfTheOccurrenceItReplaces() {
        val original = at(2027, 1, 20, 9, 10)
        val exception = TestEvents.instance(7, "MATH 101", at(2027, 1, 21, 14), recurring = false, originalEventId = 1)
            .copy(originalInstanceTimeMillis = original)
        val regular = TestEvents.instance(1, "MATH 101", at(2027, 1, 18, 9, 10))
        val s = EventSeries("$cal\u001Euid:x", 1, "MATH 101", SeriesIdentitySource.ICAL_UID, listOf(regular, exception))

        val keys = SessionReconciler.occurrenceKeys(s).map { it.second }

        assertEquals(listOf("t:${regular.beginMillis}", "t:$original"), keys)
    }

    @Test
    fun loneOneOffEventKeepsItsKeyWhenMoved() {
        fun oneOff(begin: Long) = EventSeries(
            "$cal\u001Euid:exam", 1, "Midterm", SeriesIdentitySource.ICAL_UID,
            listOf(TestEvents.instance(5, "Midterm", begin, recurring = false))
        )

        val before = SessionReconciler.occurrenceKeys(oneOff(at(2027, 2, 10, 10))).single().second
        val after = SessionReconciler.occurrenceKeys(oneOff(at(2027, 2, 12, 10))).single().second

        assertEquals(before, after)
    }

    @Test
    fun narrowingTheSemesterRemovesFutureClassesOutsideIt() {
        val inside = source(at(2027, 1, 20, 9, 10))
        val after = source(at(2027, 4, 26, 9, 10))
        val existing = stored(inside, after)

        // The semester now ends on 15 April; the 26 April class is no longer read.
        val narrowed = scope.copy(windowEndMillis = at(2027, 4, 16, 0), windowIsSemester = true)
        val changes = reconcile(existing, listOf(inside), narrowed)

        assertEquals(listOf(existing[1].id), changes.deleteIds)
        assertTrue(changes.updates.isEmpty())
    }

    @Test
    fun classesOutsideTheDefaultWindowAreKept() {
        val existing = stored(source(at(2027, 4, 26, 9, 10)))

        // Without a semester the window is just how far ahead was read, not a choice.
        val shortWindow = scope.copy(windowEndMillis = at(2027, 2, 17, 0), windowIsSemester = false)

        assertTrue(reconcile(existing, emptyList(), shortWindow).isEmpty)
    }

    @Test
    fun startedClassesBeforeALaterSemesterStartAreKept() {
        val existing = stored(source(at(2027, 1, 13, 9, 10)))

        val later = scope.copy(windowStartMillis = at(2027, 1, 15, 0), windowIsSemester = true)

        assertTrue(reconcile(existing, emptyList(), later).isEmpty)
    }

    @Test
    fun endedClassIsConfirmedOnceByACompleteRead() {
        // Ended 5 days before "now"; stored before it ended, so unconfirmed.
        val start = at(2027, 1, 13, 9, 10)
        val existing = storedBeforeItEnded(source(start))

        val first = reconcile(existing, listOf(source(start)))
        assertEquals(now, first.updates.single().confirmedAtMillis)
        // A confirmation alone isn't reported as a change.
        assertEquals(0, first.changedCount)
        assertEquals(1, first.confirmedOnlyCount)

        // Confirmed once; the next read with the same data changes nothing.
        assertTrue(reconcile(apply(existing, first), listOf(source(start))).isEmpty)
    }

    @Test
    fun endedClassMissingFromACompleteReadIsConfirmedAsCancelled() {
        val existing = storedBeforeItEnded(source(at(2027, 1, 13, 9, 10)))

        val changes = reconcile(existing, emptyList())

        val updated = changes.updates.single()
        assertTrue(updated.cancelled)
        assertEquals(now, updated.confirmedAtMillis)
        assertEquals(1, changes.cancelledCount)
        assertEquals(0, changes.changedCount)
    }

    @Test
    fun classesThatHaveNotEndedOrWereNotReadStayUnconfirmed() {
        val future = stored(source(at(2027, 1, 20, 9, 10)))
        assertTrue(reconcile(future, listOf(source(at(2027, 1, 20, 9, 10)))).isEmpty)

        // Its calendar wasn't read this time: no confirmation.
        val ended = storedBeforeItEnded(source(at(2027, 1, 13, 9, 10)))
        assertTrue(reconcile(ended, emptyList(), scope.copy(readCalendarKeys = emptySet())).isEmpty)
    }

    @Test
    fun aMoveAfterConfirmationKeepsTheConfirmation() {
        val start = at(2027, 1, 13, 9, 10)
        val confirmed = stored(source(start)).map { it.copy(confirmedAtMillis = now - 60_000) }

        val changes = reconcile(confirmed, listOf(source(start + 30 * 60_000L, key = "t:$start")))

        assertEquals(now - 60_000, changes.updates.single().confirmedAtMillis)
        assertEquals(1, changes.changedCount)
    }

    @Test
    fun withNoCalendarsSelectedFutureClassesGoAndPastOnesStayAsTheyWere() {
        val existing = storedBeforeItEnded(source(at(2027, 1, 13, 9, 10)), source(at(2027, 1, 20, 9, 10)))

        val changes = reconcile(existing, emptyList(), scope.copy(selectedCalendarKeys = emptySet(), readCalendarKeys = emptySet()))

        assertEquals(listOf(existing[1].id), changes.deleteIds)
        // The class that took place is neither cancelled nor confirmed.
        assertTrue(changes.updates.isEmpty())
        assertTrue(changes.inserts.isEmpty())
    }

    @Test
    fun aTimeZoneChangeUpdatesLocalDatesAndTimesOnTheNextSync() {
        // 21:30 in New York is 02:30 the next day in London.
        val start = at(2027, 1, 20, 21, 30)
        val existing = stored(source(start))
        val london = java.time.ZoneId.of("Europe/London")

        val changes = SessionReconciler.reconcile(existing, listOf(source(start)), scope, now, london)

        val moved = changes.updates.single()
        assertEquals("2027-01-21", moved.date)
        assertEquals("02:30", moved.startTime)
        assertEquals("03:25", moved.endTime)
        // Same moment, same class: nothing cancelled, the alarm time is unchanged.
        assertEquals(start, moved.startMillis)
        assertFalse(moved.cancelled)
        assertEquals(existing.single().importedAtMillis, moved.importedAtMillis)
        assertEquals(0, changes.cancelledCount)
        // Syncing again in the new zone changes nothing.
        assertTrue(SessionReconciler.reconcile(apply(existing, changes), listOf(source(start)), scope, now, london).isEmpty)
    }

    @Test
    fun aTimeZoneChangeKeepsAnEndedClassConfirmed() {
        val start = at(2027, 1, 13, 9, 10)
        val existing = stored(source(start))

        val changes = SessionReconciler.reconcile(existing, listOf(source(start)), scope, now, java.time.ZoneId.of("Asia/Tokyo"))

        val moved = changes.updates.single()
        assertEquals("23:10", moved.startTime)
        assertEquals(existing.single().confirmedAtMillis, moved.confirmedAtMillis)
    }
}
