package `in`.hridayan.driftly.calendarsync.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import `in`.hridayan.driftly.calendarsync.domain.CalendarPreviewBuilder
import `in`.hridayan.driftly.calendarsync.domain.CalendarSeriesReader
import `in`.hridayan.driftly.calendarsync.domain.CalendarSyncEngine
import `in`.hridayan.driftly.calendarsync.domain.CalendarSyncResult
import `in`.hridayan.driftly.calendarsync.domain.LoadedEvents
import `in`.hridayan.driftly.calendarsync.domain.CalendarSelection
import `in`.hridayan.driftly.calendarsync.domain.EventSeries
import `in`.hridayan.driftly.calendarsync.domain.EventSeriesGrouper
import `in`.hridayan.driftly.calendarsync.domain.SemesterRange
import `in`.hridayan.driftly.calendarsync.domain.SemesterRanges
import `in`.hridayan.driftly.calendarsync.domain.SeriesIdentitySource
import `in`.hridayan.driftly.calendarsync.domain.SeriesMapping
import `in`.hridayan.driftly.calendarsync.domain.SeriesMappingState
import `in`.hridayan.driftly.calendarsync.domain.SeriesMappings
import `in`.hridayan.driftly.calendarsync.domain.SubjectRef
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarReadResult
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarSyncStatus
import `in`.hridayan.driftly.calendarsync.domain.model.SyncFailure
import `in`.hridayan.driftly.calendarsync.domain.repository.CalendarSyncRepository
import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar
import `in`.hridayan.driftly.calendarsync.domain.repository.DeviceCalendarRepository
import `in`.hridayan.driftly.calendarsync.work.CalendarSyncCoordinator
import `in`.hridayan.driftly.core.data.model.SubjectEntity
import `in`.hridayan.driftly.core.domain.repository.SubjectRepository
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import `in`.hridayan.driftly.settings.domain.repository.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flatMapLatest
import java.time.ZoneId
import javax.inject.Inject

sealed interface LoadState<out T> {
    data object Idle : LoadState<Nothing>
    data object Loading : LoadState<Nothing>
    data class Loaded<T>(val value: T) : LoadState<T>
    data object Failed : LoadState<Nothing>
}

data class CalendarPermissionState(
    val isGranted: Boolean = false,
    /** The user denied the runtime request during this visit to the screen. */
    val wasDenied: Boolean = false
)

/** Events read for the current window, before mappings are applied. */
data class SeriesItem(
    val series: EventSeries,
    val mapping: SeriesMappingState,
    val calendarColor: Int?
)

data class SeriesOverview(
    val items: List<SeriesItem>,
    val hiddenAllDayCount: Int,
    val unmappedCount: Int,
    /** Some series could only be identified by title (provider exposed no stable ids). */
    val usesTitleIdentity: Boolean
)

data class CalendarIntegrationUiState(
    val isEnabled: Boolean = false,
    val permission: CalendarPermissionState = CalendarPermissionState(),
    val calendars: LoadState<List<DeviceCalendar>> = LoadState.Idle,
    val selectedKeys: Set<String> = emptySet(),
    val missingSelectedCount: Int = 0,
    val semester: SemesterRange? = null,
    val defaultWindowDays: Long = CalendarPreviewBuilder.DEFAULT_WINDOW_DAYS,
    val series: LoadState<SeriesOverview> = LoadState.Idle,
    val subjects: List<SubjectRef> = emptyList(),
    /** A reload is in progress; the previous results stay visible meanwhile. */
    val isRefreshing: Boolean = false,
    /** The last reload failed; the results shown are from the last successful read. */
    val refreshFailed: Boolean = false
)

private data class RefreshStatus(val isRefreshing: Boolean = false, val failed: Boolean = false)

data class CalendarSyncUiState(
    val isSyncing: Boolean = false,
    val status: CalendarSyncStatus = CalendarSyncStatus(),
    val upcomingCount: Int = 0,
    val upcomingCancelledCount: Int = 0
) {
    val hasImported: Boolean get() = upcomingCount + upcomingCancelledCount > 0
}

/** One-shot results of user actions, shown as a short message. */
sealed interface CalendarSyncMessage {
    data class Synced(val added: Int, val changed: Int, val cancelled: Int, val removed: Int) : CalendarSyncMessage
    data class SyncFailed(val reason: SyncFailure) : CalendarSyncMessage
    data class Removed(val count: Int) : CalendarSyncMessage
}

