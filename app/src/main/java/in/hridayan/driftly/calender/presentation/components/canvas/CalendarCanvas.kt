package `in`.hridayan.driftly.calender.presentation.components.canvas

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import `in`.hridayan.driftly.calender.presentation.components.button.MonthNavigationButtons
import `in`.hridayan.driftly.calender.presentation.components.color.getAttendanceColors
import `in`.hridayan.driftly.calender.presentation.components.dialog.MonthYearPickerDialog
import `in`.hridayan.driftly.calender.presentation.components.modifiers.streakModifier
import `in`.hridayan.driftly.calender.presentation.components.text.MonthYearHeader
import `in`.hridayan.driftly.calender.presentation.viewmodel.DayAttendanceStatus
import `in`.hridayan.driftly.core.common.LocalSettings
import `in`.hridayan.driftly.core.common.LocalWeakHaptic
import `in`.hridayan.driftly.core.domain.model.AttendanceStatus
import `in`.hridayan.driftly.core.domain.model.StreakType
import java.time.LocalDate
import `in`.hridayan.driftly.calendarsync.domain.ClassDay
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun CalendarCanvas(
    modifier: Modifier = Modifier,
    year: Int,
    month: Int,
    markedDates: Map<LocalDate, AttendanceStatus>,
    dayStatusMap: Map<LocalDate, DayAttendanceStatus> = emptyMap(),
    streakMap: Map<LocalDate, StreakType>,
    classDays: Map<LocalDate, ClassDay> = emptyMap(),
    onStatusChange: (date: String, status: AttendanceStatus?) -> Unit,
    onDateClick: (dateString: String) -> Unit = {},
    onNavigate: (Int, Int) -> Unit,
    onResetMonth: () -> Unit,
) {
    val weakHaptic = LocalWeakHaptic.current
    val yearMonth = YearMonth.of(year, month)
    val today = LocalDate.now()
    val daysInMonth = yearMonth.lengthOfMonth()
    val isMondayFirstDay = LocalSettings.current.startWeekOnMonday
    val firstDayOfWeek =
        if (isMondayFirstDay) yearMonth.atDay(1).dayOfWeek.value - 1 else yearMonth.atDay(1).dayOfWeek.value % 7
    val abbreviatedMonth = yearMonth.format(
        DateTimeFormatter.ofPattern("MMM").withLocale(Locale.getDefault())
    )

    var showMonthYearDialog by remember { mutableStateOf(false) }
    val showStreakModifier = LocalSettings.current.showAttendanceStreaks

    Column(
        modifier = modifier
            .padding(horizontal = 10.dp)
            .animateContentSize(
                animationSpec = tween(
                    durationMillis = 1000, easing = FastOutSlowInEasing
                )
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MonthYearHeader(
                month = abbreviatedMonth,
                year = year,
                onClick = {
                    weakHaptic()
                    showMonthYearDialog = true
                }
            )

            MonthNavigationButtons(
                onNavigatePrev = {
                    val prev = yearMonth.minusMonths(1)
                    onNavigate(prev.year, prev.monthValue)
                },
                onNavigateNext = {
                    val next = yearMonth.plusMonths(1)
                    onNavigate(next.year, next.monthValue)
                },
                onReset = onResetMonth
            )
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.onSurface,
            thickness = 1.dp,
            modifier = Modifier.padding(horizontal = 5.dp)
        )

        WeekDayLabels()

        val totalCells = ((firstDayOfWeek + daysInMonth + 6) / 7) * 7
        val rows = totalCells / 7

        Column(modifier = Modifier.fillMaxWidth()) {
            for (row in 0 until rows) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (col in 0 until 7) {
                        val index = row * 7 + col
                        val day = index - firstDayOfWeek + 1
                        val date = if (day in 1..daysInMonth) yearMonth.atDay(day) else null
                        val dateString = date?.format(DateTimeFormatter.ISO_DATE)

                        Box(modifier = Modifier.weight(1f)) {
                            if (dateString != null && date != null) {
                                val status = markedDates[date] ?: AttendanceStatus.UNMARKED
                                val streakType = streakMap[date] ?: StreakType.NONE

                                val attendanceColors = getAttendanceColors(status)
                                val backgroundColor = attendanceColors.background
                                val foregroundColor = attendanceColors.foreground

                                val animatedProgress = remember(dateString, status) { Animatable(0f) }
                                val animatedScale = when (status) {
                                    AttendanceStatus.UNMARKED -> 1f
                                    else -> animatedProgress.value
                                }

                                LaunchedEffect(dateString, status) {
                                    if (status != AttendanceStatus.UNMARKED) {
                                        animatedProgress.animateTo(
                                            targetValue = 1f, animationSpec = tween(
                                                durationMillis = 1000, easing = FastOutSlowInEasing
                                            )
                                        )
                                    }
                                }

                                val isToday =
                                    today.year == year && today.monthValue == month && today.dayOfMonth == day

                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .scale(animatedScale)
                                        .streakModifier(
                                            showStreak = showStreakModifier,
                                            streakType = streakType,
                                            circleBg = backgroundColor,
                                            circleFg = foregroundColor,
                                            streakBandColor = foregroundColor,
                                            isToday = isToday
                                        )
                                        .clickable {
                                            weakHaptic()
                                            onDateClick(dateString)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val dayAggStatus = dayStatusMap[date]
                                    if (dayAggStatus == DayAttendanceStatus.MIXED) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .offset(y = (-3).dp)
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFFFF9800))
                                        )
                                    }

                                    val dayTextColor =
                                        if (streakType == StreakType.MIDDLE && showStreakModifier) backgroundColor else foregroundColor

                                    // Ring around the number on days with a class; dashed when
                                    // the day's classes were all cancelled in the calendar.
                                    classDays[date]?.let { classDay ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize(0.8f)
                                                .drawBehind {
                                                    val stroke = 1.5.dp.toPx()
                                                    drawCircle(
                                                        color = dayTextColor,
                                                        radius = size.minDimension / 2 - stroke / 2,
                                                        style = Stroke(
                                                            width = stroke,
                                                            pathEffect = if (classDay == ClassDay.CANCELLED) {
                                                                PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                                                            } else null
                                                        )
                                                    )
                                                }
                                        )
                                    }

                                    Text(
                                        text = "$day",
                                        color = dayTextColor,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .padding(4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMonthYearDialog) {
        MonthYearPickerDialog(
            yearDisplayed = year,
            monthDisplayed = month,
            onDismiss = { showMonthYearDialog = false },
            onConfirm = { month, year ->
                onNavigate(year, month)
            })
    }
}