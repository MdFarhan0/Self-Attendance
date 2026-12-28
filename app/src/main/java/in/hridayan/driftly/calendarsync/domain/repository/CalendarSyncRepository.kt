package `in`.hridayan.driftly.calendarsync.domain.repository

import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import `in`.hridayan.driftly.calendarsync.domain.SeriesMapping
import `in`.hridayan.driftly.calendarsync.domain.SessionChanges
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarSyncStatus
import kotlinx.coroutines.flow.Flow

/** Stored series links, imported class sessions and sync status. */
interface CalendarSyncRepository {
    fun observeMappings(): Flow<Map<String, SeriesMapping>>
    suspend fun getMappingsOnce(): Map<String, SeriesMapping>

    /** Saves a link and moves or removes the series' future sessions to match it. */
    suspend fun saveMapping(mapping: SeriesMapping, nowMillis: Long)

    /** Removes a link and the series' future sessions. */
    suspend fun removeMapping(seriesKey: String, nowMillis: Long)

    suspend fun getSessionsOnce(): List<CalendarSessionEntity>

    // "Active" imported classes: integration on, series still linked to that subject, and
    // calendar still selected. None while calendar integration is off.

    /** Active imported classes on dates in [fromDate]..[toDate]. */
    suspend fun getActiveSessionsBetweenDates(fromDate: String, toDate: String): List<CalendarSessionEntity>

    /** Active imported classes of one subject, by start. */
    fun observeActiveSessionsForSubject(subjectId: Int): Flow<List<CalendarSessionEntity>>

    /** Active imported classes on [dates]. */
    fun observeActiveSessionsOnDates(dates: List<String>): Flow<List<CalendarSessionEntity>>

    /** Active imported classes of one subject on [date]. */
    suspend fun getActiveSessionsForSubjectOnDate(subjectId: Int, date: String): List<CalendarSessionEntity>

    /** Active imported classes that start after [fromMillis] and by [toMillis], not cancelled. */
    suspend fun getActiveScheduledSessionsBetween(fromMillis: Long, toMillis: Long): List<CalendarSessionEntity>

    suspend fun applySessionChanges(changes: SessionChanges)

    /** Upcoming imported sessions: (scheduled, cancelled). */
    fun observeUpcomingCounts(nowMillis: Long): Flow<Pair<Int, Int>>

    /** Deletes imported sessions that haven't started yet; returns how many. */
    suspend fun removeFutureSessions(nowMillis: Long): Int

    fun observeSyncStatus(): Flow<CalendarSyncStatus>
    suspend fun saveSyncStatus(status: CalendarSyncStatus)
}
