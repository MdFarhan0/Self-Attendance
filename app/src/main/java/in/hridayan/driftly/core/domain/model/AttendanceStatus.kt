package `in`.hridayan.driftly.core.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class AttendanceStatus {
    PRESENT, ABSENT, UNMARKED,
    /** The class didn't take place. Not counted as attended or missed. */
    CANCELLED
}