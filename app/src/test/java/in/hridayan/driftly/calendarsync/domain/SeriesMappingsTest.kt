package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.TestEvents.identity
import `in`.hridayan.driftly.calendarsync.domain.TestEvents.weeklyLecture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesMappingsTest {

    private val calendars = mapOf(1L to "cal-semester", 2L to "cal-other")

    private val complexAnalysis = SubjectRef(1, "Complex Analysis", "MATH 4552")
    private val neuralNetworks = SubjectRef(2, "Neural Networks", null)
    private val mechanics = SubjectRef(3, "Intermediate Mechanics II", null)
    private val subjects = listOf(complexAnalysis, neuralNetworks, mechanics)

    private fun series(eventId: Long, title: String, syncId: String, calendarId: Long = 1) =
        EventSeriesGrouper.group(
            weeklyLecture(eventId, title, 1, calendarId),
            mapOf(eventId to identity(eventId, syncId = syncId)),
            calendars
        ).single()

    private val lecture = series(10, "MATH 4552 Lecture", "lec")
    private val recitation = series(20, "MATH 4552 Recitation", "rec")

    @Test
    fun encodeDecodeRoundTrips() {
        val mappings = SeriesMappings.exclude(
            SeriesMappings.mapTo(emptyMap(), lecture, complexAnalysis.id), recitation
        )
        assertEquals(mappings, SeriesMappings.decode(SeriesMappings.encode(mappings.values)))
    }

    @Test
    fun decodeToleratesBlankAndCorruptInput() {
        assertTrue(SeriesMappings.decode("").isEmpty())
        assertTrue(SeriesMappings.decode("{broken").isEmpty())
    }

    @Test
    fun lectureAndRecitationCanMapToTheSameSubject() {
        var mappings = SeriesMappings.mapTo(emptyMap(), lecture, complexAnalysis.id)
        mappings = SeriesMappings.mapTo(mappings, recitation, complexAnalysis.id)
        assertEquals(SeriesMappingState.Mapped(complexAnalysis), SeriesMappings.resolve(lecture, mappings, subjects))
        assertEquals(SeriesMappingState.Mapped(complexAnalysis), SeriesMappings.resolve(recitation, mappings, subjects))
    }

    @Test
    fun excludeAndClear() {
        val excluded = SeriesMappings.exclude(emptyMap(), lecture)
        assertEquals(SeriesMappingState.Excluded, SeriesMappings.resolve(lecture, excluded, subjects))
        val cleared = SeriesMappings.clear(excluded, lecture)
        assertTrue(SeriesMappings.resolve(lecture, cleared, subjects) is SeriesMappingState.Unmapped)
    }

    @Test
    fun deletedSubjectShowsAsUnmappedWithoutLosingTheMapping() {
        val mappings = SeriesMappings.mapTo(emptyMap(), lecture, subjectId = 999)
        val state = SeriesMappings.resolve(lecture, mappings, subjects)
        assertEquals(true, (state as SeriesMappingState.Unmapped).subjectDeleted)
        assertEquals(999, mappings[lecture.key]?.subjectId)
    }

    @Test
    fun suggestsBySubjectCodeInTitle() {
        assertEquals(complexAnalysis, SeriesMappings.suggest(lecture, emptyMap(), subjects))
    }

    @Test
    fun suggestsByExactOrContainedSubjectName() {
        assertEquals(mechanics, SeriesMappings.suggest(series(30, "Intermediate Mechanics II", "m"), emptyMap(), subjects))
        assertEquals(neuralNetworks, SeriesMappings.suggest(series(40, "CSE Neural Networks", "n"), emptyMap(), subjects))
    }

    @Test
    fun doesNotSuggestOnPartialWordMatch() {
        val lab = SubjectRef(5, "Physics", null)
        assertNull(SeriesMappings.suggest(series(50, "Astrophysics Seminar", "a"), emptyMap(), listOf(lab)))
    }

    @Test
    fun noSuggestionWhenAmbiguous() {
        val twoMatches = listOf(SubjectRef(1, "Analysis", "MATH 4552"), SubjectRef(2, "Lecture Skills", "Lecture"))
        assertNull(SeriesMappings.suggest(lecture, emptyMap(), twoMatches))
    }

    @Test
    fun suggestsFromSameTitledMappedSeriesInSameCalendar() {
        // "This and following" edits in Google Calendar create a new series with the same title.
        val oldSeries = series(10, "Office Hours", "old")
        val newSeries = series(11, "Office Hours", "new")
        val mappings = SeriesMappings.mapTo(emptyMap(), oldSeries, neuralNetworks.id)
        assertEquals(neuralNetworks, SeriesMappings.suggest(newSeries, mappings, subjects))
    }

    @Test
    fun siblingSuggestionIsScopedToTheCalendar() {
        val other = series(10, "Office Hours", "old", calendarId = 2)
        val mine = series(11, "Office Hours", "new", calendarId = 1)
        val mappings = SeriesMappings.mapTo(emptyMap(), other, neuralNetworks.id)
        assertNull(SeriesMappings.suggest(mine, mappings, subjects))
    }

    @Test
    fun suggestionIsNeverAppliedAutomatically() {
        val state = SeriesMappings.resolve(lecture, emptyMap(), subjects)
        assertEquals(SeriesMappingState.Unmapped(suggestion = complexAnalysis), state)
    }
}
