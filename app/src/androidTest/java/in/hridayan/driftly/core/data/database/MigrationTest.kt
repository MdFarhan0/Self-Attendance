package `in`.hridayan.driftly.core.data.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.hridayan.driftly.calendarsync.data.local.CalendarSeriesLinkEntity
import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Upgrades a version-11 database, created exactly as the current release creates it, to
 * version 12. Opening it without a destructive fallback makes Room fail the test if the
 * migrated schema doesn't match the entities. Uses its own database file; the app's data is
 * never touched.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val dbName = "migration-test.db"
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    private fun createVersion11() {
        val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(dbName), null)
        db.use {
            // Schema and identity hash of version 11, from Room's generated code.
            it.execSQL("CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subject` TEXT NOT NULL, `subjectCode` TEXT, `targetPercentage` REAL NOT NULL, `histogramLabel` TEXT, `isTargetSet` INTEGER NOT NULL, `savedYear` INTEGER, `savedMonth` INTEGER, `orderIndex` INTEGER NOT NULL, `attendedCount` INTEGER NOT NULL, `missedCount` INTEGER NOT NULL)")
            it.execSQL("CREATE TABLE IF NOT EXISTS `attendance` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `date` TEXT NOT NULL, `status` TEXT NOT NULL, `note` TEXT)")
            it.execSQL("CREATE TABLE IF NOT EXISTS `class_schedules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `dayOfWeek` INTEGER NOT NULL, `startTime` TEXT NOT NULL, `endTime` TEXT NOT NULL, `location` TEXT, `isEnabled` INTEGER NOT NULL)")
            it.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            it.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '43b0ca8cdbda13cd03b8be0f7d3eaab4')")

            // Fake data.
            it.execSQL("INSERT INTO subjects (id, subject, subjectCode, targetPercentage, isTargetSet, orderIndex, attendedCount, missedCount) VALUES (1, 'Fake Subject', 'FAKE 101', 80.0, 1, 0, 4, 1)")
            it.execSQL("INSERT INTO attendance (subjectId, date, status, note) VALUES (1, '2026-12-01', 'PRESENT', 'fake note')")
            it.execSQL("INSERT INTO class_schedules (subjectId, dayOfWeek, startTime, endTime, location, isEnabled) VALUES (1, 1, '09:10', '10:05', 'Room 1', 1)")
            it.version = 11
        }
    }

    @Test
    fun migrate11To12KeepsDataAndAddsCalendarTables() = runBlocking {
        createVersion11()

        val db = Room.databaseBuilder(context, SubjectDatabase::class.java, dbName)
            .addMigrations(MIGRATION_11_12)
            .build()
        try {
            val subject = db.subjectDao().getAllSubjectsOnce().single()
            assertEquals("Fake Subject", subject.subject)
            assertEquals(80.0f, subject.targetPercentage)
            assertEquals(4, subject.attendedCount)
            assertEquals("fake note", db.attendanceDao().getAllAttendancesOnce().single().note)
            assertEquals("Room 1", db.classScheduleDao().getAllSchedulesOnce().single().location)

            val dao = db.calendarSyncDao()
            dao.upsertLink(CalendarSeriesLinkEntity("cal\u001Euid:fake", "FAKE 101", subjectId = 1))
            dao.insertSessions(
                listOf(
                    CalendarSessionEntity(
                        seriesKey = "cal\u001Euid:fake", occurrenceKey = "t:1", subjectId = 1,
                        title = "FAKE 101", startMillis = 1, endMillis = 2,
                        date = "2027-01-11", startTime = "09:10", endTime = "10:05"
                    )
                )
            )
            assertEquals(1, dao.getLinksOnce().size)
            assertEquals(1, dao.getAllSessionsOnce().size)
        } finally {
            db.close()
        }
    }
}
