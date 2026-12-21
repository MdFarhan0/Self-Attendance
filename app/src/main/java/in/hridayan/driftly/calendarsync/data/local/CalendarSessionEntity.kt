package `in`.hridayan.driftly.calendarsync.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One dated class imported from a linked calendar event series. Kept apart from the manual
 * weekly timetable (`class_schedules`), which calendar sync never modifies.
 *
 * A session is identified by [seriesKey] plus [occurrenceKey] (normally the occurrence's
 * originally scheduled start), so an occurrence moved in the calendar is updated in place.
 * A future session that disappears from a complete calendar read is marked [cancelled]
 * rather than deleted. [date], [startTime] and [endTime] are local ("yyyy-MM-dd", "HH:mm")
 * in the device time zone at sync time; [startMillis] and [endMillis] are exact.
 * [importedAtMillis] is when the session was first stored; automatic attendance marking only
 * uses sessions that ended after they were imported, so linking a series never backfills marks.
 * [confirmedAtMillis] is when a complete calendar read first confirmed the session's final
 * state (held or cancelled) after it ended; 0 until then. Automatic marking waits for it, so it
 * never marks a class from data that wasn't re-read after the class ended.
 */
@Entity(
    tableName = "calendar_sessions",
    indices = [
        Index(value = ["seriesKey", "occurrenceKey"], unique = true),
        Index(value = ["date"])
    ]
)
data class CalendarSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val seriesKey: String,
    val occurrenceKey: String,
    val subjectId: Int,
    val title: String,
    val location: String? = null,
    val startMillis: Long,
    val endMillis: Long,
    val date: String,
    val startTime: String,
    val endTime: String,
    val cancelled: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val importedAtMillis: Long = 0,
    @ColumnInfo(defaultValue = "0")
    val confirmedAtMillis: Long = 0
)
