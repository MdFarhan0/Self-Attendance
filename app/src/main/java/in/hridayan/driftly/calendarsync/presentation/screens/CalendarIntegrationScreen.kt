@file:OptIn(ExperimentalMaterial3Api::class)

package `in`.hridayan.driftly.calendarsync.presentation.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import `in`.hridayan.driftly.R
import `in`.hridayan.driftly.calendarsync.domain.SeriesMappingState
import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar
import `in`.hridayan.driftly.calendarsync.presentation.components.CalendarSyncFormat
import `in`.hridayan.driftly.calendarsync.presentation.components.HintText
import `in`.hridayan.driftly.calendarsync.presentation.components.LoadingRow
import `in`.hridayan.driftly.calendarsync.presentation.components.MessageCard
import `in`.hridayan.driftly.calendarsync.presentation.components.SectionHeader
import `in`.hridayan.driftly.calendarsync.presentation.components.SemesterRangeDialog
import `in`.hridayan.driftly.calendarsync.presentation.components.RemoveImportedDialog
import `in`.hridayan.driftly.calendarsync.presentation.components.SeriesMappingSheet
import `in`.hridayan.driftly.calendarsync.presentation.components.syncSection
import `in`.hridayan.driftly.calendarsync.presentation.components.text
import `in`.hridayan.driftly.calendarsync.presentation.components.toComposeColor
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.CalendarIntegrationUiState
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.CalendarIntegrationViewModel
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.LoadState
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.SeriesItem
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.SeriesOverview
import `in`.hridayan.driftly.core.common.LocalWeakHaptic
import `in`.hridayan.driftly.core.presentation.components.card.PillShapedCard
import `in`.hridayan.driftly.core.presentation.components.card.RoundedCornerCard
import `in`.hridayan.driftly.core.utils.showToast
import `in`.hridayan.driftly.core.presentation.components.card.adaptiveCardColors
import `in`.hridayan.driftly.settings.presentation.components.scaffold.SettingsScaffold
import `in`.hridayan.driftly.settings.presentation.components.shape.CardCornerShape
import `in`.hridayan.driftly.settings.presentation.components.shape.CardCornerShape.getRoundedShape
import `in`.hridayan.driftly.settings.presentation.components.switch.SettingsSwitch
import java.time.ZoneId

