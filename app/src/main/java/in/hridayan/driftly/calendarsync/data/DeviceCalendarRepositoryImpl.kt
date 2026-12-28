package `in`.hridayan.driftly.calendarsync.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.driftly.calendarsync.domain.CalendarSelection
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventInstance
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarEventStatus
import `in`.hridayan.driftly.calendarsync.domain.model.CalendarReadResult
import `in`.hridayan.driftly.calendarsync.domain.model.DeviceCalendar
import `in`.hridayan.driftly.calendarsync.domain.model.EventIdentity
import `in`.hridayan.driftly.calendarsync.domain.repository.DeviceCalendarRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Reads calendars and event occurrences through the Calendar Provider (CalendarContract).
 * Read-only by design: this class only ever calls ContentResolver.query.
 * Calendar content is never logged.
 */
class DeviceCalendarRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context
) : DeviceCalendarRepository {

    override fun hasReadPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
                PackageManager.PERMISSION_GRANTED

    override suspend fun getCalendars(): CalendarReadResult<List<DeviceCalendar>> =
        readSafely {
            context.contentResolver.query(
                Calendars.CONTENT_URI,
                CALENDAR_PROJECTION,
                null,
                null,
                null
            )?.use { cursor ->
                val calendars = buildList {
                    while (cursor.moveToNext()) add(cursor.toDeviceCalendar())
                }
                CalendarReadResult.Success(
                    calendars.sortedWith(
                        compareBy<DeviceCalendar> { it.accountName.lowercase() }
                            .thenBy { it.displayName.lowercase() }
                    )
                )
            } ?: CalendarReadResult.Unavailable
        }

    override suspend fun getInstances(
        calendarIds: Set<Long>,
        startMillis: Long,
        endMillis: Long
    ): CalendarReadResult<List<CalendarEventInstance>> {
        if (calendarIds.isEmpty() || endMillis <= startMillis) {
            return CalendarReadResult.Success(emptyList())
        }

        return readSafely {
            val uri = Instances.CONTENT_URI.buildUpon().also {
                ContentUris.appendId(it, startMillis)
                ContentUris.appendId(it, endMillis)
            }.build()

            val ids = calendarIds.toList()
            val selection = "${Instances.CALENDAR_ID} IN (${ids.joinToString(",") { "?" }})"

            context.contentResolver.query(
                uri,
                INSTANCE_PROJECTION,
                selection,
                ids.map { it.toString() }.toTypedArray(),
                "${Instances.BEGIN} ASC"
            )?.use { cursor ->
                CalendarReadResult.Success(
                    buildList { while (cursor.moveToNext()) add(cursor.toEventInstance()) }
                )
            } ?: CalendarReadResult.Unavailable
        }
    }

    override suspend fun getEventIdentities(
        eventIds: Set<Long>
    ): CalendarReadResult<Map<Long, EventIdentity>> {
        if (eventIds.isEmpty()) return CalendarReadResult.Success(emptyMap())

        return readSafely {
            val identities = mutableMapOf<Long, EventIdentity>()
            for (chunk in eventIds.chunked(MAX_SQL_ARGS)) {
                val rows = queryIdentities(chunk, IDENTITY_PROJECTION)
                    ?: queryIdentitiesWithoutSyncColumns(chunk)
                    ?: return@readSafely CalendarReadResult.Unavailable
                rows.forEach { identities[it.eventId] = it }
            }
            CalendarReadResult.Success(identities)
        }
    }

    /** Some providers may refuse sync columns to non-sync-adapter apps; fall back without them. */
    private fun queryIdentitiesWithoutSyncColumns(ids: List<Long>): List<EventIdentity>? =
        queryIdentities(ids, MINIMAL_IDENTITY_PROJECTION)

    private fun queryIdentities(ids: List<Long>, projection: Array<String>): List<EventIdentity>? {
        val cursor = try {
            context.contentResolver.query(
                Events.CONTENT_URI,
                projection,
                "${Events._ID} IN (${ids.joinToString(",") { "?" }})",
                ids.map { it.toString() }.toTypedArray(),
                null
            )
        } catch (e: SecurityException) {
            if (projection === MINIMAL_IDENTITY_PROJECTION) throw e else return null
        } catch (_: IllegalArgumentException) {
            return null
        } ?: return null

        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    add(
                        EventIdentity(
                            eventId = it.getLong(it.getColumnIndexOrThrow(Events._ID)),
                            icalUid = it.stringOrNull(Events.UID_2445)?.takeIf(String::isNotBlank),
                            syncId = it.stringOrNull(Events._SYNC_ID)?.takeIf(String::isNotBlank),
                            originalSyncId = it.stringOrNull(Events.ORIGINAL_SYNC_ID)?.takeIf(String::isNotBlank),
                            originalEventId = it.longOrNull(Events.ORIGINAL_ID)
                        )
                    )
                }
            }
        }
    }

    private suspend fun <T> readSafely(
        block: () -> CalendarReadResult<T>
    ): CalendarReadResult<T> = withContext(Dispatchers.IO) {
        if (!hasReadPermission()) return@withContext CalendarReadResult.PermissionMissing
        try {
            block()
        } catch (_: SecurityException) {
            CalendarReadResult.PermissionMissing
        } catch (_: Exception) {
            CalendarReadResult.Unavailable
        }
    }

    private fun Cursor.toDeviceCalendar(): DeviceCalendar {
        val id = getLong(getColumnIndexOrThrow(Calendars._ID))
        val accountName = stringOrNull(Calendars.ACCOUNT_NAME).orEmpty()
        val accountType = stringOrNull(Calendars.ACCOUNT_TYPE).orEmpty()
        val internalName = stringOrNull(Calendars.NAME)
        val displayName = stringOrNull(Calendars.CALENDAR_DISPLAY_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: internalName
            ?: accountName

        return DeviceCalendar(
            id = id,
            stableKey = CalendarSelection.stableKey(
                accountType = accountType,
                accountName = accountName,
                syncId = stringOrNull(Calendars._SYNC_ID),
                internalName = internalName,
                rowId = id
            ),
            displayName = displayName,
            accountName = accountName,
            accountType = accountType,
            color = intOrNull(Calendars.CALENDAR_COLOR),
            isSyncedToDevice = intOrNull(Calendars.SYNC_EVENTS) != 0,
            isVisible = intOrNull(Calendars.VISIBLE) != 0
        )
    }

    private fun Cursor.toEventInstance(): CalendarEventInstance {
        val originalEventId = longOrNull(Instances.ORIGINAL_ID)
        val isRecurring = !stringOrNull(Instances.RRULE).isNullOrBlank() ||
                !stringOrNull(Instances.RDATE).isNullOrBlank() ||
                originalEventId != null

        return CalendarEventInstance(
            eventId = getLong(getColumnIndexOrThrow(Instances.EVENT_ID)),
            calendarId = getLong(getColumnIndexOrThrow(Instances.CALENDAR_ID)),
            title = stringOrNull(Instances.TITLE).orEmpty(),
            beginMillis = getLong(getColumnIndexOrThrow(Instances.BEGIN)),
            endMillis = getLong(getColumnIndexOrThrow(Instances.END)),
            isAllDay = intOrNull(Instances.ALL_DAY) == 1,
            eventTimeZone = stringOrNull(Instances.EVENT_TIMEZONE),
            location = stringOrNull(Instances.EVENT_LOCATION)?.takeIf { it.isNotBlank() },
            status = CalendarEventStatus.fromProviderValue(intOrNull(Instances.STATUS)),
            isRecurring = isRecurring,
            originalEventId = originalEventId,
            originalInstanceTimeMillis = longOrNull(Instances.ORIGINAL_INSTANCE_TIME)
        )
    }

    private fun Cursor.stringOrNull(column: String): String? {
        val index = getColumnIndex(column)
        return if (index < 0 || isNull(index)) null else getString(index)
    }

    private fun Cursor.intOrNull(column: String): Int? {
        val index = getColumnIndex(column)
        return if (index < 0 || isNull(index)) null else getInt(index)
    }

    private fun Cursor.longOrNull(column: String): Long? {
        val index = getColumnIndex(column)
        return if (index < 0 || isNull(index)) null else getLong(index)
    }

    private companion object {
        val CALENDAR_PROJECTION = arrayOf(
            Calendars._ID,
            Calendars.CALENDAR_DISPLAY_NAME,
            Calendars.NAME,
            Calendars.ACCOUNT_NAME,
            Calendars.ACCOUNT_TYPE,
            Calendars.CALENDAR_COLOR,
            Calendars.SYNC_EVENTS,
            Calendars.VISIBLE,
            Calendars._SYNC_ID
        )

        val INSTANCE_PROJECTION = arrayOf(
            Instances.EVENT_ID,
            Instances.CALENDAR_ID,
            Instances.TITLE,
            Instances.BEGIN,
            Instances.END,
            Instances.ALL_DAY,
            Instances.EVENT_TIMEZONE,
            Instances.EVENT_LOCATION,
            Instances.STATUS,
            Instances.RRULE,
            Instances.RDATE,
            Instances.ORIGINAL_ID,
            Instances.ORIGINAL_INSTANCE_TIME
        )

        val IDENTITY_PROJECTION = arrayOf(
            Events._ID,
            Events.UID_2445,
            Events._SYNC_ID,
            Events.ORIGINAL_SYNC_ID,
            Events.ORIGINAL_ID
        )

        val MINIMAL_IDENTITY_PROJECTION = arrayOf(
            Events._ID,
            Events.ORIGINAL_ID
        )

        /** Stays well under SQLite's bound-parameter limit. */
        const val MAX_SQL_ARGS = 500
    }
}
