package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventInstance
import `in`.hridayan.driftly.calendarsync.domain.model.EventIdentity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** How a series' key was derived, from most to least reliable. */
enum class SeriesIdentitySource { ICAL_UID, SYNC_ID, TITLE }

/**
 * A recurring event series (or a one-off event) in one calendar, with its occurrences in the
 * queried window. [key] is stable across provider row-id changes whenever [identitySource] is
 * not [SeriesIdentitySource.TITLE].
 */
data class EventSeries(
    val key: String,
    val calendarId: Long,
    val title: String,
    val identitySource: SeriesIdentitySource,
    val occurrences: List<CalendarEventInstance>
) {
    val isRecurring: Boolean get() = occurrences.size > 1 || occurrences.any { it.isRecurring }

    fun nextOccurrence(nowMillis: Long): CalendarEventInstance? =
        occurrences.firstOrNull { it.endMillis > nowMillis }
}

object EventSeriesGrouper {

    private const val SEPARATOR = "\u001E"

    fun normalizeTitle(title: String): String =
        title.trim().replace(Regex("\\s+"), " ").lowercase()

    /** The calendar part of a series key, used to scope suggestions to one calendar. */
    fun calendarPart(seriesKey: String): String = seriesKey.substringBefore(SEPARATOR)

    /**
     * Groups occurrences into series. A recurrence exception (a moved or edited single
     * occurrence) joins the series of the recurring event it modifies.
     *
     * @param identities event identities keyed by provider event id; should include the
     *   recurring parents of exceptions. Missing entries fall back to weaker identities.
     * @param calendarKeys stable calendar keys keyed by provider calendar id.
     */
    fun group(
        instances: List<CalendarEventInstance>,
        identities: Map<Long, EventIdentity>,
        calendarKeys: Map<Long, String>
    ): List<EventSeries> {
        val keyed = instances.mapNotNull { instance ->
            val calendarKey = calendarKeys[instance.calendarId] ?: return@mapNotNull null
            val (identityPart, source) = seriesIdentity(instance, identities)
            Triple(calendarKey + SEPARATOR + identityPart, source, instance)
        }

        return keyed
            .groupBy { it.first }
            .map { (key, entries) ->
                val occurrences = entries.map { it.third }.sortedBy { it.beginMillis }
                EventSeries(
                    key = key,
                    calendarId = occurrences.first().calendarId,
                    title = representativeTitle(occurrences),
                    identitySource = entries.first().second,
                    occurrences = occurrences
                )
            }
            .sortedWith(compareBy<EventSeries> { normalizeTitle(it.title) }.thenBy { it.key })
    }

    private fun seriesIdentity(
        instance: CalendarEventInstance,
        identities: Map<Long, EventIdentity>
    ): Pair<String, SeriesIdentitySource> {
        val own = identities[instance.eventId]
        val parentId = instance.originalEventId ?: own?.originalEventId
        val parent = parentId?.let { identities[it] }
        val master = parent ?: own.takeIf { parentId == null }

        master?.icalUid?.takeIf { it.isNotBlank() }?.let {
            return "uid:$it" to SeriesIdentitySource.ICAL_UID
        }
        master?.syncId?.takeIf { it.isNotBlank() }?.let {
            return "sync:$it" to SeriesIdentitySource.SYNC_ID
        }
        // An exception whose parent row wasn't read still names the parent's sync id.
        own?.originalSyncId?.takeIf { parentId != null && it.isNotBlank() }?.let {
            return "sync:$it" to SeriesIdentitySource.SYNC_ID
        }
        return "title:${normalizeTitle(instance.title)}" to SeriesIdentitySource.TITLE
    }

    /** Most common title among occurrences (exceptions may be renamed); ties go to the earliest. */
    private fun representativeTitle(occurrences: List<CalendarEventInstance>): String =
        occurrences
            .groupBy { it.title.trim() }
            .maxWith(
                compareBy<Map.Entry<String, List<CalendarEventInstance>>> { it.value.size }
                    .thenByDescending { it.value.first().beginMillis }
            )
            .key
}

/** Occurrences sharing a start/end time of day, and the weekdays they fall on. */
data class WeeklySlot(
    val days: List<DayOfWeek>,
    val start: LocalTime,
    val end: LocalTime,
    val occurrenceCount: Int
)

object WeeklyPattern {
    /** Weekly time slots of [occurrences] in [zone], most frequent first. */
    fun summarize(occurrences: List<CalendarEventInstance>, zone: ZoneId): List<WeeklySlot> =
        occurrences
            .map { occurrence ->
                val start = Instant.ofEpochMilli(occurrence.beginMillis).atZone(zone)
                val end = Instant.ofEpochMilli(occurrence.endMillis).atZone(zone)
                Triple(start.dayOfWeek, start.toLocalTime(), end.toLocalTime())
            }
            .groupBy { it.second to it.third }
            .map { (times, entries) ->
                WeeklySlot(
                    days = entries.map { it.first }.distinct().sorted(),
                    start = times.first,
                    end = times.second,
                    occurrenceCount = entries.size
                )
            }
            .sortedWith(
                compareByDescending<WeeklySlot> { it.occurrenceCount }
                    .thenBy { it.days.first() }
                    .thenBy { it.start }
            )
}