@Composable
fun CalendarIntegrationScreen(
    modifier: Modifier = Modifier,
    viewModel: CalendarIntegrationViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val weakHaptic = LocalWeakHaptic.current
    val state by viewModel.uiState.collectAsState()
    val syncState by viewModel.syncState.collectAsState()
    val message by viewModel.messages.collectAsState()

    var showSemesterDialog by rememberSaveable { mutableStateOf(false) }
    var openSeriesKey by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(message) {
        message?.let {
            showToast(context, it.text(context))
            viewModel.onMessageShown()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> viewModel.onPermissionResult(granted) }
    )

    val requestPermission = { permissionLauncher.launch(Manifest.permission.READ_CALENDAR) }

    val openAppSettings = {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    // Permission can be granted or revoked from system settings while the app is in the background.
    LaunchedEffect(Unit) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.refresh()
        }
    }

    val listState = rememberLazyListState()

    SettingsScaffold(
        modifier = modifier,
        listState = listState,
        topBarTitle = stringResource(R.string.calendar_sync_title),
        content = { innerPadding, topBarScrollBehavior ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .nestedScroll(topBarScrollBehavior.nestedScrollConnection),
                state = listState,
                contentPadding = innerPadding
            ) {
                item(key = "enable") {
                    EnableBanner(
                        checked = state.isEnabled,
                        onToggle = {
                            weakHaptic()
                            when {
                                state.isEnabled -> viewModel.setEnabled(false)
                                state.permission.isGranted -> viewModel.setEnabled(true)
                                else -> requestPermission()
                            }
                        }
                    )
                }

                item(key = "intro") {
                    HintText(
                        text = stringResource(R.string.calendar_sync_intro),
                        modifier = Modifier.padding(horizontal = 25.dp, vertical = 15.dp)
                    )
                }

                val needsPermission = !state.permission.isGranted &&
                        (state.isEnabled || state.permission.wasDenied)

                if (needsPermission) {
                    item(key = "permission") {
                        PermissionCard(
                            wasDenied = state.permission.wasDenied,
                            onGrant = requestPermission,
                            onOpenSettings = openAppSettings
                        )
                    }
                } else if (state.isEnabled) {
                    calendarSection(
                        state = state,
                        onToggleCalendar = {
                            weakHaptic()
                            viewModel.toggleCalendar(it)
                        },
                        onRetry = viewModel::refresh
                    )
                    if (state.calendars is LoadState.Loaded) {
                        semesterSection(
                            state = state,
                            onPick = { showSemesterDialog = true },
                            onClear = { viewModel.setSemester(null) }
                        )
                        syncSection(
                            sync = syncState,
                            canSync = true,
                            onSync = {
                                weakHaptic()
                                viewModel.syncNow()
                            },
                            onRemove = { confirmRemove = true }
                        )
                        seriesSection(
                            state = state,
                            onRefresh = viewModel::refresh,
                            onOpen = {
                                weakHaptic()
                                openSeriesKey = it.series.key
                            }
                        )
                    }
                }

                // Imported classes can be removed even with the integration off or no permission.
                if ((!state.isEnabled || needsPermission) && syncState.hasImported) {
                    syncSection(
                        sync = syncState,
                        canSync = false,
                        onSync = {},
                        onRemove = { confirmRemove = true }
                    )
                }
            }
        }
    )

    if (confirmRemove) {
        RemoveImportedDialog(
            onConfirm = {
                confirmRemove = false
                viewModel.removeImportedClasses()
            },
            onDismiss = { confirmRemove = false }
        )
    }

    if (showSemesterDialog) {
        SemesterRangeDialog(
            initial = state.semester,
            onConfirm = {
                showSemesterDialog = false
                viewModel.setSemester(it)
            },
            onDismiss = { showSemesterDialog = false }
        )
    }

    val openItem = openSeriesKey?.let { key ->
        (state.series as? LoadState.Loaded)?.value?.items?.firstOrNull { it.series.key == key }
    }
    if (openItem != null) {
        SeriesMappingSheet(
            item = openItem,
            subjects = state.subjects,
            onMap = viewModel::mapSeries,
            onExclude = viewModel::excludeSeries,
            onClear = viewModel::clearSeriesMapping,
            onCreate = viewModel::createSubjectAndMap,
            onDismiss = { openSeriesKey = null }
        )
    }
}

