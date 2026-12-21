@file:OptIn(ExperimentalMaterial3Api::class)

package `in`.hridayan.driftly.calendarsync.presentation.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import `in`.hridayan.driftly.calendarsync.domain.CalendarPreview
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventInstance
import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.CalendarIntegrationUiState
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.CalendarIntegrationViewModel
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.LoadState
import `in`.hridayan.driftly.core.common.LocalWeakHaptic
import `in`.hridayan.driftly.core.presentation.components.card.PillShapedCard
import `in`.hridayan.driftly.core.presentation.components.card.RoundedCornerCard
import `in`.hridayan.driftly.core.presentation.components.card.adaptiveCardColors
import `in`.hridayan.driftly.settings.presentation.components.scaffold.SettingsScaffold
import `in`.hridayan.driftly.settings.presentation.components.shape.CardCornerShape
import `in`.hridayan.driftly.settings.presentation.components.shape.CardCornerShape.getRoundedShape
import `in`.hridayan.driftly.settings.presentation.components.switch.SettingsSwitch

@Composable
fun CalendarIntegrationScreen(
    modifier: Modifier = Modifier,
    viewModel: CalendarIntegrationViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val weakHaptic = LocalWeakHaptic.current
    val state by viewModel.uiState.collectAsState()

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
                    previewSection(state = state, onRefresh = viewModel::refresh)
                }
            }
        }
    )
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

private fun LazyListScope.previewSection(
    state: CalendarIntegrationUiState,
    onRefresh: () -> Unit
) {
    if (state.calendars !is LoadState.Loaded) return

    item(key = "preview_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeader(
                text = pluralStringResource(
                    R.plurals.calendar_sync_upcoming,
                    state.previewWindowDays.toInt(),
                    state.previewWindowDays.toInt()
                ),
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.padding(top = 20.dp, end = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.calendar_sync_refresh),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }

    when (val preview = state.preview) {
        LoadState.Idle -> item(key = "preview_idle") {
            MessageCard(text = stringResource(R.string.calendar_sync_select_calendar_first))
        }

        LoadState.Loading -> item(key = "preview_loading") { LoadingRow() }

        LoadState.Failed -> item(key = "preview_error") {
            MessageCard(
                text = stringResource(R.string.calendar_sync_read_error),
                actionLabel = stringResource(R.string.calendar_sync_retry),
                onAction = onRefresh
            )
        }

        is LoadState.Loaded -> previewItems(
            preview = preview.value,
            calendarColors = (state.calendars as LoadState.Loaded).value
                .associate { it.id to it.color }
        )
    }

    item(key = "preview_only_note") {
        HintText(
            text = stringResource(R.string.calendar_sync_preview_only),
            modifier = Modifier.padding(horizontal = 25.dp, vertical = 20.dp)
        )
    }
}

private fun LazyListScope.previewItems(
    preview: CalendarPreview,
    calendarColors: Map<Long, Int?>
) {
    if (preview.events.isEmpty()) {
        item(key = "preview_empty") {
            MessageCard(text = stringResource(R.string.calendar_sync_no_events))
        }
    } else {
        itemsIndexed(items = preview.events) { index, event ->
            EventRow(
                event = event,
                color = calendarColors[event.calendarId],
                shape = getRoundedShape(index, preview.events.size)
            )
        }
    }

    val notes = buildList {
        if (preview.hiddenAllDayCount > 0) add(R.plurals.calendar_sync_hidden_all_day to preview.hiddenAllDayCount)
        if (preview.isTruncated) add(R.plurals.calendar_sync_truncated to preview.events.size)
    }
    notes.forEach { (resId, count) ->
        item(key = "preview_note_$resId") {
            HintText(
                text = pluralStringResource(resId, count, count),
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
private fun EventRow(
    event: CalendarEventInstance,
    color: Int?,
    shape: RoundedCornerShape
) {
    val context = LocalContext.current
    val timeRange = DateUtils.formatDateRange(
        context,
        event.beginMillis,
        event.endMillis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or
                DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL
    )

    RoundedCornerCard(
        modifier = Modifier.fillMaxWidth(),
        roundedCornerShape = shape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color.toComposeColor())
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = event.title.ifBlank { stringResource(R.string.calendar_sync_untitled) },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = timeRange,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.alpha(0.7f)
                )
                event.location?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.alpha(0.6f)
                    )
                }
            }
            if (event.isRecurring) {
                Text(
                    text = stringResource(R.string.calendar_sync_repeats),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 10.dp)
    )
}

@Composable
private fun HintText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier.alpha(0.7f)
    )
}

@Composable
private fun MessageCard(
    text: String,
    actionLabel: String? = null,
    onAction: () -> Unit = {}
) {
    RoundedCornerCard(
        modifier = Modifier.fillMaxWidth(),
        roundedCornerShape = CardCornerShape.SINGLE_CARD
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            if (actionLabel != null) {
                OutlinedButton(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

@Composable
private fun LoadingRow() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun Int?.toComposeColor(): Color =
    this?.let { Color(it) } ?: MaterialTheme.colorScheme.outline
