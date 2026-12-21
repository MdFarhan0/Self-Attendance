package `in`.hridayan.driftly.calendarsync.domain.model

import kotlinx.serialization.Serializable

enum class SyncFailure { NOT_ENABLED, PERMISSION_MISSING, CALENDAR_UNAVAILABLE }

/** Outcome of the most recent sync attempts. Stored as app state, not as a user setting. */
@Serializable
data class CalendarSyncStatus(
    val lastSuccessMillis: Long? = null,
    val lastAttemptMillis: Long? = null,
    /** Why the latest attempt failed, or null if it succeeded. */
    val lastFailure: SyncFailure? = null
)
