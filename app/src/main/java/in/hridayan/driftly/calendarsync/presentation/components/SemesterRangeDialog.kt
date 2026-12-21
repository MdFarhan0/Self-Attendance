@file:OptIn(ExperimentalMaterial3Api::class)

package `in`.hridayan.driftly.calendarsync.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import `in`.hridayan.driftly.R
import `in`.hridayan.driftly.calendarsync.domain.SemesterRange
import `in`.hridayan.driftly.calendarsync.domain.SemesterRanges
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// The Material date picker works in UTC milliseconds at midnight.
private fun LocalDate.toPickerMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.toPickerDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

private enum class SemesterField { START, END }

/** Start and end date fields, each opening the standard Material date picker. */
@Composable
internal fun SemesterRangeDialog(
    initial: SemesterRange?,
    onConfirm: (SemesterRange) -> Unit,
    onDismiss: () -> Unit
) {
    // Stored as ISO strings so they survive rotation.
    var startText by rememberSaveable { mutableStateOf(initial?.start?.toString()) }
    var endText by rememberSaveable { mutableStateOf(initial?.end?.toString()) }
    var picking by rememberSaveable { mutableStateOf<SemesterField?>(null) }

    val start = startText?.let(LocalDate::parse)
    val end = endText?.let(LocalDate::parse)
    val range = if (start != null && end != null) SemesterRange(start, end) else null
    val endBeforeStart = range != null && range.end.isBefore(range.start)
    val tooLong = range != null && !endBeforeStart && range.lengthInDays > SemesterRanges.MAX_DAYS

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) },
        title = { Text(stringResource(R.string.calendar_sync_pick_semester)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DateField(
                    label = stringResource(R.string.calendar_sync_semester_start),
                    date = start,
                    onClick = { picking = SemesterField.START }
                )
                DateField(
                    label = stringResource(R.string.calendar_sync_semester_end),
                    date = end,
                    onClick = { picking = SemesterField.END }
                )
                when {
                    endBeforeStart -> ErrorText(stringResource(R.string.calendar_sync_semester_end_before_start))
                    tooLong -> ErrorText(
                        pluralStringResource(
                            R.plurals.calendar_sync_semester_too_long,
                            SemesterRanges.MAX_DAYS.toInt(),
                            SemesterRanges.MAX_DAYS.toInt()
                        )
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { range?.let(onConfirm) },
                enabled = range?.let(SemesterRanges::isValid) == true
            ) {
                Text(stringResource(R.string.calendar_sync_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.calendar_sync_cancel))
            }
        }
    )

    when (picking) {
        SemesterField.START -> SingleDatePickerDialog(
            initial = start ?: end,
            earliest = null,
            onPicked = { picked ->
                startText = picked.toString()
                // Go straight on to the end date when it hasn't been chosen yet.
                picking = if (end == null) SemesterField.END else null
            },
            onDismiss = { picking = null }
        )

        SemesterField.END -> SingleDatePickerDialog(
            initial = end ?: start,
            earliest = start,
            onPicked = { picked ->
                endText = picked.toString()
                picking = null
            },
            onDismiss = { picking = null }
        )

        null -> Unit
    }
}

@Composable
private fun DateField(label: String, date: LocalDate?, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        ListItem(
            overlineContent = { Text(label) },
            headlineContent = {
                Text(
                    date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                        ?: stringResource(R.string.calendar_sync_semester_choose)
                )
            },
            trailingContent = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
        )
    }
}

@Composable
private fun ErrorText(text: String) {
    Text(text = text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

/** The standard Material single-date picker; dates before [earliest] can't be chosen. */
@Composable
private fun SingleDatePickerDialog(
    initial: LocalDate?,
    earliest: LocalDate?,
    onPicked: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val earliestMillis = earliest?.toPickerMillis()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.takeIf { earliest == null || !it.isBefore(earliest) }?.toPickerMillis(),
        initialDisplayedMonthMillis = (initial ?: LocalDate.now()).toPickerMillis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                earliestMillis == null || utcTimeMillis >= earliestMillis

            override fun isSelectableYear(year: Int) =
                earliest == null || year >= earliest.year
        }
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onPicked(it.toPickerDate()) } },
                enabled = state.selectedDateMillis != null
            ) {
                Text(stringResource(R.string.calendar_sync_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.calendar_sync_cancel))
            }
        }
    ) {
        DatePicker(state = state)
    }
}
