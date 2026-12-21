package `in`.hridayan.driftly.calendarsync.domain.model

/**
 * A calendar available through Android's Calendar Provider on this device.
 *
 * [id] is the provider's row id: it is device-local and may change when an account is
 * re-synced, so it must not be persisted. Persist [stableKey] instead.
 */
data class DeviceCalendar(
    val id: Long,
    val stableKey: String,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val color: Int?,
    val isSyncedToDevice: Boolean,
    val isVisible: Boolean
)
