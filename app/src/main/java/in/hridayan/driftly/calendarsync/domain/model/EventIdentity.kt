package `in`.hridayan.driftly.calendarsync.domain.model

/**
 * Identifiers of an event row that survive beyond this device's provider row ids.
 * Any of them may be null: providers differ, and some columns may not be readable.
 */
data class EventIdentity(
    val eventId: Long,
    /** iCalendar UID (CalendarContract.Events.UID_2445). */
    val icalUid: String?,
    /** Sync adapter's id for the event (for Google, the Google event id). */
    val syncId: String?,
    /** For a recurrence exception: the sync id of the recurring event it modifies. */
    val originalSyncId: String?,
    /** For a recurrence exception: the provider row id of the recurring event it modifies. */
    val originalEventId: Long?
)
