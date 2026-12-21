package `in`.hridayan.driftly.calendarsync.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CalendarSyncDao {

    // --- Series links ---

    @Query("SELECT * FROM calendar_series_links")
    fun observeLinks(): Flow<List<CalendarSeriesLinkEntity>>

    @Query("SELECT * FROM calendar_series_links")
    suspend fun getLinksOnce(): List<CalendarSeriesLinkEntity>

    @Upsert
    suspend fun upsertLink(link: CalendarSeriesLinkEntity)

    /** Used once to copy links saved by an earlier build; never overwrites a newer link. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLinksIfAbsent(links: List<CalendarSeriesLinkEntity>)

    @Query("DELETE FROM calendar_series_links WHERE seriesKey = :seriesKey")
    suspend fun deleteLink(seriesKey: String)

    @Query("DELETE FROM calendar_series_links")
    suspend fun deleteAllLinks()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllLinks(links: List<CalendarSeriesLinkEntity>)

    // --- Sessions ---

    @Query("SELECT * FROM calendar_sessions")
    suspend fun getAllSessionsOnce(): List<CalendarSessionEntity>

    @Query("SELECT * FROM calendar_sessions WHERE id = :id")
    suspend fun getSessionById(id: Long): CalendarSessionEntity?

    @Query("SELECT * FROM calendar_sessions WHERE subjectId = :subjectId AND date = :date")
    suspend fun getSessionsForSubjectOnDate(subjectId: Int, date: String): List<CalendarSessionEntity>

    @Query("SELECT * FROM calendar_sessions WHERE startMillis > :fromMillis AND startMillis <= :toMillis AND cancelled = 0")
    suspend fun getScheduledSessionsBetween(fromMillis: Long, toMillis: Long): List<CalendarSessionEntity>

    @Query("SELECT * FROM calendar_sessions WHERE subjectId = :subjectId ORDER BY startMillis")
    fun observeSessionsForSubject(subjectId: Int): Flow<List<CalendarSessionEntity>>

    @Query("SELECT * FROM calendar_sessions WHERE date IN (:dates)")
    fun observeSessionsOnDates(dates: List<String>): Flow<List<CalendarSessionEntity>>

    @Query("SELECT * FROM calendar_sessions WHERE date >= :fromDate AND date <= :toDate")
    suspend fun getSessionsBetweenDates(fromDate: String, toDate: String): List<CalendarSessionEntity>

    @Query("SELECT COUNT(*) FROM calendar_sessions WHERE startMillis > :nowMillis AND cancelled = 0")
    fun observeUpcomingCount(nowMillis: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM calendar_sessions WHERE startMillis > :nowMillis AND cancelled = 1")
    fun observeUpcomingCancelledCount(nowMillis: Long): Flow<Int>

    @Insert
    suspend fun insertSessions(sessions: List<CalendarSessionEntity>)

    @Update
    suspend fun updateSessions(sessions: List<CalendarSessionEntity>)

    @Query("DELETE FROM calendar_sessions WHERE id IN (:ids)")
    suspend fun deleteSessionsByIds(ids: List<Long>)

    @Query("UPDATE calendar_sessions SET subjectId = :subjectId WHERE seriesKey = :seriesKey AND startMillis > :nowMillis")
    suspend fun reassignFutureSessions(seriesKey: String, subjectId: Int, nowMillis: Long)

    @Query("DELETE FROM calendar_sessions WHERE seriesKey = :seriesKey AND startMillis > :nowMillis")
    suspend fun deleteFutureSessionsOfSeries(seriesKey: String, nowMillis: Long)

    @Query("DELETE FROM calendar_sessions WHERE startMillis > :nowMillis")
    suspend fun deleteFutureSessions(nowMillis: Long): Int

    @Query("DELETE FROM calendar_sessions")
    suspend fun deleteAllSessions()

    /** Applies one sync's changes atomically. */
    @Transaction
    suspend fun applySessionChanges(
        inserts: List<CalendarSessionEntity>,
        updates: List<CalendarSessionEntity>,
        deleteIds: List<Long>
    ) {
        deleteIds.chunked(MAX_SQL_ARGS).forEach { deleteSessionsByIds(it) }
        if (updates.isNotEmpty()) updateSessions(updates)
        if (inserts.isNotEmpty()) insertSessions(inserts)
    }

    /** Saves a link and moves or removes the series' future sessions to match it. */
    @Transaction
    suspend fun saveLink(link: CalendarSeriesLinkEntity, nowMillis: Long) {
        upsertLink(link)
        val subjectId = link.subjectId
        if (subjectId != null && !link.excluded) {
            reassignFutureSessions(link.seriesKey, subjectId, nowMillis)
        } else {
            deleteFutureSessionsOfSeries(link.seriesKey, nowMillis)
        }
    }

    /** Removes a link and the series' future sessions. Past sessions are kept. */
    @Transaction
    suspend fun removeLink(seriesKey: String, nowMillis: Long) {
        deleteLink(seriesKey)
        deleteFutureSessionsOfSeries(seriesKey, nowMillis)
    }

    companion object {
        private const val MAX_SQL_ARGS = 500
    }
}
