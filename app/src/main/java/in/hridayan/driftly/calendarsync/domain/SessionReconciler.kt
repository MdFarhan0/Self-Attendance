package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventInstance
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A class session the calendar currently says should exist. */
data class SessionSource(
    val seriesKey: String,
    val occurrenceKey: String,
    val subjectId: Int,
    val title: String,
    val location: String?,
    val startMillis: Long,
    val endMillis: Long
) {
    val key: Pair<String, String> get() = seriesKey to occurrenceKey
}

/** What a complete calendar read covered. Sessions outside it are never cancelled. */
data class SyncScope(
    val windowStartMillis: Long,
    val windowEndMillis: Long,
    /** Calendars the user has selected (stable keys). */
    val selectedCalendarKeys: Set<String>,
    /** Selected calendars that were present and completely read in this sync. */
    val readCalendarKeys: Set<String>,
    /** Series currently linked to a subject that exists. */
    val activeSeriesKeys: Set<String>,
    /**
     * The window is the user's semester, so classes outside it are no longer wanted (not merely
     * unread): future ones are removed. False for the default upcoming window.
     */
    val windowIsSemester: Boolean = false
)

data class SessionChanges(
    val inserts: List<CalendarSessionEntity>,
    val updates: List<CalendarSessionEntity>,
    val deleteIds: List<Long>,
    val cancelledCount: Int,
    /** Updates that only record a confirmation; not a change the user needs to hear about. */
    val confirmedOnlyCount: Int = 0
) {
    val addedCount: Int get() = inserts.size
    val changedCount: Int get() = updates.size - cancelledCount - confirmedOnlyCount
    val removedCount: Int get() = deleteIds.size
    val isEmpty: Boolean get() = inserts.isEmpty() && updates.isEmpty() && deleteIds.isEmpty()
}

/**
 * Pure reconciliation of stored calendar sessions with a complete calendar read.
 *
 * Rules:
 * - Sessions that ended more than [SETTLE_MILLIS] ago are settled: never changed or removed.
 * - A new occurrence of a linked series is added, past or future.
 * - An unsettled session whose occurrence changed (moved, renamed, relinked) is updated in
 *   place; one that reappears after being cancelled is restored. Recently ended classes stay
 *   unsettled so a late cancellation is still recorded.
 * - An unsettled session missing from the read is marked cancelled, but only if its calendar
 *   was read and it starts inside the read window.
 * - The first time such a complete read sees a session after it ended (held or cancelled), it
 *   is marked confirmed; automatic attendance marking only uses confirmed sessions.
 * - Future sessions (not yet started) of calendars the user deselected, of series no longer
 *   linked to an existing subject, or outside the semester the user set, are removed. Started
 *   sessions are kept as history.
 * Applying the result and reconciling again with the same read yields no changes.
 */
object SessionReconciler {

    /** How long after a class ends the calendar can still change or cancel it. */
    const val SETTLE_MILLIS = 7L * 24 * 60 * 60 * 1000

    private val DATE = DateTimeFormatter.ISO_LOCAL_DATE
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * Occurrence keys for a series: the originally scheduled start, so a moved occurrence keeps
     * its key. A lone one-off event with a stable identity uses a fixed key, so moving it is an
     * update too.
     */
    fun occurrenceKeys(series: EventSeries): List<Pair<CalendarEventInstance, String>> {
        val oneOffs = series.occurrences.count { it.originalInstanceTimeMillis == null && !it.isRecurring }
        val singleKey = series.identitySource != SeriesIdentitySource.TITLE && oneOffs == 1
        return series.occurrences.map { occurrence ->
            occurrence to when {
                occurrence.originalInstanceTimeMillis != null -> "t:${occurrence.originalInstanceTimeMillis}"
                !occurrence.isRecurring && singleKey -> "single"
                else -> "t:${occurrence.beginMillis}"
            }
        }
    }

