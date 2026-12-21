package `in`.hridayan.driftly.core.utils

import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import `in`.hridayan.driftly.calendarsync.domain.ManualClass
import `in`.hridayan.driftly.calendarsync.domain.ScheduleResolver
import `in`.hridayan.driftly.calendarsync.domain.repository.CalendarSyncRepository
import `in`.hridayan.driftly.core.data.model.AttendanceEntity
import `in`.hridayan.driftly.core.data.model.ClassScheduleEntity
import `in`.hridayan.driftly.core.domain.model.AttendanceStatus
import `in`.hridayan.driftly.core.domain.repository.AttendanceRepository
import `in`.hridayan.driftly.core.domain.repository.ClassScheduleRepository
import `in`.hridayan.driftly.core.domain.repository.SubjectRepository
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import `in`.hridayan.driftly.settings.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first
import java.time.LocalDate

private const val AUTO_MARK_DAYS_BACK = 30

suspend fun runAutoHandleUnmarkedDays(
    settingsRepository: SettingsRepository,
    subjectRepository: SubjectRepository,
    attendanceRepository: AttendanceRepository,
    classScheduleRepository: ClassScheduleRepository,
    calendarSyncRepository: CalendarSyncRepository? = null
) {
    val isEnabled = settingsRepository.getBoolean(SettingsKeys.AUTO_HANDLE_UNMARKED_DAYS).first()
    if (!isEnabled) return

    val behavior = settingsRepository.getInt(SettingsKeys.AUTO_HANDLE_UNMARKED_DAYS_BEHAVIOR).first()
    if (behavior == 2) return // Do Nothing

    val status = when (behavior) {
        0 -> AttendanceStatus.PRESENT // Mark all subjects as Attended
        1 -> AttendanceStatus.ABSENT  // Mark all subjects as Absent
        else -> return
    }

    val subjects = subjectRepository.getAllSubjectsOnce()
    if (subjects.isEmpty()) return

    val today = LocalDate.now()
    // Imported calendar classes; empty when calendar integration is off.
    val sessions = calendarSyncRepository?.getActiveSessionsBetweenDates(
        today.minusDays(AUTO_MARK_DAYS_BACK.toLong()).toString(),
        today.minusDays(1).toString()
    ).orEmpty()

    val attendanceToInsert = planAutoMarks(
        today = today,
        status = status,
        subjectIds = subjects.map { it.id }.toSet(),
        schedules = classScheduleRepository.getAllSchedulesOnce(),
        existing = attendanceRepository.getAllAttendancesOnce().map { it.subjectId to it.date }.toSet(),
        sessions = sessions,
        lastSuccessfulSyncMillis = calendarSyncRepository?.observeSyncStatus()?.first()?.lastSuccessMillis
    )

    if (attendanceToInsert.isNotEmpty()) {
        attendanceRepository.insertAllAttendances(attendanceToInsert)
    }
}

/**
 * Which records to add for the past [daysBack] days, one per subject per day with no record.
 *
 * Without imported calendar classes this matches the original behaviour: every subject with
 * an enabled timetable entry that day gets [status]. With them, the day's classes come from
 * [ScheduleResolver] (imported classes replace or cancel overlapping manual ones), and:
 * - An imported class is used only once a successful sync happened after it ended, so a late
 *   cancellation is seen first; until then that subject's day is left for a later run.
 * - An imported class only produces a mark if it was imported before it ended, so linking a
 *   series never backfills marks for its past classes. (It still overrides manual classes.)
 * - A subject whose classes that day were all cancelled in the calendar is marked Cancelled.
 */
fun planAutoMarks(
    today: LocalDate,
    status: AttendanceStatus,
    subjectIds: Set<Int>,
    schedules: List<ClassScheduleEntity>,
    existing: Set<Pair<Int, String>>,
    sessions: List<CalendarSessionEntity>,
    lastSuccessfulSyncMillis: Long?,
    daysBack: Int = AUTO_MARK_DAYS_BACK
): List<AttendanceEntity> {
    val sessionsBySubjectAndDate = sessions.groupBy { it.subjectId to it.date }
    val records = mutableListOf<AttendanceEntity>()

    for (i in 1..daysBack) {
        val date = today.minusDays(i.toLong())
        val dateString = date.toString()
        val dayOfWeek = date.dayOfWeek.value // 1 = Monday, ..., 7 = Sunday

        for (subjectId in subjectIds) {
            if ((subjectId to dateString) in existing) continue

            val manual = schedules
                .filter { it.isEnabled && it.dayOfWeek == dayOfWeek && it.subjectId == subjectId }
                .mapNotNull { schedule ->
                    val start = ScheduleResolver.parseTime(schedule.startTime) ?: return@mapNotNull null
                    val end = ScheduleResolver.parseTime(schedule.endTime) ?: return@mapNotNull null
                    ManualClass(subjectId, start, end, schedule.location, schedule.id)
                }
            val imported = sessionsBySubjectAndDate[subjectId to dateString].orEmpty()
            if (manual.isEmpty() && imported.isEmpty()) continue

            // Not yet confirmed by a sync after it ended: decide on a later run.
            if (imported.any { lastSuccessfulSyncMillis == null || lastSuccessfulSyncMillis <= it.endMillis }) continue

            val markable = imported.filter { it.importedAtMillis < it.endMillis }.map { it.id }.toSet()
            val held = ScheduleResolver.resolveDay(manual, imported)
                .filter { it.sessionId == null || it.sessionId in markable }

            val recordStatus = when {
                held.isNotEmpty() -> status
                imported.any { it.cancelled && it.id in markable } -> AttendanceStatus.CANCELLED
                else -> null
            } ?: continue

            records += AttendanceEntity(subjectId = subjectId, date = dateString, status = recordStatus)
        }
    }
    return records
}
