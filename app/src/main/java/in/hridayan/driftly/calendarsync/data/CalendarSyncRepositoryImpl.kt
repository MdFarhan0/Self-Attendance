package `in`.hridayan.driftly.calendarsync.data

import `in`.hridayan.driftly.calendarsync.data.local.CalendarSeriesLinkEntity
import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import `in`.hridayan.driftly.calendarsync.data.local.CalendarSyncDao
import `in`.hridayan.driftly.calendarsync.domain.SeriesMapping
import `in`.hridayan.driftly.calendarsync.domain.SeriesMappings
import `in`.hridayan.driftly.calendarsync.domain.SessionChanges
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarSyncStatus
import `in`.hridayan.driftly.calendarsync.domain.repository.CalendarSyncRepository
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import `in`.hridayan.driftly.settings.domain.repository.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import `in`.hridayan.driftly.calendarsync.domain.CalendarSelection
import `in`.hridayan.driftly.calendarsync.domain.EventSeriesGrouper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CalendarSyncRepositoryImpl @Inject constructor(
    private val dao: CalendarSyncDao,
    private val settingsRepository: SettingsRepository
) : CalendarSyncRepository {

    private val json = Json { ignoreUnknownKeys = true }
    private val legacyMutex = Mutex()
    @Volatile
    private var legacyCopied = false

    /**
     * Links used to be stored as a setting by an earlier development build. Copies them into
     * the database once (never overwriting a link already there), then clears the setting.
     */
    private suspend fun copyLegacyMappings() {
        if (legacyCopied) return
        legacyMutex.withLock {
            if (legacyCopied) return
            val stored = settingsRepository.getString(SettingsKeys.CALENDAR_SERIES_MAPPINGS).first()
            if (stored.isNotBlank()) {
                val legacy = SeriesMappings.decode(stored).values.map(CalendarSeriesLinkEntity::from)
                if (legacy.isNotEmpty()) dao.insertLinksIfAbsent(legacy)
                settingsRepository.setString(SettingsKeys.CALENDAR_SERIES_MAPPINGS, "")
            }
            legacyCopied = true
        }
    }

    override fun observeMappings(): Flow<Map<String, SeriesMapping>> = flow {
        copyLegacyMappings()
        emitAll(dao.observeLinks().map { links -> links.associate { it.seriesKey to it.toDomain() } })
    }

    override suspend fun getMappingsOnce(): Map<String, SeriesMapping> {
        copyLegacyMappings()
        return dao.getLinksOnce().associate { it.seriesKey to it.toDomain() }
    }

    override suspend fun saveMapping(mapping: SeriesMapping, nowMillis: Long) {
        copyLegacyMappings()
        dao.saveLink(CalendarSeriesLinkEntity.from(mapping), nowMillis)
    }

    override suspend fun removeMapping(seriesKey: String, nowMillis: Long) {
        copyLegacyMappings()
        dao.removeLink(seriesKey, nowMillis)
    }

    override suspend fun getSessionsOnce(): List<CalendarSessionEntity> = dao.getAllSessionsOnce()

    private val integrationEnabled get() =
        settingsRepository.getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED)

    private val selectedCalendars =
        settingsRepository.getString(SettingsKeys.CALENDAR_SELECTED_CALENDARS).map(CalendarSelection::decode)

    /** Keeps classes of selected calendars (the DAO already requires a current link). */
    private fun List<CalendarSessionEntity>.inCalendars(selected: Set<String>) =
        filter { EventSeriesGrouper.calendarPart(it.seriesKey) in selected }

    private suspend fun active(read: suspend () -> List<CalendarSessionEntity>): List<CalendarSessionEntity> =
        if (integrationEnabled.first()) read().inCalendars(selectedCalendars.first()) else emptyList()

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun activeFlow(read: () -> Flow<List<CalendarSessionEntity>>): Flow<List<CalendarSessionEntity>> =
        integrationEnabled.flatMapLatest { enabled ->
            if (!enabled) flowOf(emptyList())
            else combine(read(), selectedCalendars) { sessions, selected -> sessions.inCalendars(selected) }
        }

    override suspend fun getActiveSessionsBetweenDates(fromDate: String, toDate: String) =
        active { dao.getLinkedSessionsBetweenDates(fromDate, toDate) }

    override fun observeActiveSessionsForSubject(subjectId: Int) =
        activeFlow { dao.observeLinkedSessionsForSubject(subjectId) }

    override fun observeActiveSessionsOnDates(dates: List<String>) =
        activeFlow { dao.observeLinkedSessionsOnDates(dates) }

    override suspend fun getActiveSessionsForSubjectOnDate(subjectId: Int, date: String) =
        active { dao.getLinkedSessionsForSubjectOnDate(subjectId, date) }

    override suspend fun getActiveScheduledSessionsBetween(fromMillis: Long, toMillis: Long) =
        active { dao.getLinkedScheduledSessionsBetween(fromMillis, toMillis) }

    override suspend fun applySessionChanges(changes: SessionChanges) {
        if (changes.isEmpty) return
        dao.applySessionChanges(changes.inserts, changes.updates, changes.deleteIds)
    }

    override fun observeUpcomingCounts(nowMillis: Long): Flow<Pair<Int, Int>> = combine(
        dao.observeUpcomingCount(nowMillis),
        dao.observeUpcomingCancelledCount(nowMillis)
    ) { scheduled, cancelled -> scheduled to cancelled }

    override suspend fun removeFutureSessions(nowMillis: Long): Int = dao.deleteFutureSessions(nowMillis)

    override fun observeSyncStatus(): Flow<CalendarSyncStatus> =
        settingsRepository.getString(SettingsKeys.CALENDAR_SYNC_STATUS).map { stored ->
            if (stored.isBlank()) CalendarSyncStatus()
            else runCatching { json.decodeFromString(CalendarSyncStatus.serializer(), stored) }
                .getOrDefault(CalendarSyncStatus())
        }

    override suspend fun saveSyncStatus(status: CalendarSyncStatus) {
        settingsRepository.setString(
            SettingsKeys.CALENDAR_SYNC_STATUS,
            json.encodeToString(CalendarSyncStatus.serializer(), status)
        )
    }
}
