package `in`.hridayan.driftly.home.presentation.components.bottomsheet

import android.text.format.DateFormat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.ui.res.stringResource
import `in`.hridayan.driftly.R
import `in`.hridayan.driftly.core.utils.TimeUtils
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.hridayan.driftly.core.common.LocalWeakHaptic
import `in`.hridayan.driftly.core.presentation.theme.adaptiveModalScrimColor
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import `in`.hridayan.driftly.settings.data.local.provider.settingsDataStore
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TimetableInputBottomSheet(
    initialSchedule: `in`.hridayan.driftly.core.domain.model.ClassSchedule? = null,
    onDismiss: () -> Unit,
    onSave: (dayOfWeek: Int, startTime: String, endTime: String, location: String?) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)  // Open fully!
    val scope = rememberCoroutineScope()
    val weakHaptic = LocalWeakHaptic.current
    
    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    // Settings
    val context = LocalContext.current
    val settings = context.settingsDataStore.data.collectAsState(initial = null).value
    val defaultDuration = settings?.get(intPreferencesKey(SettingsKeys.DEFAULT_CLASS_DURATION.name)) ?: 60
    val defaultStartMin = settings?.get(intPreferencesKey(SettingsKeys.DEFAULT_START_MINUTE.name)) ?: 45

    // State: times are minutes since midnight. A new class starts at 9:00 until the
    // default start minute is loaded.
    var selectedDayIndex by remember { mutableIntStateOf((initialSchedule?.dayOfWeek ?: 1) - 1) }
    var startMinutes by remember { mutableIntStateOf(initialSchedule?.startTime?.let(::minutesOf) ?: (9 * 60)) }
    var endMinutes by remember { mutableIntStateOf(initialSchedule?.endTime?.let(::minutesOf) ?: (10 * 60)) }
    val location = initialSchedule?.location

    // Auto-fill Logic State (disable if editing)
    var isEndTimeManuallySet by remember { mutableStateOf(initialSchedule != null) }
    var pickingTime by remember { mutableStateOf<TimeField?>(null) }

    // Initialize defaults on first load (only if NOT editing)
    LaunchedEffect(settings != null) {
        if (initialSchedule == null && settings != null && defaultStartMin in 0..59) {
            startMinutes = 9 * 60 + defaultStartMin
        }
    }

    // Auto-Calculate End Time when Start Time changes (if not manually set)
    LaunchedEffect(startMinutes, defaultDuration) {
        if (!isEndTimeManuallySet) {
            endMinutes = (startMinutes + defaultDuration) % MINUTES_PER_DAY
        }
    }

    val mainScrollState = rememberScrollState()

    pickingTime?.let { field ->
        ClassTimePickerDialog(
            initialMinutes = if (field == TimeField.START) startMinutes else endMinutes,
            onPicked = { picked ->
                if (field == TimeField.START) {
                    startMinutes = picked
                } else {
                    endMinutes = picked
                    isEndTimeManuallySet = true
                }
                pickingTime = null
            },
            onDismiss = { pickingTime = null }
        )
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
                .navigationBarsPadding()
                .verticalScroll(mainScrollState)
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp, top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Large Title
            Text(
                text = "Add Class",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            // Day Selector — Row 1: Mon Tue Wed Thu (ButtonGroup + animateWidth)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // First Row: Mon, Tue, Wed, Thu
                val dayRowOneSources = remember { List(4) { MutableInteractionSource() } }
                @Suppress("DEPRECATION")
                ButtonGroup(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    days.take(4).forEachIndexed { i, day ->
                        val isSelected = selectedDayIndex == i
                        Button(
                            onClick = {
                                weakHaptic()
                                selectedDayIndex = i
                            },
                            modifier = Modifier
                                .weight(1f)
                                .animateWidth(dayRowOneSources[i]),
                            interactionSource = dayRowOneSources[i],
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            Text(
                                text = day,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                    }
                }

                // Second Row: Fri, Sat, Sun
                val dayRowTwoSources = remember { List(3) { MutableInteractionSource() } }
                @Suppress("DEPRECATION")
                ButtonGroup(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    days.drop(4).forEachIndexed { i, day ->
                        val index = i + 4
                        val isSelected = selectedDayIndex == index
                        Button(
                            onClick = {
                                weakHaptic()
                                selectedDayIndex = index
                            },
                            modifier = Modifier
                                .weight(1f)
                                .animateWidth(dayRowTwoSources[i]),
                            interactionSource = dayRowTwoSources[i],
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            Text(
                                text = day,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Time fields: each opens the standard Material clock time picker.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TimeFieldCard(
                    label = "FROM",
                    minutes = startMinutes,
                    onClick = { pickingTime = TimeField.START },
                    modifier = Modifier.weight(1f)
                )
                TimeFieldCard(
                    label = "TO",
                    minutes = endMinutes,
                    onClick = { pickingTime = TimeField.END },
                    modifier = Modifier.weight(1f)
                )
            }

            val startHour24 = startMinutes / 60
            val startMin = startMinutes % 60
            val endHour24 = endMinutes / 60
            val endMin = endMinutes % 60
            val startTotalMinutes = startMinutes
            val endTotalMinutes = endMinutes

            // VALIDATION: End time must be different from start time
            val isValid = endTotalMinutes != startTotalMinutes

            // Add to Timetable Button (with animateWidth)
            val addBtnSource = remember { MutableInteractionSource() }
            @Suppress("DEPRECATION")
            ButtonGroup(modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        weakHaptic()
                        val dayOfWeek = selectedDayIndex + 1
                        val startTime = String.format("%02d:%02d", startHour24, startMin)
                        val endTime = String.format("%02d:%02d", endHour24, endMin)
                        scope.launch {
                            sheetState.hide()
                            onDismiss()
                        }
                        onSave(dayOfWeek, startTime, endTime, location)
                    },
                    enabled = isValid,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .animateWidth(addBtnSource),
                    interactionSource = addBtnSource,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = if (isValid) "Add to Timetable" else "Check Times",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (isValid) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val MINUTES_PER_DAY = 24 * 60

private enum class TimeField { START, END }

/** "HH:mm" to minutes since midnight; 9:00 if unreadable. */
private fun minutesOf(time: String): Int = runCatching {
    val (h, m) = time.split(":").map { it.trim().toInt() }
    (h * 60 + m).takeIf { h in 0..23 && m in 0..59 }
}.getOrNull() ?: (9 * 60)

private fun timeString(minutes: Int) = String.format(Locale.US, "%02d:%02d", minutes / 60, minutes % 60)

@Composable
private fun TimeFieldCard(
    label: String,
    minutes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp
        )
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = TimeUtils.format24To12Hour(timeString(minutes)),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/** The standard Material time picker: a clock dial, or typed input via the keyboard toggle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClassTimePickerDialog(
    initialMinutes: Int,
    onPicked: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val state = rememberTimePickerState(
        initialHour = initialMinutes / 60,
        initialMinute = initialMinutes % 60,
        is24Hour = DateFormat.is24HourFormat(context)
    )
    var displayMode by remember { mutableStateOf(TimePickerDisplayMode.Picker) }

    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { TimePickerDialogDefaults.Title(displayMode = displayMode) },
        confirmButton = {
            TextButton(onClick = { onPicked(state.hour * 60 + state.minute) }) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
        modeToggleButton = {
            TimePickerDialogDefaults.DisplayModeToggle(
                onDisplayModeChange = {
                    displayMode = if (displayMode == TimePickerDisplayMode.Picker) {
                        TimePickerDisplayMode.Input
                    } else {
                        TimePickerDisplayMode.Picker
                    }
                },
                displayMode = displayMode
            )
        }
    ) {
        if (displayMode == TimePickerDisplayMode.Picker) TimePicker(state = state) else TimeInput(state = state)
    }
}

@Composable
private fun DayPill(
    day: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.height(48.dp),
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = day,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
