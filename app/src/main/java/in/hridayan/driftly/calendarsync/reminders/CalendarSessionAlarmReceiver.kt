package `in`.hridayan.driftly.calendarsync.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import `in`.hridayan.driftly.R
import `in`.hridayan.driftly.calendarsync.domain.SessionAlarmPlanner
import `in`.hridayan.driftly.calendarsync.work.CalendarSyncEntryPoint
import `in`.hridayan.driftly.calendarsync.work.CalendarSyncScheduler
import `in`.hridayan.driftly.core.utils.HolidayHelper
import `in`.hridayan.driftly.core.utils.TimeUtils
import `in`.hridayan.driftly.notification.NotificationSetup
import `in`.hridayan.driftly.notification.helper.NotificationHelper
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Shows the reminder for an imported class. Before showing it, re-reads the class from the
 * database: a class that was cancelled, moved, unlinked or whose subject was deleted gets no
 * reminder. Also re-arms imported-class reminders and sync after a reboot or app update.
 */
class CalendarSessionAlarmReceiver : BroadcastReceiver() {

    // POST_NOTIFICATIONS is checked in canPostNotifications() before showing anything.
    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // Alarms are cleared by a reboot; the sync worker refreshes them.
                CalendarSyncScheduler.enqueueSync(appContext)
                return
            }
            ACTION_REMIND -> Unit
            else -> return
        }

        val sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1)
        val startMillis = intent.getLongExtra(EXTRA_START_MILLIS, -1)
        if (sessionId < 0) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val entryPoint = EntryPointAccessors.fromApplication(appContext, CalendarSyncEntryPoint::class.java)
            try {
                val settings = entryPoint.settingsRepository()
                val enabled = settings.getBoolean(SettingsKeys.CALENDAR_INTEGRATION_ENABLED).first() &&
                    settings.getBoolean(SettingsKeys.ENABLE_TIMETABLE_NOTIFICATIONS).first()
                val session = entryPoint.calendarSyncDao().getSessionById(sessionId)
                val subject = session?.let { entryPoint.subjectRepository().getSubjectById(it.subjectId).first() }

                val shouldShow = enabled &&
                    session != null && subject != null &&
                    !session.cancelled &&
                    session.startMillis == startMillis &&
                    canPostNotifications(appContext) &&
                    !HolidayHelper.isHolidayModeActive(appContext)

                if (shouldShow) {
                    val duration = TimeUtils.formatDurationCompact(
                        TimeUtils.calculateDuration(session.startTime, session.endTime)
                    )
                    val message = buildString {
                        append("${TimeUtils.format24To12Hour(session.startTime)} - ")
                        append("${TimeUtils.format24To12Hour(session.endTime)} ($duration)")
                        if (!session.location.isNullOrBlank()) append("\n📍 ${session.location}")
                    }
                    val notificationId = SessionAlarmPlanner.notificationId(session.id)
                    NotificationHelper.showNotificationWithActions(
                        context = appContext,
                        channelId = NotificationSetup.TIMETABLE_CHANNEL_ID,
                        channelName = "Class Timetable",
                        channelDescription = "Notifications for scheduled classes",
                        notificationId = notificationId,
                        title = "Class Started: ${subject.subject}",
                        message = message,
                        smallIconResId = R.drawable.ic_notifications,
                        subjectId = subject.id,
                        scheduleId = notificationId,
                        classDate = session.date
                    )
                }
            } finally {
                // Keep the next 7 days of reminders set.
                runCatching { entryPoint.alarmScheduler().refresh() }
                pendingResult.finish()
            }
        }
    }

    private fun canPostNotifications(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        const val ACTION_REMIND = "in.hridayan.driftly.calendarsync.REMIND"
        const val EXTRA_SESSION_ID = "sessionId"
        const val EXTRA_START_MILLIS = "startMillis"
    }
}
