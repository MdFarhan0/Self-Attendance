package `in`.hridayan.driftly.calendarsync.domain

import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Persisted identity of selected calendars.
 *
 * Provider row ids are device-local and can change after an account re-sync, so a selection
 * is stored as stable keys built from the owning account and the calendar's sync id (falling
 * back to its internal name), and resolved to the current row ids on every read.
 */
object CalendarSelection {

    private const val SEPARATOR = "\u001F"
    private val keyListSerializer = ListSerializer(String.serializer())

    fun stableKey(
        accountType: String,
        accountName: String,
        syncId: String?,
        internalName: String?,
        rowId: Long
    ): String {
        val identity = when {
            !syncId.isNullOrBlank() -> "sync:$syncId"
            !internalName.isNullOrBlank() -> "name:$internalName"
            else -> "id:$rowId"
        }
        return listOf(accountType, accountName, identity).joinToString(SEPARATOR)
    }

    fun encode(keys: Set<String>): String =
        if (keys.isEmpty()) "" else Json.encodeToString(keyListSerializer, keys.sorted())

    /** Returns an empty set for blank or unreadable input rather than failing. */
    fun decode(stored: String): Set<String> {
        if (stored.isBlank()) return emptySet()
        return runCatching { Json.decodeFromString(keyListSerializer, stored).toSet() }
            .getOrDefault(emptySet())
    }

    /** Current provider ids of the selected calendars that still exist on the device. */
    fun resolveIds(calendars: List<DeviceCalendar>, selectedKeys: Set<String>): Set<Long> =
        calendars.filter { it.stableKey in selectedKeys }.map { it.id }.toSet()

    /**
     * Ids of the selected calendars that sync can rely on. A calendar whose sync is turned off on
     * the device may have had its events removed or left stale, so reading it would make its
     * classes look cancelled; its stored classes are left as they are, as for a missing calendar.
     */
    fun resolveSyncableIds(calendars: List<DeviceCalendar>, selectedKeys: Set<String>): Set<Long> =
        calendars.filter { it.stableKey in selectedKeys && it.isSyncedToDevice }.map { it.id }.toSet()

    /** Selected keys whose calendar is no longer on the device (removed or account signed out). */
    fun missingKeys(calendars: List<DeviceCalendar>, selectedKeys: Set<String>): Set<String> =
        selectedKeys - calendars.map { it.stableKey }.toSet()
}
