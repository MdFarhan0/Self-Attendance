package `in`.hridayan.driftly.settings.domain.model

import `in`.hridayan.driftly.calendarsync.data.local.CalendarSeriesLinkEntity
import `in`.hridayan.driftly.core.data.model.AttendanceEntity
import `in`.hridayan.driftly.core.data.model.SubjectEntity
import `in`.hridayan.driftly.core.data.model.ClassScheduleEntity
import kotlinx.serialization.Serializable

@Serializable
data class BackupData(
    val settings: Map<String, String?>? = null,
    val attendance: List<AttendanceEntity>? = null,
    val subjects: List<SubjectEntity>? = null,
    val classSchedules: List<ClassScheduleEntity>? = null,
    val backupTime: String,
    // Optional so older backups (without it) still restore, and older app versions ignore it.
    val calendarLinks: List<CalendarSeriesLinkEntity>? = null
)