private fun LazyListScope.calendarSection(
    state: CalendarIntegrationUiState,
    onToggleCalendar: (DeviceCalendar) -> Unit,
    onRetry: () -> Unit
) {
    item(key = "calendars_header") {
        SectionHeader(text = stringResource(R.string.calendar_sync_calendars))
    }

    when (val calendars = state.calendars) {
        LoadState.Idle, LoadState.Loading -> item(key = "calendars_loading") { LoadingRow() }

        LoadState.Failed -> item(key = "calendars_error") {
            MessageCard(
                text = stringResource(R.string.calendar_sync_read_error),
                actionLabel = stringResource(R.string.calendar_sync_retry),
                onAction = onRetry
            )
        }

        is LoadState.Loaded -> {
            if (calendars.value.isEmpty()) {
                item(key = "calendars_empty") {
                    MessageCard(text = stringResource(R.string.calendar_sync_no_calendars))
                }
            } else {
                item(key = "calendars_hint") {
                    HintText(
                        text = stringResource(R.string.calendar_sync_calendars_hint),
                        modifier = Modifier.padding(start = 25.dp, end = 25.dp, bottom = 10.dp)
                    )
                }
                itemsIndexed(
                    items = calendars.value,
                    key = { _, calendar -> "calendar_${calendar.id}" }
                ) { index, calendar ->
                    CalendarRow(
                        calendar = calendar,
                        checked = calendar.stableKey in state.selectedKeys,
                        shape = getRoundedShape(index, calendars.value.size),
                        onClick = { onToggleCalendar(calendar) }
                    )
                }
            }

            if (state.missingSelectedCount > 0) {
                item(key = "calendars_missing") {
                    HintText(
                        text = pluralStringResource(
                            R.plurals.calendar_sync_missing_selected,
                            state.missingSelectedCount,
                            state.missingSelectedCount
                        ),
                        modifier = Modifier.padding(horizontal = 25.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

private fun LazyListScope.semesterSection(
    state: CalendarIntegrationUiState,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    item(key = "semester_header") {
        SectionHeader(text = stringResource(R.string.calendar_sync_semester))
    }
    item(key = "semester_row") {
        val context = LocalContext.current
        RoundedCornerCard(
            modifier = Modifier.fillMaxWidth(),
            roundedCornerShape = CardCornerShape.SINGLE_CARD
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onPick)
                    .padding(start = 20.dp, end = 10.dp, top = 15.dp, bottom = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DateRange,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.calendar_sync_semester_dates),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.semester?.let { CalendarSyncFormat.semester(context, it) }
                            ?: pluralStringResource(
                                R.plurals.calendar_sync_semester_not_set,
                                state.defaultWindowDays.toInt(),
                                state.defaultWindowDays.toInt()
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.alpha(0.6f)
                    )
                }
                if (state.semester != null) {
                    TextButton(onClick = onClear) {
                        Text(stringResource(R.string.calendar_sync_clear))
                    }
                }
            }
        }
    }
    item(key = "semester_hint") {
        HintText(
            text = stringResource(R.string.calendar_sync_semester_hint),
            modifier = Modifier.padding(start = 25.dp, end = 25.dp, top = 10.dp)
        )
    }
}

private fun LazyListScope.seriesSection(
    state: CalendarIntegrationUiState,
    onRefresh: () -> Unit,
    onOpen: (SeriesItem) -> Unit
) {
    item(key = "series_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeader(
                text = stringResource(R.string.calendar_sync_events),
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onRefresh,
                enabled = !state.isRefreshing,
                modifier = Modifier.padding(top = 20.dp, end = 10.dp)
            ) {
                if (state.isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.calendar_sync_refresh),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }

    if (state.refreshFailed) {
        item(key = "series_refresh_failed") {
            HintText(
                text = stringResource(R.string.calendar_sync_refresh_failed),
                modifier = Modifier.padding(start = 25.dp, end = 25.dp, bottom = 10.dp)
            )
        }
    }

    when (val series = state.series) {
        LoadState.Idle -> item(key = "series_idle") {
            MessageCard(text = stringResource(R.string.calendar_sync_select_calendar_first))
        }

        LoadState.Loading -> item(key = "series_loading") { LoadingRow() }

        LoadState.Failed -> item(key = "series_error") {
            MessageCard(
                text = stringResource(R.string.calendar_sync_read_error),
                actionLabel = stringResource(R.string.calendar_sync_retry),
                onAction = onRefresh
            )
        }

        is LoadState.Loaded -> seriesItems(series.value, onOpen)
    }

    item(key = "not_used_yet_note") {
        HintText(
            text = stringResource(R.string.calendar_sync_not_used_yet),
            modifier = Modifier.padding(horizontal = 25.dp, vertical = 20.dp)
        )
    }
}

private fun LazyListScope.seriesItems(
    overview: SeriesOverview,
    onOpen: (SeriesItem) -> Unit
) {
    if (overview.items.isEmpty()) {
        item(key = "series_empty") {
            MessageCard(text = stringResource(R.string.calendar_sync_no_events))
        }
    } else {
        item(key = "series_summary") {
            HintText(
                text = stringResource(R.string.calendar_sync_events_hint) + "\n\n" +
                        if (overview.unmappedCount > 0) {
                            pluralStringResource(
                                R.plurals.calendar_sync_unmapped_count,
                                overview.unmappedCount,
                                overview.unmappedCount
                            )
                        } else {
                            stringResource(R.string.calendar_sync_all_mapped)
                        },
                modifier = Modifier.padding(start = 25.dp, end = 25.dp, bottom = 10.dp)
            )
        }
        itemsIndexed(
            items = overview.items,
            key = { _, item -> "series_${item.series.key}" }
        ) { index, item ->
            SeriesRow(
                item = item,
                shape = getRoundedShape(index, overview.items.size),
                onClick = { onOpen(item) }
            )
        }
    }

    if (overview.hiddenAllDayCount > 0) {
        item(key = "series_hidden_all_day") {
            HintText(
                text = pluralStringResource(
                    R.plurals.calendar_sync_hidden_all_day,
                    overview.hiddenAllDayCount,
                    overview.hiddenAllDayCount
                ),
                modifier = Modifier.padding(start = 25.dp, end = 25.dp, top = 10.dp)
            )
        }
    }
    if (overview.usesTitleIdentity) {
        item(key = "series_title_identity") {
            HintText(
                text = stringResource(R.string.calendar_sync_title_identity),
                modifier = Modifier.padding(start = 25.dp, end = 25.dp, top = 10.dp)
            )
        }
    }
}

@Composable
private fun EnableBanner(checked: Boolean, onToggle: () -> Unit) {
    PillShapedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 15.dp, end = 15.dp, top = 10.dp),
        clickable = true,
        onClick = onToggle,
        colors = adaptiveCardColors()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 25.dp, vertical = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(25.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.calendar_sync_enable),
                style = MaterialTheme.typography.headlineSmall
            )
            SettingsSwitch(checked = checked, onCheckedChange = { onToggle() })
        }
    }
}

