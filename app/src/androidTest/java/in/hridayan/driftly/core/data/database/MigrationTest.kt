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
import org.junit.Assert.assertTrue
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

    private fun createVersion11(alsoUpgradeTo12: Boolean = false, alsoUpgradeTo13: Boolean = false) {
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

            if (alsoUpgradeTo12) {
                // Version 12 as created by MIGRATION_11_12, with its identity hash, plus fake data.
                it.execSQL("CREATE TABLE IF NOT EXISTS `calendar_series_links` (`seriesKey` TEXT NOT NULL, `title` TEXT NOT NULL, `subjectId` INTEGER, `excluded` INTEGER NOT NULL, PRIMARY KEY(`seriesKey`))")
                it.execSQL("CREATE TABLE IF NOT EXISTS `calendar_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `seriesKey` TEXT NOT NULL, `occurrenceKey` TEXT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `location` TEXT, `startMillis` INTEGER NOT NULL, `endMillis` INTEGER NOT NULL, `date` TEXT NOT NULL, `startTime` TEXT NOT NULL, `endTime` TEXT NOT NULL, `cancelled` INTEGER NOT NULL)")
                it.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_calendar_sessions_seriesKey_occurrenceKey` ON `calendar_sessions` (`seriesKey`, `occurrenceKey`)")
                it.execSQL("CREATE INDEX IF NOT EXISTS `index_calendar_sessions_date` ON `calendar_sessions` (`date`)")
                it.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '0e9913f3e634fc9971ccb28251fa2ff0')")
                it.execSQL("INSERT INTO calendar_series_links VALUES ('cal\u001Euid:fake', 'FAKE 101', 1, 0)")
                it.execSQL("INSERT INTO calendar_sessions (seriesKey, occurrenceKey, subjectId, title, location, startMillis, endMillis, date, startTime, endTime, cancelled) VALUES ('cal\u001Euid:fake', 't:1', 1, 'FAKE 101', NULL, 1, 2, '2027-01-11', '09:10', '10:05', 1)")
                it.version = 12
            }

            if (alsoUpgradeTo13) {
                // Version 13 as created by MIGRATION_12_13, with its identity hash.
                it.execSQL("ALTER TABLE `calendar_sessions` ADD COLUMN `importedAtMillis` INTEGER NOT NULL DEFAULT 0")
                it.execSQL("UPDATE `calendar_sessions` SET `importedAtMillis` = 1234")
                it.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '248d0a654d61170c4126331868514d07')")
                it.version = 13
            }
        }
    }

    @Test
    fun migrate11To14KeepsDataAndAddsCalendarTables() = runBlocking {
        createVersion11()

        val db = Room.databaseBuilder(context, SubjectDatabase::class.java, dbName)
            .addMigrations(MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14)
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

    @Test
    fun migrate12To14KeepsImportedClassesAndStampsThemAsImportedNow() = runBlocking {
        createVersion11(alsoUpgradeTo12 = true)
        val before = System.currentTimeMillis()

        val db = Room.databaseBuilder(context, SubjectDatabase::class.java, dbName)
            .addMigrations(MIGRATION_12_13, MIGRATION_13_14)
            .build()
        try {
            val session = db.calendarSyncDao().getAllSessionsOnce().single()
            assertEquals("t:1", session.occurrenceKey)
            assertEquals(true, session.cancelled)
            // SQLite's clock has 1-second resolution.
            assertTrue(session.importedAtMillis >= before - 1_000)
            assertEquals(0L, session.confirmedAtMillis)
            assertEquals(1, db.calendarSyncDao().getLinksOnce().single().subjectId)
            assertEquals("Fake Subject", db.subjectDao().getAllSubjectsOnce().single().subject)
        } finally {
            db.close()
        }
    }

    @Test
    fun migrate13To14KeepsImportedClassesUnconfirmed() = runBlocking {
        createVersion11(alsoUpgradeTo12 = true, alsoUpgradeTo13 = true)

        val db = Room.databaseBuilder(context, SubjectDatabase::class.java, dbName)
            .addMigrations(MIGRATION_13_14)
            .build()
        try {
            val session = db.calendarSyncDao().getAllSessionsOnce().single()
            assertEquals("t:1", session.occurrenceKey)
            assertEquals(1234L, session.importedAtMillis)
            assertEquals(0L, session.confirmedAtMillis)
            assertEquals("Fake Subject", db.subjectDao().getAllSubjectsOnce().single().subject)
        } finally {
            db.close()
        }
    }
}
