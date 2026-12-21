package `in`.hridayan.driftly.calendarsync.domain.model

/**
 * Outcome of reading the Calendar Provider. Anything other than [Success] must be treated
 * as "unknown", never as "no events": callers must not delete or cancel anything because
 * of a failed read.
 */
sealed interface CalendarReadResult<out T> {
    data class Success<T>(val data: T) : CalendarReadResult<T>

    /** READ_CALENDAR is not granted (never granted, denied, or revoked). */
    data object PermissionMissing : CalendarReadResult<Nothing>

    /** The provider returned no cursor or threw; no data could be read. */
    data object Unavailable : CalendarReadResult<Nothing>
}
