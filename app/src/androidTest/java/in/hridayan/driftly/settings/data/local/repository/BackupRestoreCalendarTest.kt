package `in`.hridayan.driftly.settings.data.local.repository

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.hridayan.driftly.calendarsync.data.local.CalendarSeriesLinkEntity
import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import `in`.hridayan.driftly.core.data.database.SubjectDatabase
import `in`.hridayan.driftly.core.data.model.SubjectEntity
import `in`.hridayan.driftly.core.data.repository.AttendanceRepositoryImpl
import `in`.hridayan.driftly.core.data.repository.ClassScheduleRepositoryImpl
import `in`.hridayan.driftly.core.data.repository.SubjectRepositoryImpl
import `in`.hridayan.driftly.core.utils.EncryptionHelper
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import `in`.hridayan.driftly.settings.domain.model.BackupData
import `in`.hridayan.driftly.settings.domain.model.BackupOption
import `in`.hridayan.driftly.settings.domain.model.PreferenceGroup
import `in`.hridayan.driftly.settings.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Backup and restore with calendar links, on an in-memory database and fake settings with fake
 * data; the app's real database and settings are never touched.
 */
@RunWith(AndroidJUnit4::class)
class BackupRestoreCalendarTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val json = Json { prettyPrint = true; isLenient = true; ignoreUnknownKeys = true }
    private lateinit var db: SubjectDatabase
    private lateinit var settings: FakeSettings
    private lateinit var repository: BackupAndRestoreRepositoryImpl
    private lateinit var file: File
    private val uri: Uri get() = Uri.fromFile(file)

    private val series = "fakecal\u001Euid:fake-lecture"

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, SubjectDatabase::class.java).build()
        settings = FakeSettings()
        repository = BackupAndRestoreRepositoryImpl(
            json,
            AttendanceRepositoryImpl(db.attendanceDao()),
            SubjectRepositoryImpl(db.subjectDao()),
            ClassScheduleRepositoryImpl(db.classScheduleDao()),
            settings,
            db,
            context
        )
        file = File(context.cacheDir, "backup-restore-test.bin")
    }

    @After
    fun tearDown() {
        db.close()
        file.delete()
    }

    private suspend fun addSubjectWithLinkedClass(): Int {
        db.subjectDao().insertSubject(SubjectEntity(subject = "Fake Math"))
        val id = db.subjectDao().getAllSubjectsOnce().single().id
        val dao = db.calendarSyncDao()
        dao.upsertLink(CalendarSeriesLinkEntity(series, "FAKE 101", subjectId = id))
        dao.insertSessions(
            listOf(
                CalendarSessionEntity(
                    seriesKey = series, occurrenceKey = "t:1", subjectId = id, title = "FAKE 101",
                    startMillis = 1, endMillis = 2, date = "2027-01-11", startTime = "09:10", endTime = "10:05"
                )
            )
        )
        return id
    }

    @Test
    fun restoreBringsBackLinksAndKeepsThisPhonesCalendarSetup() = runBlocking {
        val subjectId = addSubjectWithLinkedClass()
        settings.setBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED, true)
        settings.setString(SettingsKeys.CALENDAR_SELECTED_CALENDARS, "[\"old-calendar\"]")
        settings.setString(SettingsKeys.CALENDAR_SEMESTER_RANGE, "2027-01-05/2027-05-30")
        settings.setString(SettingsKeys.CALENDAR_SYNC_STATUS, "{\"lastSuccessMillis\":5}")
        settings.setInt(SettingsKeys.DEFAULT_CLASS_DURATION, 90)
        assertTrue(repository.backupDataToFile(uri, BackupOption.SETTINGS_AND_DATABASE))

        // After the backup: the series is unlinked and the settings change.
        db.calendarSyncDao().deleteLink(series)
        settings.setInt(SettingsKeys.DEFAULT_CLASS_DURATION, 30)
        settings.setString(SettingsKeys.CALENDAR_SELECTED_CALENDARS, "[\"new-calendar\"]")

        assertTrue(repository.restoreDataFromFile(uri))

        // Database: the link is back; imported classes are cleared for the next sync to rebuild.
        assertEquals(subjectId, db.calendarSyncDao().getLinksOnce().single().subjectId)
        assertTrue(db.calendarSyncDao().getAllSessionsOnce().isEmpty())
        // Ordinary settings come from the backup...
        assertEquals(90, settings.getInt(SettingsKeys.DEFAULT_CLASS_DURATION).first())
        // ...but this phone's calendar setup and sync state stay as they were.
        assertEquals(true, settings.getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED).first())
        assertEquals("[\"new-calendar\"]", settings.getString(SettingsKeys.CALENDAR_SELECTED_CALENDARS).first())
        assertEquals("2027-01-05/2027-05-30", settings.getString(SettingsKeys.CALENDAR_SEMESTER_RANGE).first())
        assertEquals("{\"lastSuccessMillis\":5}", settings.getString(SettingsKeys.CALENDAR_SYNC_STATUS).first())
    }

    @Test
    fun restoringABackupMadeWithTheIntegrationOnDoesNotTurnItOn() = runBlocking {
        settings.setBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED, true)
        assertTrue(repository.backupDataToFile(uri, BackupOption.SETTINGS_ONLY))
        settings.setBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED, false)

        assertTrue(repository.restoreDataFromFile(uri))

        assertEquals(false, settings.getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED).first())
    }

    @Test
    fun restoringAnOlderBackupWithoutLinksClearsTheLinks() = runBlocking {
        addSubjectWithLinkedClass()
        // A backup from before calendar links were backed up, with another subject.
        val old = BackupData(
            subjects = listOf(SubjectEntity(id = 1, subject = "Fake Chemistry")),
            backupTime = "01-01-2027 10:00"
        )
        file.writeBytes(EncryptionHelper.encrypt(json.encodeToString(BackupData.serializer(), old).toByteArray()))

        assertTrue(repository.restoreDataFromFile(uri))

        assertEquals("Fake Chemistry", db.subjectDao().getAllSubjectsOnce().single().subject)
        assertTrue(db.calendarSyncDao().getLinksOnce().isEmpty())
        assertTrue(db.calendarSyncDao().getAllSessionsOnce().isEmpty())
    }
}