    /** Sessions for every occurrence of a series linked to an existing subject. */
    fun desiredSessions(
        series: List<EventSeries>,
        mappings: Map<String, SeriesMapping>,
        existingSubjectIds: Set<Int>
    ): List<SessionSource> = series.flatMap { s ->
        val mapping = mappings[s.key]
        val subjectId = mapping?.subjectId
        if (mapping == null || mapping.excluded || subjectId == null || subjectId !in existingSubjectIds) {
            emptyList()
        } else {
            occurrenceKeys(s).map { (occurrence, key) ->
                SessionSource(
                    seriesKey = s.key,
                    occurrenceKey = key,
                    subjectId = subjectId,
                    title = occurrence.title.trim(),
                    location = occurrence.location?.trim()?.takeIf { it.isNotEmpty() },
                    startMillis = occurrence.beginMillis,
                    endMillis = occurrence.endMillis
                )
            }
        }
    }.distinctBy { it.key }

    fun activeSeriesKeys(mappings: Map<String, SeriesMapping>, existingSubjectIds: Set<Int>): Set<String> =
        mappings.values
            .filter { !it.excluded && it.subjectId != null && it.subjectId in existingSubjectIds }
            .map { it.seriesKey }
            .toSet()

    fun reconcile(
        existing: List<CalendarSessionEntity>,
        desired: List<SessionSource>,
        scope: SyncScope,
        nowMillis: Long,
        zone: ZoneId
    ): SessionChanges {
        val desiredByKey = desired.associateBy { it.key }
        val existingKeys = existing.map { it.seriesKey to it.occurrenceKey }.toSet()

        val inserts = desired
            .filter { it.key !in existingKeys }
            .map { toEntity(it, zone, importedAtMillis = nowMillis) }
            // Already over: this complete read is what confirms it.
            .map { if (it.endMillis <= nowMillis) it.copy(confirmedAtMillis = nowMillis) else it }

        val updates = mutableListOf<CalendarSessionEntity>()
        val deleteIds = mutableListOf<Long>()
        var cancelled = 0
        var confirmedOnly = 0

        for (session in existing) {
            if (session.endMillis <= nowMillis - SETTLE_MILLIS) continue
            val started = session.startMillis <= nowMillis

            val calendarKey = EventSeriesGrouper.calendarPart(session.seriesKey)
            val source = desiredByKey[session.seriesKey to session.occurrenceKey]
            // The session's state according to this complete read; null if the read says nothing.
            val seen = when {
                calendarKey !in scope.selectedCalendarKeys -> {
                    if (!started) deleteIds += session.id
                    null
                }
                session.seriesKey !in scope.activeSeriesKeys -> {
                    if (!started) deleteIds += session.id
                    null
                }
                scope.windowIsSemester && !started &&
                    (session.startMillis < scope.windowStartMillis || session.startMillis >= scope.windowEndMillis) -> {
                    deleteIds += session.id
                    null
                }
                source != null -> merge(session, source, zone)
                calendarKey !in scope.readCalendarKeys -> null
                session.startMillis < scope.windowStartMillis -> null
                session.startMillis >= scope.windowEndMillis -> null
                else -> session.copy(cancelled = true)
            } ?: continue

            val next = if (seen.endMillis <= nowMillis && seen.confirmedAtMillis == 0L) {
                seen.copy(confirmedAtMillis = nowMillis)
            } else seen
            if (next == session) continue

            updates += next
            when {
                next.cancelled && !session.cancelled -> cancelled++
                next.copy(confirmedAtMillis = session.confirmedAtMillis) == session -> confirmedOnly++
            }
        }

        return SessionChanges(inserts, updates, deleteIds, cancelled, confirmedOnly)
    }

    private fun toEntity(source: SessionSource, zone: ZoneId, importedAtMillis: Long): CalendarSessionEntity {
        val start = Instant.ofEpochMilli(source.startMillis).atZone(zone)
        val end = Instant.ofEpochMilli(source.endMillis).atZone(zone)
        return CalendarSessionEntity(
            seriesKey = source.seriesKey,
            occurrenceKey = source.occurrenceKey,
            subjectId = source.subjectId,
            title = source.title,
            location = source.location,
            startMillis = source.startMillis,
            endMillis = source.endMillis,
            date = start.format(DATE),
            startTime = start.format(TIME),
            endTime = end.format(TIME),
            cancelled = false,
            importedAtMillis = importedAtMillis
        )
    }

    private fun merge(session: CalendarSessionEntity, source: SessionSource, zone: ZoneId) =
        toEntity(source, zone, session.importedAtMillis)
            .copy(id = session.id, confirmedAtMillis = session.confirmedAtMillis)
}
