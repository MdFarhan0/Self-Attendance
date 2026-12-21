package `in`.hridayan.driftly.calendarsync.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import `in`.hridayan.driftly.calendarsync.domain.CalendarPreviewBuilder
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
import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar
import `in`.hridayan.driftly.calendarsync.domain.repository.DeviceCalendarRepository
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
data class LoadedEvents(
    val series: List<EventSeries>,
    val hiddenAllDayCount: Int,
    val hiddenCancelledCount: Int
)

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

sealed interface CreateSubjectResult {
    data object Created : CreateSubjectResult
    data object EmptyName : CreateSubjectResult
    data class AlreadyExists(val existing: SubjectRef) : CreateSubjectResult
}

/**
 * Calendar integration settings: opt-in, permission, calendar selection, semester range and
 * event-series-to-subject mapping. Reads calendars only; the only data it writes are its own
 * settings and, when the user confirms, a new subject. Nothing is imported into the timetable.
 */
@HiltViewModel
class CalendarIntegrationViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val calendarRepository: DeviceCalendarRepository,
    private val subjectRepository: SubjectRepository
) : ViewModel() {

    private val isEnabled = settingsRepository.getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED)
    private val selectedKeys = settingsRepository.getString(SettingsKeys.CALENDAR_SELECTED_CALENDARS)
        .map { CalendarSelection.decode(it) }
    private val semester = settingsRepository.getString(SettingsKeys.CALENDAR_SEMESTER_RANGE)
        .map { SemesterRanges.decode(it) }
    private val mappings = settingsRepository.getString(SettingsKeys.CALENDAR_SERIES_MAPPINGS)
        .map { SeriesMappings.decode(it) }
    private val subjects: Flow<List<SubjectRef>> = subjectRepository.getAllSubjects()
        .map { list -> list.map { SubjectRef(it.id, it.subject, it.subjectCode) } }

    private val permission =
        MutableStateFlow(CalendarPermissionState(isGranted = calendarRepository.hasReadPermission()))
    private val calendars = MutableStateFlow<LoadState<List<DeviceCalendar>>>(LoadState.Idle)
    private val events = MutableStateFlow<LoadState<LoadedEvents>>(LoadState.Idle)
    private val refreshStatus = MutableStateFlow(RefreshStatus())

    private var loadJob: Job? = null
    private val mappingsMutex = Mutex()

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
        }
    }

    /** Ignores invalid ranges (end before start, or longer than [SemesterRanges.MAX_DAYS]). */
    fun setSemester(range: SemesterRange?) {
        if (range != null && !SemesterRanges.isValid(range)) return
        viewModelScope.launch {
            settingsRepository.setString(SettingsKeys.CALENDAR_SEMESTER_RANGE, SemesterRanges.encode(range))
            reloadEvents(range = range)
        }
    }

    fun mapSeries(series: EventSeries, subjectId: Int) =
        updateMappings { SeriesMappings.mapTo(it, series, subjectId) }

    fun excludeSeries(series: EventSeries) = updateMappings { SeriesMappings.exclude(it, series) }

    fun clearSeriesMapping(series: EventSeries) = updateMappings { SeriesMappings.clear(it, series) }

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

            mappingsMutex.withLock {
                saveMappings(SeriesMappings.mapTo(mappings.first(), series, created.id))
            }
            onResult(CreateSubjectResult.Created)
        }
    }

    private fun updateMappings(
        change: (Map<String, SeriesMapping>) -> Map<String, SeriesMapping>
    ) {
        viewModelScope.launch {
            mappingsMutex.withLock { saveMappings(change(mappings.first())) }
        }
    }

    private suspend fun saveMappings(updated: Map<String, SeriesMapping>) {
        settingsRepository.setString(
            SettingsKeys.CALENDAR_SERIES_MAPPINGS,
            SeriesMappings.encode(updated.values)
        )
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

        val instances = when (
            val result = calendarRepository.getInstances(ids, window.startMillis, window.endMillis)
        ) {
            is CalendarReadResult.Success -> result.data
            CalendarReadResult.PermissionMissing -> return onPermissionLost()
            CalendarReadResult.Unavailable -> return onReadFailed(events)
        }

        val filtered = CalendarPreviewBuilder.build(instances, maxItems = Int.MAX_VALUE)
        val eventIds = filtered.events.flatMap { listOfNotNull(it.eventId, it.originalEventId) }.toSet()

        // Without identities, series would be keyed by title and saved mappings could appear
        // lost; show an error instead so the user can retry.
        val identities = when (val result = calendarRepository.getEventIdentities(eventIds)) {
            is CalendarReadResult.Success -> result.data
            CalendarReadResult.PermissionMissing -> return onPermissionLost()
            CalendarReadResult.Unavailable -> return onReadFailed(events)
        }

        refreshStatus.value = RefreshStatus()
        events.value = LoadState.Loaded(
            LoadedEvents(
                series = EventSeriesGrouper.group(
                    instances = filtered.events,
                    identities = identities,
                    calendarKeys = allCalendars.associate { it.id to it.stableKey }
                ),
                hiddenAllDayCount = filtered.hiddenAllDayCount,
                hiddenCancelledCount = filtered.hiddenCancelledCount
            )
        )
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
