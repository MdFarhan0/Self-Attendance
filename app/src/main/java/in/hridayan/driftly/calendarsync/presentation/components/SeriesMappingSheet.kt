@file:OptIn(ExperimentalMaterial3Api::class)

package `in`.hridayan.driftly.calendarsync.presentation.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.hridayan.driftly.R
import `in`.hridayan.driftly.calendarsync.domain.EventSeries
import `in`.hridayan.driftly.calendarsync.domain.SeriesMappingState
import `in`.hridayan.driftly.calendarsync.domain.SubjectRef
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.CreateSubjectResult
import `in`.hridayan.driftly.calendarsync.presentation.viewmodel.SeriesItem
import `in`.hridayan.driftly.core.common.LocalWeakHaptic
import `in`.hridayan.driftly.core.presentation.theme.adaptiveModalScrimColor
import kotlinx.coroutines.launch
import java.time.ZoneId

private sealed interface NameError {
    data object Empty : NameError
    data class Exists(val name: String) : NameError
}

@Composable
internal fun SeriesMappingSheet(
    item: SeriesItem,
    subjects: List<SubjectRef>,
    onMap: (EventSeries, Int) -> Unit,
    onExclude: (EventSeries) -> Unit,
    onClear: (EventSeries) -> Unit,
    onCreate: (EventSeries, String, (CreateSubjectResult) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val weakHaptic = LocalWeakHaptic.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    val series = item.series
    val mapping = item.mapping
    val mappedId = (mapping as? SeriesMappingState.Mapped)?.subject?.id
    val suggestion = (mapping as? SeriesMappingState.Unmapped)?.suggestion

    var newName by remember(series.key) { mutableStateOf(series.title.trim()) }
    var nameError by remember(series.key) { mutableStateOf<NameError?>(null) }
    var confirmCreate by remember(series.key) { mutableStateOf(false) }

    val close: (() -> Unit) -> Unit = { action ->
        weakHaptic()
        action()
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        scrimColor = adaptiveModalScrimColor(),
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.padding(horizontal = 15.dp, vertical = 16.dp),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 25.dp)
                .padding(top = 20.dp, bottom = 25.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = series.title.ifBlank { stringResource(R.string.calendar_sync_untitled) },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            val (pattern, moreSlots) = remember(series.key, series.occurrences.size) {
                CalendarSyncFormat.pattern(context, series, ZoneId.systemDefault())
            }
            Text(
                text = if (moreSlots > 0) {
                    pattern + " " + pluralStringResource(R.plurals.calendar_sync_more_times, moreSlots, moreSlots)
                } else pattern,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = pluralStringResource(
                    R.plurals.calendar_sync_occurrences,
                    series.occurrences.size,
                    series.occurrences.size
                ),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.alpha(0.7f)
            )

            if (suggestion != null) {
                FilledTonalButton(
                    onClick = { close { onMap(series, suggestion.id) } },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.calendar_sync_use_suggestion, suggestion.name))
                }
            }

            Text(
                text = stringResource(R.string.calendar_sync_existing_subjects),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp)
            )
            if (subjects.isEmpty()) {
                Text(
                    text = stringResource(R.string.calendar_sync_no_subjects),
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Column {
                    subjects.forEach { subject ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { close { onMap(series, subject.id) } }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = subject.id == mappedId,
                                onClick = { close { onMap(series, subject.id) } }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = subject.name, style = MaterialTheme.typography.bodyLarge)
                                subject.code?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.alpha(0.6f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.calendar_sync_new_subject),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp)
            )
            OutlinedTextField(
                value = newName,
                onValueChange = {
                    newName = it
                    nameError = null
                },
                label = { Text(stringResource(R.string.calendar_sync_new_subject_name)) },
                singleLine = true,
                isError = nameError != null,
                supportingText = if (nameError != null) {
                    {
                        Text(
                            when (val error = nameError) {
                                is NameError.Exists -> stringResource(R.string.calendar_sync_name_exists, error.name)
                                else -> stringResource(R.string.calendar_sync_name_empty)
                            }
                        )
                    }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val trimmed = newName.trim()
                    val existing = subjects.firstOrNull { it.name.trim().equals(trimmed, ignoreCase = true) }
                    nameError = when {
                        trimmed.isEmpty() -> NameError.Empty
                        existing != null -> NameError.Exists(existing.name)
                        else -> null
                    }
                    if (nameError == null) confirmCreate = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.calendar_sync_create_and_link))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
            ) {
                if (mapping !is SeriesMappingState.Unmapped || mapping.subjectDeleted) {
                    TextButton(onClick = { close { onClear(series) } }) {
                        Text(
                            stringResource(
                                if (mapping == SeriesMappingState.Excluded) R.string.calendar_sync_include
                                else R.string.calendar_sync_unlink
                            )
                        )
                    }
                }
                if (mapping != SeriesMappingState.Excluded) {
                    OutlinedButton(onClick = { close { onExclude(series) } }) {
                        Text(stringResource(R.string.calendar_sync_exclude))
                    }
                }
            }
        }
    }

    if (confirmCreate) {
        val name = newName.trim()
        AlertDialog(
            onDismissRequest = { confirmCreate = false },
            title = { Text(stringResource(R.string.calendar_sync_create_confirm_title)) },
            text = { Text(stringResource(R.string.calendar_sync_create_confirm, name)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmCreate = false
                    onCreate(series, name) { result ->
                        when (result) {
                            CreateSubjectResult.Created -> close {}
                            CreateSubjectResult.EmptyName -> nameError = NameError.Empty
                            is CreateSubjectResult.AlreadyExists ->
                                nameError = NameError.Exists(result.existing.name)
                        }
                    }
                }) {
                    Text(stringResource(R.string.calendar_sync_create))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCreate = false }) {
                    Text(stringResource(R.string.calendar_sync_cancel))
                }
            }
        )
    }
}