@Composable
private fun PermissionCard(
    wasDenied: Boolean,
    onGrant: () -> Unit,
    onOpenSettings: () -> Unit
) {
    RoundedCornerCard(
        modifier = Modifier.fillMaxWidth(),
        roundedCornerShape = CardCornerShape.SINGLE_CARD
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.calendar_sync_permission_needed_title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(
                    if (wasDenied) R.string.calendar_sync_permission_denied
                    else R.string.calendar_sync_permission_needed
                ),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.alpha(0.7f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onGrant) {
                    Text(stringResource(R.string.calendar_sync_grant))
                }
                if (wasDenied) {
                    OutlinedButton(onClick = onOpenSettings) {
                        Text(stringResource(R.string.calendar_sync_open_app_settings))
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarRow(
    calendar: DeviceCalendar,
    checked: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    RoundedCornerCard(
        modifier = Modifier.fillMaxWidth(),
        roundedCornerShape = shape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(start = 20.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(calendar.color.toComposeColor())
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = calendar.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold
                )
                val subtitle = buildString {
                    append(calendar.accountName)
                    if (!calendar.isSyncedToDevice) {
                        if (isNotEmpty()) append(" · ")
                        append(stringResource(R.string.calendar_sync_not_synced))
                    }
                }
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.alpha(0.6f)
                    )
                }
            }
            Checkbox(checked = checked, onCheckedChange = { onClick() })
        }
    }
}

@Composable
private fun SeriesRow(
    item: SeriesItem,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val series = item.series
    val zone = remember { ZoneId.systemDefault() }

    val (pattern, moreSlots) = remember(series.key, series.occurrences) {
        CalendarSyncFormat.pattern(context, series, zone)
    }
    val next = remember(series.key, series.occurrences) {
        series.nextOccurrence(System.currentTimeMillis())
    }

    val (statusText, statusColor) = when (val mapping = item.mapping) {
        is SeriesMappingState.Mapped ->
            stringResource(R.string.calendar_sync_status_mapped, mapping.subject.name) to
                    MaterialTheme.colorScheme.primary

        SeriesMappingState.Excluded ->
            stringResource(R.string.calendar_sync_status_excluded) to
                    MaterialTheme.colorScheme.onSurfaceVariant

        is SeriesMappingState.Unmapped -> when {
            mapping.suggestion != null ->
                stringResource(R.string.calendar_sync_status_suggested, mapping.suggestion.name) to
                        MaterialTheme.colorScheme.tertiary

            mapping.subjectDeleted ->
                stringResource(R.string.calendar_sync_status_subject_deleted) to
                        MaterialTheme.colorScheme.error

            else -> stringResource(R.string.calendar_sync_status_unmapped) to
                    MaterialTheme.colorScheme.error
        }
    }

    RoundedCornerCard(
        modifier = Modifier.fillMaxWidth(),
        roundedCornerShape = shape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .alpha(if (item.mapping == SeriesMappingState.Excluded) 0.55f else 1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(item.calendarColor.toComposeColor())
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = series.title.ifBlank { stringResource(R.string.calendar_sync_untitled) },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (moreSlots > 0) {
                        pattern + " " + pluralStringResource(R.plurals.calendar_sync_more_times, moreSlots, moreSlots)
                    } else pattern,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.alpha(0.7f)
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.calendar_sync_occurrences,
                        series.occurrences.size,
                        series.occurrences.size
                    ) + " · " + (next?.let {
                        stringResource(R.string.calendar_sync_next, CalendarSyncFormat.shortDate(context, it.beginMillis))
                    } ?: stringResource(R.string.calendar_sync_no_upcoming)),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.alpha(0.6f)
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
