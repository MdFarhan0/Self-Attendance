package `in`.hridayan.driftly.settings.data.local.repository

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.driftly.core.data.database.SubjectDatabase
import `in`.hridayan.driftly.core.domain.repository.AttendanceRepository
import `in`.hridayan.driftly.core.domain.repository.SubjectRepository
import `in`.hridayan.driftly.core.domain.repository.ClassScheduleRepository
import `in`.hridayan.driftly.core.utils.EncryptionHelper
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import kotlinx.coroutines.flow.first
import `in`.hridayan.driftly.settings.domain.model.BackupData
import `in`.hridayan.driftly.settings.domain.model.BackupOption
import `in`.hridayan.driftly.settings.domain.repository.BackupAndRestoreRepository
import `in`.hridayan.driftly.settings.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.format.DateTimeFormatter
import javax.inject.Inject

private val CALENDAR_SETUP_STRINGS = listOf(
    SettingsKeys.CALENDAR_SELECTED_CALENDARS,
    SettingsKeys.CALENDAR_SEMESTER_RANGE
)

class BackupAndRestoreRepositoryImpl @Inject constructor(
    private val json: Json,
    private val attendanceRepository: AttendanceRepository,
    private val subjectRepository: SubjectRepository,
    private val classScheduleRepository: ClassScheduleRepository,
    private val settingsRepository: SettingsRepository,
    private val database: SubjectDatabase,
    @param:ApplicationContext private val context: Context
) : BackupAndRestoreRepository {

    override suspend fun backupDataToFile(uri: Uri, option: BackupOption): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val backupData = getBackupData(option)
                val jsonData = json.encodeToString(BackupData.serializer(), backupData)
                val encryptedBytes = EncryptionHelper.encrypt(jsonData.toByteArray())

                context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                    outputStream.write(encryptedBytes)
                }

                settingsRepository.setString(SettingsKeys.LAST_BACKUP_TIME, backupData.backupTime)

                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

    override suspend fun restoreDataFromFile(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val inputStream =
                context.contentResolver.openInputStream(uri) ?: return@withContext false
            val encryptedBytes = inputStream.readBytes()
            val decryptedBytes = EncryptionHelper.decrypt(encryptedBytes)
            val jsonString = decryptedBytes.toString(Charsets.UTF_8)
            val restoredData = json.decodeFromString(BackupData.serializer(), jsonString)

            saveRestoredData(restoredData)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private suspend fun getBackupData(option: BackupOption): BackupData {
        val settings =
            if (option == BackupOption.SETTINGS_ONLY || option == BackupOption.SETTINGS_AND_DATABASE)
                getSettingsMap() else null

        val attendance =
            if (option == BackupOption.DATABASE_ONLY || option == BackupOption.SETTINGS_AND_DATABASE)
                attendanceRepository.getAllAttendancesOnce() else null

        val subjects =
            if (option == BackupOption.DATABASE_ONLY || option == BackupOption.SETTINGS_AND_DATABASE)
                subjectRepository.getAllSubjectsOnce() else null

        val classSchedules =
            if (option == BackupOption.DATABASE_ONLY || option == BackupOption.SETTINGS_AND_DATABASE)
                classScheduleRepository.getAllSchedulesOnce() else null

        val calendarLinks =
            if (option == BackupOption.DATABASE_ONLY || option == BackupOption.SETTINGS_AND_DATABASE)
                database.calendarSyncDao().getLinksOnce() else null

        val formatter = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm")

        val backupTime = java.time.LocalDateTime.now().format(formatter)

        return BackupData(
            settings, attendance, subjects, classSchedules, backupTime,
            calendarLinks = calendarLinks
        )
    }

    override suspend fun getBackupTimeFromFile(uri: Uri): String? = withContext(Dispatchers.IO) {
        return@withContext try {
            val inputStream =
                context.contentResolver.openInputStream(uri) ?: return@withContext null
            val encryptedBytes = inputStream.readBytes()
            val decryptedBytes = EncryptionHelper.decrypt(encryptedBytes)
            val jsonString = decryptedBytes.toString(Charsets.UTF_8)
            val data = json.decodeFromString(BackupData.serializer(), jsonString)
            data.backupTime
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private suspend fun getSettingsMap(): Map<String, String?> {
        val prefs = settingsRepository.getCurrentSettings()
        return prefs.mapValues { it.value?.toString() }
    }

    private suspend fun saveRestoredData(data: BackupData) {
        database.withTransaction {
            data.attendance?.let {
                attendanceRepository.deleteAllAttendances()
                attendanceRepository.insertAllAttendances(it)
            }
            data.subjects?.let {
                subjectRepository.deleteAllSubjects()
                subjectRepository.insertAllSubjects(it)
            }
            data.classSchedules?.let {
                classScheduleRepository.deleteAllSchedules()
                classScheduleRepository.insertAllSchedules(it)
            }
            data.calendarLinks?.let {
                database.calendarSyncDao().deleteAllLinks()
                database.calendarSyncDao().insertAllLinks(it)
            }
            // A backup from before calendar links were backed up: the current links point at
            // subject ids that the restored subjects may reuse for other subjects, so drop them.
            if (data.subjects != null && data.calendarLinks == null) {
                database.calendarSyncDao().deleteAllLinks()
            }
            // Imported calendar classes aren't backed up; they may point at replaced subjects,
            // so clear them and let the next sync rebuild them from the restored links.
            if (data.subjects != null) database.calendarSyncDao().deleteAllSessions()
        }
        data.settings?.let { restoreSettings(it) }
    }

    private suspend fun restoreSettings(settings: Map<String, String?>) {
        // This phone's calendar setup stays as it is: calendars depend on the accounts on the
        // phone, and turning the integration on needs the phone's permission.
        val calendarEnabled = settingsRepository.getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED).first()
        val calendarSetup = CALENDAR_SETUP_STRINGS.associateWith { settingsRepository.getString(it).first() }

        settingsRepository.resetAndRestoreDefaults()

        settingsRepository.setBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED, calendarEnabled)
        calendarSetup.forEach { (key, value) -> settingsRepository.setString(key, value) }

        settings.forEach { (key, value) ->
            if (key == SettingsKeys.SAVED_VERSION_CODE.name) return@forEach
            if (key == SettingsKeys.CALENDAR_INTEGRATION_ENABLED.name) return@forEach

            val settingKey = SettingsKeys.entries.find { it.name == key } ?: return@forEach

            value?.let {
                when (settingKey.default) {
                    is Boolean -> settingsRepository.setBoolean(
                        settingKey,
                        it.toBooleanStrictOrNull() ?: return@forEach
                    )

                    is Int -> settingsRepository.setInt(
                        settingKey,
                        it.toIntOrNull() ?: return@forEach
                    )

                    is Float -> settingsRepository.setFloat(
                        settingKey,
                        it.toFloatOrNull() ?: return@forEach
                    )
                }
            }
        }
    }
}