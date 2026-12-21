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

    /** Imported classes on dates in [fromDate]..[toDate]; none while calendar integration is off. */
    suspend fun getActiveSessionsBetweenDates(fromDate: String, toDate: String): List<CalendarSessionEntity>

    /** All imported classes of one subject, by start; none while calendar integration is off. */
    fun observeActiveSessionsForSubject(subjectId: Int): Flow<List<CalendarSessionEntity>>

    /** Imported classes on [dates]; none while calendar integration is off. */
    fun observeActiveSessionsOnDates(dates: List<String>): Flow<List<CalendarSessionEntity>>
    suspend fun applySessionChanges(changes: SessionChanges)

    /** Upcoming imported sessions: (scheduled, cancelled). */
    fun observeUpcomingCounts(nowMillis: Long): Flow<Pair<Int, Int>>

    /** Deletes imported sessions that haven't started yet; returns how many. */
    suspend fun removeFutureSessions(nowMillis: Long): Int

    fun observeSyncStatus(): Flow<CalendarSyncStatus>
    suspend fun saveSyncStatus(status: CalendarSyncStatus)
}
