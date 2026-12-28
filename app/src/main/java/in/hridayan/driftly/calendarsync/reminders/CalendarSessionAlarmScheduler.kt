package `in`.hridayan.driftly.calendarsync.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.driftly.calendarsync.data.local.CalendarSessionEntity
import `in`.hridayan.driftly.calendarsync.domain.repository.CalendarSyncRepository
import `in`.hridayan.driftly.calendarsync.domain.SessionAlarmPlanner
import `in`.hridayan.driftly.core.domain.repository.SubjectRepository
import `in`.hridayan.driftly.notification.TimetableAlarmScheduler
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import `in`.hridayan.driftly.settings.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps exact alarms set for imported classes in the next [SessionAlarmPlanner.HORIZON_MILLIS].
 * Separate from the manual timetable's alarms: own receiver, so ids can't collide. Refreshed
 * after every sync attempt, link change, boot and fired reminder; alarms no longer planned
 * (cancelled, moved, unlinked, integration off) are cancelled.
 */
@Singleton
class CalendarSessionAlarmScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val syncRepository: CalendarSyncRepository,
    private val subjectRepository: SubjectRepository,
    private val settingsRepository: SettingsRepository
) {
    private val lock = Mutex()
    private val idsSerializer = ListSerializer(Long.serializer())

    suspend fun refresh(nowMillis: Long = System.currentTimeMillis()) = lock.withLock {
        val previous = decodeIds(settingsRepository.getString(SettingsKeys.CALENDAR_SESSION_ALARM_IDS).first())

        // Empty while integration is off, so every alarm is cancelled.
        val planned = SessionAlarmPlanner.plan(
            sessions = syncRepository.getActiveScheduledSessionsBetween(
                nowMillis, nowMillis + SessionAlarmPlanner.HORIZON_MILLIS
            ),
            nowMillis = nowMillis,
            existingSubjectIds = subjectRepository.getAllSubjectsOnce().map { it.id }.toSet()
        )

        val plannedIds = planned.map { it.id }.toSet()
        (previous - plannedIds).forEach(::cancel)
        val scheduled = planned.filter(::schedule).map { it.id }

        settingsRepository.setString(
            SettingsKeys.CALENDAR_SESSION_ALARM_IDS,
            Json.encodeToString(idsSerializer, scheduled)
        )
    }

    private fun schedule(session: CalendarSessionEntity): Boolean {
        // Same rule as the manual timetable: without exact-alarm access, no reminder.
        if (!TimetableAlarmScheduler.canScheduleExactAlarms(context)) return false
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, CalendarSessionAlarmReceiver::class.java)
            .setAction(CalendarSessionAlarmReceiver.ACTION_REMIND)
            .putExtra(CalendarSessionAlarmReceiver.EXTRA_SESSION_ID, session.id)
            .putExtra(CalendarSessionAlarmReceiver.EXTRA_START_MILLIS, session.startMillis)
        val pendingIntent = PendingIntent.getBroadcast(
            context, requestCode(session.id), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, session.startMillis, pendingIntent)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun cancel(sessionId: Long) {
        val intent = Intent(context, CalendarSessionAlarmReceiver::class.java)
            .setAction(CalendarSessionAlarmReceiver.ACTION_REMIND)
        val pendingIntent = PendingIntent.getBroadcast(
            context, requestCode(sessionId), intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun requestCode(sessionId: Long): Int = (sessionId % Int.MAX_VALUE).toInt()

    private fun decodeIds(stored: String): Set<Long> =
        if (stored.isBlank()) emptySet()
        else runCatching { Json.decodeFromString(idsSerializer, stored).toSet() }.getOrDefault(emptySet())
}