sealed interface CreateSubjectResult {
    data object Created : CreateSubjectResult
    data object EmptyName : CreateSubjectResult
    data class AlreadyExists(val existing: SubjectRef) : CreateSubjectResult
}

/**
 * Calendar integration settings: opt-in, permission, calendar selection, semester range and
 * event-series-to-subject mapping. Reads calendars only; the only data it writes are its own
 * settings, links and imported class sessions, and, when the user confirms, a new subject.
 */
@HiltViewModel
class CalendarIntegrationViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val calendarRepository: DeviceCalendarRepository,
    private val subjectRepository: SubjectRepository,
    private val seriesReader: CalendarSeriesReader,
    private val syncEngine: CalendarSyncEngine,
    private val coordinator: CalendarSyncCoordinator,
    syncRepository: CalendarSyncRepository
) : ViewModel() {

    private val isEnabled = settingsRepository.getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED)
    private val selectedKeys = settingsRepository.getString(SettingsKeys.CALENDAR_SELECTED_CALENDARS)
        .map { CalendarSelection.decode(it) }
    private val semester = settingsRepository.getString(SettingsKeys.CALENDAR_SEMESTER_RANGE)
        .map { SemesterRanges.decode(it) }
    private val mappings = syncRepository.observeMappings()
    private val subjects: Flow<List<SubjectRef>> = subjectRepository.getAllSubjects()
        .map { list -> list.map { SubjectRef(it.id, it.subject, it.subjectCode) } }

    private val permission =
        MutableStateFlow(CalendarPermissionState(isGranted = calendarRepository.hasReadPermission()))
    private val calendars = MutableStateFlow<LoadState<List<DeviceCalendar>>>(LoadState.Idle)
    private val events = MutableStateFlow<LoadState<LoadedEvents>>(LoadState.Idle)
    private val refreshStatus = MutableStateFlow(RefreshStatus())

    private var loadJob: Job? = null

    private val isSyncing = MutableStateFlow(false)
    private val countsRefresh = MutableStateFlow(0)

    private val _messages = MutableStateFlow<CalendarSyncMessage?>(null)
    val messages: StateFlow<CalendarSyncMessage?> = _messages

    /** Counts are "from now", so they're re-queried after each sync or removal. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val upcomingCounts = countsRefresh.flatMapLatest {
        syncRepository.observeUpcomingCounts(System.currentTimeMillis())
    }

    val syncState: StateFlow<CalendarSyncUiState> = combine(
        isSyncing, syncRepository.observeSyncStatus(), upcomingCounts
    ) { syncing, status, (upcoming, cancelled) ->
        CalendarSyncUiState(syncing, status, upcoming, cancelled)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarSyncUiState())

    private data class Settings(
        val enabled: Boolean,
        val selected: Set<String>,
        val semester: SemesterRange?,
        val mappings: Map<String, SeriesMapping>
    )

    private val settings = combine(isEnabled, selectedKeys, semester, mappings, ::Settings)

    private val loadStates = combine(calendars, events, refreshStatus, ::Triple)

    val uiState: StateFlow<CalendarIntegrationUiState> = combine(
        settings, permission, loadStates, subjects
    ) { s, permissionState, (calendarState, eventState, status), subjectList ->
        val loadedCalendars = (calendarState as? LoadState.Loaded)?.value

        CalendarIntegrationUiState(
            isEnabled = s.enabled,
            permission = permissionState,
            calendars = calendarState,
            selectedKeys = s.selected,
            missingSelectedCount = loadedCalendars
                ?.let { CalendarSelection.missingKeys(it, s.selected).size } ?: 0,
            semester = s.semester,
            series = when (eventState) {
                is LoadState.Loaded -> LoadState.Loaded(
                    overview(eventState.value, s.mappings, subjectList, loadedCalendars.orEmpty())
                )
                LoadState.Idle -> LoadState.Idle
                LoadState.Loading -> LoadState.Loading
                LoadState.Failed -> LoadState.Failed
            },
            subjects = subjectList,
            isRefreshing = status.isRefreshing,
            refreshFailed = status.failed
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarIntegrationUiState())

    /** Re-checks permission (it can be revoked at any time) and reloads calendars and events. */
    fun refresh() {
        permission.value = permission.value.copy(isGranted = calendarRepository.hasReadPermission())

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (!isEnabled.first() || !permission.value.isGranted) {
                calendars.value = LoadState.Idle
                events.value = LoadState.Idle
                refreshStatus.value = RefreshStatus()
                return@launch
            }

            // Keep showing the last results while reloading, so the page doesn't collapse.
            refreshStatus.value = RefreshStatus(isRefreshing = true)
            if (calendars.value !is LoadState.Loaded) calendars.value = LoadState.Loading

            when (val result = calendarRepository.getCalendars()) {
                is CalendarReadResult.Success -> {
                    calendars.value = LoadState.Loaded(result.data)
                    loadEvents(result.data, selectedKeys.first(), semester.first())
                }

                CalendarReadResult.PermissionMissing -> onPermissionLost()
                CalendarReadResult.Unavailable -> onReadFailed(calendars)
            }
        }
    }

    /** Disabling keeps the selection, semester and mappings so re-enabling restores them. */
    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED, enabled)
            refresh()
            // Starts or stops background sync and reminders; a fresh sync when turned on.
            if (enabled) coordinator.requestSync() else coordinator.syncAndRefresh()
        }
    }

    fun onPermissionResult(granted: Boolean) {
        permission.value = CalendarPermissionState(isGranted = granted, wasDenied = !granted)
        if (granted) setEnabled(true)
    }

    fun toggleCalendar(calendar: DeviceCalendar) {
        viewModelScope.launch {
            val current = selectedKeys.first()
            val updated =
                if (calendar.stableKey in current) current - calendar.stableKey
                else current + calendar.stableKey

            settingsRepository.setString(
                SettingsKeys.CALENDAR_SELECTED_CALENDARS,
                CalendarSelection.encode(updated)
            )
            reloadEvents(selected = updated)
            coordinator.requestSync()
        }
    }

    /** Ignores invalid ranges (end before start, or longer than [SemesterRanges.MAX_DAYS]). */
    fun setSemester(range: SemesterRange?) {
        if (range != null && !SemesterRanges.isValid(range)) return
        viewModelScope.launch {
            settingsRepository.setString(SettingsKeys.CALENDAR_SEMESTER_RANGE, SemesterRanges.encode(range))
            reloadEvents(range = range)
            coordinator.requestSync()
        }
    }

    fun mapSeries(series: EventSeries, subjectId: Int) {
        viewModelScope.launch {
            syncEngine.saveMapping(SeriesMapping(series.key, series.title, subjectId = subjectId))
            coordinator.refreshReminders()
            countsRefresh.value++
            // Import the series' classes now, so the next one gets a reminder and is imported
            // before it ends (classes imported after they end are never auto-marked).
            coordinator.requestSync()
        }
    }

    fun excludeSeries(series: EventSeries) {
        viewModelScope.launch {
            syncEngine.saveMapping(SeriesMapping(series.key, series.title, excluded = true))
            coordinator.refreshReminders()
            countsRefresh.value++
        }
    }

    fun clearSeriesMapping(series: EventSeries) {
        viewModelScope.launch {
            syncEngine.removeMapping(series.key)
            coordinator.refreshReminders()
            countsRefresh.value++
        }
    }

    /** Imports classes from linked series. Stored classes change only after a complete read. */
    fun syncNow() {
        if (isSyncing.value) return
        viewModelScope.launch {
            isSyncing.value = true
            try {
                _messages.value = when (val result = coordinator.syncAndRefresh()) {
                    is CalendarSyncResult.Success -> CalendarSyncMessage.Synced(
                        added = result.changes.addedCount,
                        changed = result.changes.changedCount,
                        cancelled = result.changes.cancelledCount,
                        removed = result.changes.removedCount
                    )
                    is CalendarSyncResult.Failed -> {
                        if (result.reason == SyncFailure.PERMISSION_MISSING) onPermissionLost()
                        CalendarSyncMessage.SyncFailed(result.reason)
                    }
                }
            } finally {
                isSyncing.value = false
                countsRefresh.value++
            }
        }
    }

    /** Removes imported classes that haven't started yet. Everything else is kept. */
    fun removeImportedClasses() {
        viewModelScope.launch {
            val removed = syncEngine.removeFutureSessions()
            coordinator.refreshReminders()
            countsRefresh.value++
            _messages.value = CalendarSyncMessage.Removed(removed)
        }
    }

    fun onMessageShown() {
        _messages.value = null
    }

    /** Creates a subject named [name] (after the user confirmed it) and maps [series] to it. */
    fun createSubjectAndMap(
        series: EventSeries,
        name: String,
        onResult: (CreateSubjectResult) -> Unit
    ) {
        val trimmed = name.trim().replace(Regex("\\s+"), " ")
        if (trimmed.isEmpty()) {
            onResult(CreateSubjectResult.EmptyName)
            return
        }

        viewModelScope.launch {
            val existing = subjectRepository.getAllSubjectsOnce()
                .firstOrNull { it.subject.trim().equals(trimmed, ignoreCase = true) }
            if (existing != null) {
                onResult(
                    CreateSubjectResult.AlreadyExists(
                        SubjectRef(existing.id, existing.subject, existing.subjectCode)
                    )
                )
                return@launch
            }

            subjectRepository.insertSubject(SubjectEntity(subject = trimmed))
            val created = subjectRepository.getAllSubjectsOnce()
                .filter { it.subject == trimmed }
                .maxByOrNull { it.id }
                ?: return@launch

            syncEngine.saveMapping(SeriesMapping(series.key, series.title, subjectId = created.id))
            coordinator.refreshReminders()
            coordinator.requestSync()
            onResult(CreateSubjectResult.Created)
        }
    }

    private suspend fun reloadEvents(
        selected: Set<String>? = null,
        range: SemesterRange? = null
    ) {
        val loaded = (calendars.value as? LoadState.Loaded)?.value ?: return
        val selectedNow = selected ?: selectedKeys.first()
        val rangeNow = range ?: semester.first()
        loadJob?.cancel()
        loadJob = viewModelScope.launch { loadEvents(loaded, selectedNow, rangeNow) }
    }

    private suspend fun loadEvents(
        allCalendars: List<DeviceCalendar>,
        keys: Set<String>,
        range: SemesterRange?
    ) {
        val ids = CalendarSelection.resolveIds(allCalendars, keys)
        if (ids.isEmpty()) {
            events.value = LoadState.Idle
            refreshStatus.value = RefreshStatus()
            return
        }

        refreshStatus.value = RefreshStatus(isRefreshing = true)
        if (events.value !is LoadState.Loaded) events.value = LoadState.Loading
        val zone = ZoneId.systemDefault()
        val window = range?.let { SemesterRanges.window(it, zone) }
            ?: CalendarPreviewBuilder.upcomingWindow(System.currentTimeMillis(), zone)

        when (val result = seriesReader.read(allCalendars, ids, window)) {
            is CalendarReadResult.Success -> {
                refreshStatus.value = RefreshStatus()
                events.value = LoadState.Loaded(result.data)
            }
            CalendarReadResult.PermissionMissing -> onPermissionLost()
            CalendarReadResult.Unavailable -> onReadFailed(events)
        }
    }

    private fun overview(
        loaded: LoadedEvents,
        mappings: Map<String, SeriesMapping>,
        subjects: List<SubjectRef>,
        calendars: List<DeviceCalendar>
    ): SeriesOverview {
        val colors = calendars.associate { it.id to it.color }
        val now = System.currentTimeMillis()

        val items = loaded.series
            .map { SeriesItem(it, SeriesMappings.resolve(it, mappings, subjects), colors[it.calendarId]) }
            .sortedWith(
                compareBy<SeriesItem> {
                    when (it.mapping) {
                        is SeriesMappingState.Unmapped -> 0
                        is SeriesMappingState.Mapped -> 1
                        SeriesMappingState.Excluded -> 2
                    }
                }.thenBy { it.series.nextOccurrence(now)?.beginMillis ?: Long.MAX_VALUE }
                    .thenBy { EventSeriesGrouper.normalizeTitle(it.series.title) }
            )

        return SeriesOverview(
            items = items,
            hiddenAllDayCount = loaded.hiddenAllDayCount,
            unmappedCount = items.count { it.mapping is SeriesMappingState.Unmapped },
            usesTitleIdentity = loaded.series.any { it.identitySource == SeriesIdentitySource.TITLE }
        )
    }

    /** Permission was revoked: show that state, but keep the stored opt-in and choices. */
    private fun onPermissionLost() {
        permission.value = permission.value.copy(isGranted = false)
        calendars.value = LoadState.Idle
        events.value = LoadState.Idle
        refreshStatus.value = RefreshStatus()
    }

    /**
     * A read failed. Previously loaded results are kept (and flagged as stale) rather than
     * replaced, since a failed read says nothing about what is actually in the calendar.
     */
    private fun <T> onReadFailed(state: MutableStateFlow<LoadState<T>>) {
        if (state.value is LoadState.Loaded) {
            refreshStatus.value = RefreshStatus(failed = true)
        } else {
            state.value = LoadState.Failed
            refreshStatus.value = RefreshStatus()
        }
    }
}
