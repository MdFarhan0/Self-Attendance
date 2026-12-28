@file:OptIn(ExperimentalMaterial3Api::class)

package `in`.hridayan.driftly.calender.presentation.components.bottomsheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.hridayan.driftly.R
import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import `in`.hridayan.driftly.core.domain.model.ClassSchedule
import `in`.hridayan.driftly.core.presentation.theme.adaptiveModalScrimColor
import `in`.hridayan.driftly.core.utils.TimeUtils
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun getDayName(dayOfWeek: Int) = when (dayOfWeek) {
    1 -> "Monday"; 2 -> "Tuesday"; 3 -> "Wednesday"
    4 -> "Thursday"; 5 -> "Friday"; 6 -> "Saturday"; 7 -> "Sunday"
    else -> "Unknown"
}

@Composable
fun TimetableBottomSheet(
    subjectName: String,
    schedules: List<ClassSchedule>,
    importedClasses: List<CalendarSessionEntity> = emptyList(),
    onEdit: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val now = System.currentTimeMillis()
    val upcomingImported = remember(importedClasses) {
        importedClasses.filter { it.endMillis > now }.sortedBy { it.startMillis }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .padding(horizontal = 10.dp)
                .padding(bottom = 28.dp, top = 16.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Text(
                text = "Timetable",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = subjectName,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            if (onEdit != null) {
                Spacer(modifier = Modifier.height(12.dp))
                FilledTonalButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.calendar_timetable_edit))
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (schedules.isEmpty() && upcomingImported.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(52.dp)
                        )
                        Text(
                            text = "No timetable set",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Go to Settings → Timetable to add your class schedule.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                // Sort all schedules: by day first, then by start time within each day
                val sorted = schedules.sortedWith(compareBy({ it.dayOfWeek }, { it.startTime }))

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val total = sorted.size
                    itemsIndexed(sorted) { index, schedule ->
                        TimetableRowCard(schedule = schedule, shape = groupedShape(index, total))
                    }

                    if (upcomingImported.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.calendar_timetable_imported_header),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(
                                    start = 10.dp,
                                    top = if (sorted.isEmpty()) 0.dp else 17.dp,
                                    bottom = 7.dp
                                )
                            )
                        }
                        itemsIndexed(upcomingImported, key = { _, session -> session.id }) { index, session ->
                            ImportedClassRowCard(session = session, shape = groupedShape(index, upcomingImported.size))
                        }
                        item {
                            Text(
                                text = stringResource(R.string.calendar_timetable_imported_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun groupedShape(index: Int, total: Int) = when {
    total == 1 -> RoundedCornerShape(13.dp)
    index == 0 -> RoundedCornerShape(topStart = 13.dp, topEnd = 13.dp, bottomStart = 2.dp, bottomEnd = 2.dp)
    index == total - 1 -> RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp, bottomStart = 13.dp, bottomEnd = 13.dp)
    else -> RoundedCornerShape(2.dp)
}


/** One class imported from the device calendar; cancelled ones are dimmed and labelled. */
@Composable
private fun ImportedClassRowCard(
    session: CalendarSessionEntity,
    shape: androidx.compose.ui.graphics.Shape
) {
    val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        .copy(alpha = if (session.cancelled) 0.55f else 1f)
    // The app's current language, which can change while the app is running.
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val dateFormat = remember(locale) { DateTimeFormatter.ofPattern("EEE, d MMM yyyy", locale) }
    val date = runCatching { LocalDate.parse(session.date).format(dateFormat) }
        .getOrDefault(session.date)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = date,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                textDecoration = if (session.cancelled) TextDecoration.LineThrough else null,
                modifier = Modifier.weight(1f)
            )

            Text(
                text = if (session.cancelled) {
                    stringResource(R.string.calendar_timetable_cancelled)
                } else {
                    "${TimeUtils.format24To12Hour(session.startTime)} - ${TimeUtils.format24To12Hour(session.endTime)}"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = contentColor.copy(alpha = contentColor.alpha * 0.85f),
                modifier = Modifier.weight(1.2f),
                textAlign = TextAlign.End
            )
        }
    }
}

@Composable
private fun TimetableRowCard(
    schedule: ClassSchedule,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.primaryContainer,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Day name — left
            Text(
                text = getDayName(schedule.dayOfWeek),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )

            Text(
                text = "${TimeUtils.format24To12Hour(schedule.startTime)} - ${TimeUtils.format24To12Hour(schedule.endTime)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                modifier = Modifier.weight(1.6f),
                textAlign = TextAlign.End
            )
        }
    }
}
