package `in`.hridayan.driftly.calendarsync.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import `in`.hridayan.driftly.calendarsync.domain.SeriesMapping
import kotlinx.serialization.Serializable

/**
 * The user's decision for one calendar event series: linked to a subject, or excluded.
 * [subjectId] deliberately has no foreign key, so deleting a subject leaves the link in place
 * and the settings page can say the linked subject was deleted.
 */
@Serializable
@Entity(tableName = "calendar_series_links")
data class CalendarSeriesLinkEntity(
    @PrimaryKey val seriesKey: String,
    val title: String,
    val subjectId: Int? = null,
    val excluded: Boolean = false
) {
    fun toDomain() = SeriesMapping(seriesKey, title, subjectId, excluded)

    companion object {
        fun from(mapping: SeriesMapping) = CalendarSeriesLinkEntity(
            seriesKey = mapping.seriesKey,
            title = mapping.title,
            subjectId = mapping.subjectId,
            excluded = mapping.excluded
        )
    }
}
