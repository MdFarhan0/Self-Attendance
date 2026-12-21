@file:OptIn(ExperimentalMaterial3Api::class)

package `in`.hridayan.driftly.calendarsync.presentation.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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

/** Date pickers work in UTC-midnight millis; these convert to and from plain dates. */
private fun LocalDate.toPickerMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.toPickerDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
internal fun SemesterRangeDialog(
    initial: SemesterRange?,
    onConfirm: (SemesterRange) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial?.start?.toPickerMillis(),
        initialSelectedEndDateMillis = initial?.end?.toPickerMillis()
    )

    val selected by remember {
        derivedStateOf {
            val start = state.selectedStartDateMillis
            val end = state.selectedEndDateMillis
            if (start != null && end != null) SemesterRange(start.toPickerDate(), end.toPickerDate()) else null
        }
    }
    val tooLong = selected?.let { it.lengthInDays > SemesterRanges.MAX_DAYS } == true

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { selected?.let(onConfirm) },
                enabled = selected?.let(SemesterRanges::isValid) == true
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
        DateRangePicker(
            state = state,
            modifier = Modifier.weight(1f),
            title = {
                Text(
                    text = stringResource(R.string.calendar_sync_pick_semester),
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                )
            }
        )
        if (tooLong) {
            Text(
                text = pluralStringResource(
                    R.plurals.calendar_sync_semester_too_long,
                    SemesterRanges.MAX_DAYS.toInt(),
                    SemesterRanges.MAX_DAYS.toInt()
                ),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
        }
    }
}
