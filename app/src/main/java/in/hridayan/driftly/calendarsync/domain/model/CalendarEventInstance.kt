package `in`.hridayan.driftly.calendarsync.domain.model

/**
 * One occurrence of a calendar event, as expanded by CalendarContract.Instances.
 * Recurring events produce one instance per occurrence; recurrence exceptions are
 * already applied by the provider.
 */
data class CalendarEventInstance(
    val eventId: Long,
    val calendarId: Long,
    val title: String,
    val beginMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean,
    val eventTimeZone: String?,
    val location: String?,
    val status: CalendarEventStatus,
    val isRecurring: Boolean,
    /** Event id of the recurring series this instance overrides, if it is an exception. */
    val originalEventId: Long?,
    /** Originally scheduled start of the overridden occurrence, if this is an exception. */
    val originalInstanceTimeMillis: Long?
)

enum class CalendarEventStatus {
    TENTATIVE, CONFIRMED, CANCELLED, UNKNOWN;

    companion object {
        /** Maps CalendarContract.Events.STATUS_* values (0, 1, 2). */
        fun fromProviderValue(value: Int?): CalendarEventStatus = when (value) {
            0 -> TENTATIVE
            1 -> CONFIRMED
            2 -> CANCELLED
            else -> UNKNOWN
        }
    }
}
