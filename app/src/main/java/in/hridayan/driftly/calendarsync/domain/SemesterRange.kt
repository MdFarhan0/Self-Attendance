package `in`.hridayan.driftly.calendarsync.domain

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Inclusive date range of a semester. Classes are only read (and later imported) within it. */
data class SemesterRange(val start: LocalDate, val end: LocalDate) {
    val lengthInDays: Long get() = ChronoUnit.DAYS.between(start, end) + 1
}

object SemesterRanges {

    /** Upper bound on the range, to keep provider queries bounded. */
    const val MAX_DAYS = 400L

    private const val SEPARATOR = "/"

    fun isValid(range: SemesterRange): Boolean =
        !range.end.isBefore(range.start) && range.lengthInDays <= MAX_DAYS

    fun encode(range: SemesterRange?): String =
        if (range == null) "" else "${range.start}$SEPARATOR${range.end}"

    /** Null for blank, unreadable or invalid input, which means "no semester set". */
    fun decode(stored: String): SemesterRange? {
        if (stored.isBlank()) return null
        val parts = stored.split(SEPARATOR)
        if (parts.size != 2) return null
        return runCatching { SemesterRange(LocalDate.parse(parts[0]), LocalDate.parse(parts[1])) }
            .getOrNull()
            ?.takeIf(::isValid)
    }

    /** From local midnight at the start through local midnight after the last day. */
    fun window(range: SemesterRange, zone: ZoneId): PreviewWindow = PreviewWindow(
        startMillis = range.start.atStartOfDay(zone).toInstant().toEpochMilli(),
        endMillis = range.end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    )
}
