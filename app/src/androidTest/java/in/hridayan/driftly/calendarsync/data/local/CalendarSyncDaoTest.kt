package `in`.hridayan.driftly.calendarsync.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.hridayan.driftly.core.data.database.SubjectDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** In-memory database with fake calendar data; the app's real data is never touched. */
@RunWith(AndroidJUnit4::class)
class CalendarSyncDaoTest {

    private lateinit var db: SubjectDatabase
    private lateinit var dao: CalendarSyncDao

    private val linked = "cal\u001Euid:linked"
    private val unlinked = "cal\u001Euid:unlinked"
    private val excluded = "cal\u001Euid:excluded"
    private val relinked = "cal\u001Euid:relinked"

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            SubjectDatabase::class.java
        ).build()
        dao = db.calendarSyncDao()
    }

    @After
    fun tearDown() = db.close()

    private fun session(seriesKey: String, subjectId: Int, start: Long = 1_000) = CalendarSessionEntity(
        seriesKey = seriesKey, occurrenceKey = "t:$start", subjectId = subjectId, title = "FAKE 101",
        location = null, startMillis = start, endMillis = start + 100, date = "2027-01-11",
        startTime = "09:10", endTime = "10:05", cancelled = false
    )

    @Test
    fun onlySessionsOfSeriesStillLinkedToTheirSubjectAreLinked() = runBlocking {
        dao.upsertLink(CalendarSeriesLinkEntity(linked, "FAKE 101", subjectId = 1))
        dao.upsertLink(CalendarSeriesLinkEntity(excluded, "FAKE 102", excluded = true))
        dao.upsertLink(CalendarSeriesLinkEntity(relinked, "FAKE 103", subjectId = 2))
        // unlinked: no link at all. relinked: the session still has the old subject.
        dao.insertSessions(
            listOf(session(linked, 1), session(unlinked, 1), session(excluded, 1), session(relinked, 1))
        )

        val expected = listOf(linked)
        assertEquals(expected, dao.getLinkedSessionsBetweenDates("2027-01-01", "2027-01-31").map { it.seriesKey })
        assertEquals(expected, dao.getLinkedSessionsForSubjectOnDate(1, "2027-01-11").map { it.seriesKey })
        assertEquals(expected, dao.getLinkedScheduledSessionsBetween(0, 10_000).map { it.seriesKey })
        assertEquals(expected, dao.observeLinkedSessionsForSubject(1).first().map { it.seriesKey })
        assertEquals(expected, dao.observeLinkedSessionsOnDates(listOf("2027-01-11")).first().map { it.seriesKey })
        // History is kept, just not used.
        assertEquals(4, dao.getAllSessionsOnce().size)
    }
}
