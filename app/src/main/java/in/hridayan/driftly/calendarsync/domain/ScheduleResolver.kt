package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** A manual weekly timetable entry on a given date. */
data class ManualClass(
    val subjectId: Int,
    val start: LocalTime,
    val end: LocalTime,
    val location: String?,
    val scheduleId: Int
)

/** A class that takes place on a given date, after combining manual and imported classes. */
data class ResolvedClass(
    val subjectId: Int,
    val start: LocalTime,
    val end: LocalTime,
    val location: String?,
    /** Null for a manual timetable entry. */
    val sessionId: Long?
)

/**
 * Combines the manual weekly timetable with imported calendar classes for one date:
 * - An imported class overlapping a manual class of the same subject replaces it.
 * - A cancelled imported class removes an overlapping manual class of the same subject.
 * - Otherwise manual classes are kept. A class merely missing from the calendar never counts
 *   as cancelled.
 * Callers pass no sessions when calendar integration is off, which leaves the manual
 * timetable unchanged.
 */
object ScheduleResolver {

    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    fun parseTime(value: String): LocalTime? = runCatching { LocalTime.parse(value, TIME) }.getOrNull()

    fun overlaps(aStart: LocalTime, aEnd: LocalTime, bStart: LocalTime, bEnd: LocalTime): Boolean =
        aStart < bEnd && bStart < aEnd

    /** Whether imported [sessions] (same subject and date) replace or cancel this manual class. */
    fun isManualOverridden(start: LocalTime, end: LocalTime, sessions: List<CalendarSessionEntity>): Boolean =
        sessions.any { session ->
            val sStart = parseTime(session.startTime) ?: return@any false
            val sEnd = parseTime(session.endTime) ?: return@any false
            overlaps(start, end, sStart, sEnd)
        }

    /** Classes taking place on one date. [sessions] must all be on that date. */
    fun resolveDay(manual: List<ManualClass>, sessions: List<CalendarSessionEntity>): List<ResolvedClass> {
        val sessionsBySubject = sessions.groupBy { it.subjectId }

        val keptManual = manual
            .filterNot { m -> isManualOverridden(m.start, m.end, sessionsBySubject[m.subjectId].orEmpty()) }
            .map { ResolvedClass(it.subjectId, it.start, it.end, it.location, sessionId = null) }

        val imported = sessions
            .filter { !it.cancelled }
            .mapNotNull { s ->
                val start = parseTime(s.startTime) ?: return@mapNotNull null
                val end = parseTime(s.endTime) ?: return@mapNotNull null
                ResolvedClass(s.subjectId, start, end, s.location, sessionId = s.id)
            }

        return (keptManual + imported).sortedWith(compareBy({ it.start }, { it.subjectId }))
    }

    /**
     * Whether a date has a class: [ClassDay.HELD] if any class takes place, [ClassDay.CANCELLED]
     * if its only classes were cancelled in the calendar, null if none was scheduled.
     */
    fun classDay(manual: List<ManualClass>, sessions: List<CalendarSessionEntity>): ClassDay? = when {
        resolveDay(manual, sessions).isNotEmpty() -> ClassDay.HELD
        sessions.any { it.cancelled } -> ClassDay.CANCELLED
        else -> null
    }
}

enum class ClassDay { HELD, CANCELLED }

/** Which imported classes should have a reminder scheduled now. */
object SessionAlarmPlanner {
    const val HORIZON_MILLIS = 7L * 24 * 60 * 60 * 1000

    fun plan(
        sessions: List<CalendarSessionEntity>,
        nowMillis: Long,
        existingSubjectIds: Set<Int>,
        horizonMillis: Long = HORIZON_MILLIS
    ): List<CalendarSessionEntity> = sessions
        .filter {
            !it.cancelled &&
                it.startMillis > nowMillis &&
                it.startMillis <= nowMillis + horizonMillis &&
                it.subjectId in existingSubjectIds
        }
        .sortedBy { it.startMillis }

    /** Notification ids for imported classes, kept clear of manual schedule ids. */
    fun notificationId(sessionId: Long): Int = 150_000_000 + (sessionId % 50_000_000).toInt()
}