/**
 * In-memory settings. [resetAndRestoreDefaults] keeps the same keys as the app's
 * SettingsDataStore does.
 */
private class FakeSettings : SettingsRepository {
    private val preserved = listOf(
        SettingsKeys.LAST_BACKUP_TIME, SettingsKeys.SAVED_VERSION_CODE,
        SettingsKeys.CALENDAR_SERIES_MAPPINGS, SettingsKeys.CALENDAR_SYNC_STATUS,
        SettingsKeys.CALENDAR_SESSION_ALARM_IDS
    ).map { it.name }.toSet()
    private val values = MutableStateFlow(defaults())

    private fun defaults(): Map<String, Any?> = SettingsKeys.entries.associate { it.name to it.default }
    private fun set(key: SettingsKeys, value: Any?) { values.value = values.value + (key.name to value) }

    override fun getBoolean(key: SettingsKeys): Flow<Boolean> = values.map { it[key.name] as? Boolean ?: false }
    override suspend fun setBoolean(key: SettingsKeys, value: Boolean) = set(key, value)
    override suspend fun toggleSetting(key: SettingsKeys) = set(key, !getBoolean(key).first())
    override fun getInt(key: SettingsKeys): Flow<Int> = values.map { it[key.name] as? Int ?: 0 }
    override suspend fun setInt(key: SettingsKeys, value: Int) = set(key, value)
    override fun getFloat(key: SettingsKeys): Flow<Float> = values.map { it[key.name] as? Float ?: 0f }
    override suspend fun setFloat(key: SettingsKeys, value: Float) = set(key, value)
    override fun getString(key: SettingsKeys): Flow<String> = values.map { it[key.name] as? String ?: "" }
    override suspend fun setString(key: SettingsKeys, value: String) = set(key, value)
    override fun getLong(key: SettingsKeys): Flow<Long> = values.map { it[key.name] as? Long ?: 0L }
    override suspend fun setLong(key: SettingsKeys, value: Long) = set(key, value)

    override suspend fun getSettingsPageList(): List<PreferenceGroup> = emptyList()
    override suspend fun getLookAndFeelPageList(): List<PreferenceGroup> = emptyList()
    override suspend fun getAboutPageList(): List<PreferenceGroup> = emptyList()
    override suspend fun getDarkThemePageList(): List<PreferenceGroup> = emptyList()
    override suspend fun getBehaviorPageList(): List<PreferenceGroup> = emptyList()
    override suspend fun getBackupPageList(): List<PreferenceGroup> = emptyList()
    override suspend fun getNotificationsPageList(): List<PreferenceGroup> = emptyList()
    override suspend fun getFeaturesPageList(): List<PreferenceGroup> = emptyList()

    override fun getAllDefaultSettings(): Map<String, Any?> = defaults()
    override suspend fun getCurrentSettings(): Map<String, Any?> = values.value
    override suspend fun resetAndRestoreDefaults(): Boolean {
        values.value = defaults() + values.value.filterKeys { it in preserved }
        return true
    }
}
