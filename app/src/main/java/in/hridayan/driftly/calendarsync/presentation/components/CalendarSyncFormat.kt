package `in`.hridayan.driftly.calendarsync.presentation.components

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import `in`.hridayan.driftly.calendarsync.domain.EventSeries
import `in`.hridayan.driftly.calendarsync.domain.SemesterRange
import `in`.hridayan.driftly.calendarsync.domain.WeeklyPattern
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Locale- and 12/24-hour-aware text for event series. */
internal object CalendarSyncFormat {

    private const val MAX_SLOTS_SHOWN = 2

    private fun locale(context: Context): Locale =
        context.resources.configuration.locales[0] ?: Locale.getDefault()

    fun time(context: Context, time: LocalTime): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        return time.format(DateTimeFormatter.ofPattern(pattern, locale(context)))
    }

    fun dateTimeRange(context: Context, beginMillis: Long, endMillis: Long): String =
        DateUtils.formatDateRange(
            context, beginMillis, endMillis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or
                    DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL
        )

    fun shortDate(context: Context, millis: Long): String =
        DateUtils.formatDateTime(
            context, millis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL
        )

    fun semester(context: Context, range: SemesterRange): String {
        val start = range.start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val end = range.end.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        return DateUtils.formatDateRange(
            context, java.util.Formatter(StringBuilder(), locale(context)), start, end,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH,
            "UTC"
        ).toString()
    }

    /**
     * "Mon, Wed 9:10 AM – 10:05 AM · Fri 1:00 PM – 1:55 PM", or the single occurrence's date
     * and time for a one-off event. Returns the summary and how many time slots were left out.
     */
    fun pattern(context: Context, series: EventSeries, zone: ZoneId): Pair<String, Int> {
        if (!series.isRecurring) {
            val only = series.occurrences.first()
            return dateTimeRange(context, only.beginMillis, only.endMillis) to 0
        }

        val slots = WeeklyPattern.summarize(series.occurrences, zone)
        val text = slots.take(MAX_SLOTS_SHOWN).joinToString(" · ") { slot ->
            val days = slot.days.joinToString(", ") {
                it.getDisplayName(TextStyle.SHORT, locale(context))
            }
            "$days ${time(context, slot.start)} – ${time(context, slot.end)}"
        }
        return text to (slots.size - MAX_SLOTS_SHOWN).coerceAtLeast(0)
    }
}
