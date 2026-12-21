package `in`.hridayan.driftly.calendarsync.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import `in`.hridayan.driftly.calendarsync.domain.CalendarPreview
import `in`.hridayan.driftly.calendarsync.domain.CalendarPreviewBuilder
import `in`.hridayan.driftly.calendarsync.domain.CalendarSelection
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarReadResult
import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar
import `in`.hridayan.driftly.calendarsync.domain.repository.DeviceCalendarRepository
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import `in`.hridayan.driftly.settings.domain.repository.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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

data class CalendarIntegrationUiState(
    val isEnabled: Boolean = false,
    val permission: CalendarPermissionState = CalendarPermissionState(),
    val calendars: LoadState<List<DeviceCalendar>> = LoadState.Idle,
    val selectedKeys: Set<String> = emptySet(),
    val missingSelectedCount: Int = 0,
    val preview: LoadState<CalendarPreview> = LoadState.Idle,
    val previewWindowDays: Long = CalendarPreviewBuilder.DEFAULT_WINDOW_DAYS
)

/**
 * Phase 1 of calendar integration: opt-in, permission, calendar selection and a read-only
 * preview. Nothing here writes to the timetable, attendance, or any calendar.
 */
@HiltViewModel
class CalendarIntegrationViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val calendarRepository: DeviceCalendarRepository
) : ViewModel() {

    private val isEnabled = settingsRepository.getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED)
    private val selectedKeys = settingsRepository.getString(SettingsKeys.CALENDAR_SELECTED_CALENDARS)
        .map { CalendarSelection.decode(it) }

    private val permission =
        MutableStateFlow(CalendarPermissionState(isGranted = calendarRepository.hasReadPermission()))
    private val calendars = MutableStateFlow<LoadState<List<DeviceCalendar>>>(LoadState.Idle)
    private val preview = MutableStateFlow<LoadState<CalendarPreview>>(LoadState.Idle)

    private var loadJob: Job? = null

    val uiState: StateFlow<CalendarIntegrationUiState> = combine(
        isEnabled, selectedKeys, permission, calendars, preview
    ) { enabled, keys, permissionState, calendarState, previewState ->
        val missing = (calendarState as? LoadState.Loaded)
            ?.let { CalendarSelection.missingKeys(it.value, keys).size }
            ?: 0

        CalendarIntegrationUiState(
            isEnabled = enabled,
            permission = permissionState,
            calendars = calendarState,
            selectedKeys = keys,
            missingSelectedCount = missing,
            preview = previewState
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarIntegrationUiState())

    /** Re-checks permission (it can be revoked at any time) and reloads calendars and preview. */
    fun refresh() {
        permission.value = permission.value.copy(isGranted = calendarRepository.hasReadPermission())

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (!isEnabled.first() || !permission.value.isGranted) {
                calendars.value = LoadState.Idle
                preview.value = LoadState.Idle
                return@launch
            }

            calendars.value = LoadState.Loading
            when (val result = calendarRepository.getCalendars()) {
                is CalendarReadResult.Success -> {
                    calendars.value = LoadState.Loaded(result.data)
                    loadPreview(result.data, selectedKeys.first())
                }

                CalendarReadResult.PermissionMissing -> onPermissionLost()
                CalendarReadResult.Unavailable -> calendars.value = LoadState.Failed
            }
        }
    }

    /** Disabling keeps the calendar selection so re-enabling restores the previous setup. */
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

            val loaded = (calendars.value as? LoadState.Loaded)?.value ?: return@launch
            loadJob?.cancel()
            loadJob = viewModelScope.launch { loadPreview(loaded, updated) }
        }
    }

    private suspend fun loadPreview(allCalendars: List<DeviceCalendar>, keys: Set<String>) {
        val ids = CalendarSelection.resolveIds(allCalendars, keys)
        if (ids.isEmpty()) {
            preview.value = LoadState.Idle
            return
        }

        preview.value = LoadState.Loading
        val window = CalendarPreviewBuilder.upcomingWindow(
            nowMillis = System.currentTimeMillis(),
            zone = ZoneId.systemDefault()
        )

        when (val result = calendarRepository.getInstances(ids, window.startMillis, window.endMillis)) {
            is CalendarReadResult.Success ->
                preview.value = LoadState.Loaded(CalendarPreviewBuilder.build(result.data))

            CalendarReadResult.PermissionMissing -> onPermissionLost()
            CalendarReadResult.Unavailable -> preview.value = LoadState.Failed
        }
    }

    /** Permission was revoked: show that state, but keep the stored opt-in and selection. */
    private fun onPermissionLost() {
        permission.value = permission.value.copy(isGranted = false)
        calendars.value = LoadState.Idle
        preview.value = LoadState.Idle
    }
}
