package `in`.hridayan.driftly.calendarsync.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * A user decision about one event series: map it to a subject, or exclude it.
 * [title] is kept for display and for title-based suggestions after a series is re-created
 * (for example when "this and following events" is edited in Google Calendar).
 */
@Serializable
data class SeriesMapping(
    val seriesKey: String,
    val title: String,
    val subjectId: Int? = null,
    val excluded: Boolean = false
)

/** The subject fields mapping needs, decoupled from the Room entity. */
data class SubjectRef(val id: Int, val name: String, val code: String?)

sealed interface SeriesMappingState {
    data class Mapped(val subject: SubjectRef) : SeriesMappingState
    data object Excluded : SeriesMappingState

    /** No decision yet, or the mapped subject was deleted ([subjectDeleted]). */
    data class Unmapped(
        val suggestion: SubjectRef?,
        val subjectDeleted: Boolean = false
    ) : SeriesMappingState
}

object SeriesMappings {

    private val listSerializer = ListSerializer(SeriesMapping.serializer())
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(mappings: Collection<SeriesMapping>): String =
        if (mappings.isEmpty()) "" else json.encodeToString(listSerializer, mappings.sortedBy { it.seriesKey })

    /** Blank or unreadable input yields no mappings instead of failing. */
    fun decode(stored: String): Map<String, SeriesMapping> {
        if (stored.isBlank()) return emptyMap()
        return runCatching { json.decodeFromString(listSerializer, stored) }
            .getOrDefault(emptyList())
            .associateBy { it.seriesKey }
    }

    fun mapTo(
        mappings: Map<String, SeriesMapping>,
        series: EventSeries,
        subjectId: Int
    ): Map<String, SeriesMapping> =
        mappings + (series.key to SeriesMapping(series.key, series.title, subjectId = subjectId))

    fun exclude(mappings: Map<String, SeriesMapping>, series: EventSeries): Map<String, SeriesMapping> =
        mappings + (series.key to SeriesMapping(series.key, series.title, excluded = true))

    fun clear(mappings: Map<String, SeriesMapping>, series: EventSeries): Map<String, SeriesMapping> =
        mappings - series.key

    fun resolve(
        series: EventSeries,
        mappings: Map<String, SeriesMapping>,
        subjects: List<SubjectRef>
    ): SeriesMappingState {
        val mapping = mappings[series.key]
        if (mapping?.excluded == true) return SeriesMappingState.Excluded

        val subjectsById = subjects.associateBy { it.id }
        mapping?.subjectId?.let { id ->
            subjectsById[id]?.let { return SeriesMappingState.Mapped(it) }
        }

        return SeriesMappingState.Unmapped(
            suggestion = suggest(series, mappings, subjects),
            subjectDeleted = mapping?.subjectId != null
        )
    }

    /**
     * A subject to offer for an unmapped series, or null when there is no single clear choice.
     * Suggestions are only offered; they are never applied without the user confirming.
     *
     * 1. Another series in the same calendar with the same title is already mapped.
     * 2. Exactly one subject's name or code appears in the title as whole words.
     */
    fun suggest(
        series: EventSeries,
        mappings: Map<String, SeriesMapping>,
        subjects: List<SubjectRef>
    ): SubjectRef? {
        val subjectsById = subjects.associateBy { it.id }
        val title = EventSeriesGrouper.normalizeTitle(series.title)
        val calendar = EventSeriesGrouper.calendarPart(series.key)

        val fromSiblings = mappings.values
            .filter {
                it.seriesKey != series.key &&
                        !it.excluded &&
                        EventSeriesGrouper.calendarPart(it.seriesKey) == calendar &&
                        EventSeriesGrouper.normalizeTitle(it.title) == title
            }
            .mapNotNull { it.subjectId?.let(subjectsById::get) }
            .distinct()
        if (fromSiblings.size == 1) return fromSiblings.single()
        if (fromSiblings.size > 1) return null

        val byName = subjects.filter { subject ->
            val name = EventSeriesGrouper.normalizeTitle(subject.name)
            val code = subject.code?.let(EventSeriesGrouper::normalizeTitle).orEmpty()
            name == title ||
                    (name.length >= MIN_CONTAINED_LENGTH && containsWords(title, name)) ||
                    (code.length >= MIN_CODE_LENGTH && containsWords(title, code))
        }
        return byName.singleOrNull()
    }

    private const val MIN_CONTAINED_LENGTH = 5
    private const val MIN_CODE_LENGTH = 3

    private fun containsWords(haystack: String, needle: String): Boolean =
        Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(needle) + "($|[^\\p{L}\\p{N}])")
            .containsMatchIn(haystack)
}
