package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.model.CalendarReadResult
import `in`.hridayan.driftly.calendarsync.domain.model.SyncFailure
import `in`.hridayan.driftly.calendarsync.domain.repository.CalendarSyncRepository
import `in`.hridayan.driftly.calendarsync.domain.repository.DeviceCalendarRepository
import `in`.hridayan.driftly.core.domain.repository.SubjectRepository
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import `in`.hridayan.driftly.settings.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

sealed interface CalendarSyncResult {
    data class Success(val changes: SessionChanges) : CalendarSyncResult
    data class Failed(val reason: SyncFailure) : CalendarSyncResult
}

/**
 * Imports dated class sessions from linked calendar event series. Read-only towards the
 * calendar. Stored sessions change only after a complete, successful read; any failure leaves
 * them exactly as they were.
 *
 * Syncs and link changes are serialized, so a sync never applies results computed from links
 * that changed while it was reading.
 */
@Singleton
class CalendarSyncEngine @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val calendarRepository: DeviceCalendarRepository,
    private val seriesReader: CalendarSeriesReader,
    private val syncRepository: CalendarSyncRepository,
    private val subjectRepository: SubjectRepository
) {
    private val lock = Mutex()

    suspend fun sync(
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): CalendarSyncResult = lock.withLock {
        val result = runSync(nowMillis, zone)
        // With the integration off nothing was attempted; keep the last real outcome.
        if (result == CalendarSyncResult.Failed(SyncFailure.NOT_ENABLED)) return@withLock result
        val previous = syncRepository.observeSyncStatus().first()
        syncRepository.saveSyncStatus(
            when (result) {
                is CalendarSyncResult.Success ->
                    previous.copy(lastSuccessMillis = nowMillis, lastAttemptMillis = nowMillis, lastFailure = null)
                is CalendarSyncResult.Failed ->
                    previous.copy(lastAttemptMillis = nowMillis, lastFailure = result.reason)
            }
        )
        result
    }

    suspend fun saveMapping(mapping: SeriesMapping) = lock.withLock {
        syncRepository.saveMapping(mapping, System.currentTimeMillis())
    }

    suspend fun removeMapping(seriesKey: String) = lock.withLock {
        syncRepository.removeMapping(seriesKey, System.currentTimeMillis())
    }

    suspend fun removeFutureSessions(): Int = lock.withLock {
        syncRepository.removeFutureSessions(System.currentTimeMillis())
    }

    private suspend fun runSync(nowMillis: Long, zone: ZoneId): CalendarSyncResult {
        if (!settingsRepository.getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED).first()) {
            return CalendarSyncResult.Failed(SyncFailure.NOT_ENABLED)
        }
        if (!calendarRepository.hasReadPermission()) {
            return CalendarSyncResult.Failed(SyncFailure.PERMISSION_MISSING)
        }

        val calendars = when (val result = calendarRepository.getCalendars()) {
            is CalendarReadResult.Success -> result.data
            CalendarReadResult.PermissionMissing -> return CalendarSyncResult.Failed(SyncFailure.PERMISSION_MISSING)
            CalendarReadResult.Unavailable -> return CalendarSyncResult.Failed(SyncFailure.CALENDAR_UNAVAILABLE)
        }

        val selected = CalendarSelection.decode(
            settingsRepository.getString(SettingsKeys.CALENDAR_SELECTED_CALENDARS).first()
        )
        val ids = CalendarSelection.resolveSyncableIds(calendars, selected)
        val semester = SemesterRanges.decode(
            settingsRepository.getString(SettingsKeys.CALENDAR_SEMESTER_RANGE).first()
        )
        val window = semester?.let { SemesterRanges.window(it, zone) }
            ?: CalendarPreviewBuilder.upcomingWindow(nowMillis, zone).let {
                // Also re-read the settling period, so late cancellations are still seen.
                it.copy(startMillis = it.startMillis - SessionReconciler.SETTLE_MILLIS)
            }

        val loaded = when (val result = seriesReader.read(calendars, ids, window)) {
            is CalendarReadResult.Success -> result.data
            CalendarReadResult.PermissionMissing -> return CalendarSyncResult.Failed(SyncFailure.PERMISSION_MISSING)
            CalendarReadResult.Unavailable -> return CalendarSyncResult.Failed(SyncFailure.CALENDAR_UNAVAILABLE)
        }

        val mappings = syncRepository.getMappingsOnce()
        val subjectIds = subjectRepository.getAllSubjectsOnce().map { it.id }.toSet()
        val scope = SyncScope(
            windowStartMillis = window.startMillis,
            windowEndMillis = window.endMillis,
            selectedCalendarKeys = selected,
            readCalendarKeys = calendars.filter { it.id in ids }.map { it.stableKey }.toSet(),
            activeSeriesKeys = SessionReconciler.activeSeriesKeys(mappings, subjectIds),
            windowIsSemester = semester != null
        )

        val changes = SessionReconciler.reconcile(
            existing = syncRepository.getSessionsOnce(),
            desired = SessionReconciler.desiredSessions(loaded.series, mappings, subjectIds),
            scope = scope,
            nowMillis = nowMillis,
            zone = zone
        )
        syncRepository.applySessionChanges(changes)
        return CalendarSyncResult.Success(changes)
    }
}
