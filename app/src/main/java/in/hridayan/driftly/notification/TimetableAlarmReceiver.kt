package `in`.hridayan.driftly.notification

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import `in`.hridayan.driftly.R
import `in`.hridayan.driftly.settings.data.local.SettingsKeys
import `in`.hridayan.driftly.settings.data.local.provider.settingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * BroadcastReceiver that fires at the exact scheduled time.
 */
class TimetableAlarmReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "TimetableAlarmReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext

        val scheduleId = intent.getIntExtra("scheduleId", -1)
        val subjectId = intent.getIntExtra("subjectId", -1)
        val subjectName = intent.getStringExtra("subjectName") ?: "Unknown"
        val startTime = intent.getStringExtra("startTime") ?: ""
        val endTime = intent.getStringExtra("endTime") ?: ""
        val location = intent.getStringExtra("location")
        val type = intent.getStringExtra("type") ?: "START"
        val dayOfWeek = intent.getIntExtra("dayOfWeek", -1)

        if (scheduleId == -1 || subjectId == -1) {
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                rescheduleForNextWeek(appContext, intent)
                return
            }
        }

        if (type == "START") {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    // The user's "Timetable notifications" switch; unset means on, as before.
                    val notificationsEnabled = appContext.settingsDataStore.data.first()[
                        booleanPreferencesKey(SettingsKeys.ENABLE_TIMETABLE_NOTIFICATIONS.name)
                    ] ?: true
                    val isHoliday = `in`.hridayan.driftly.core.utils.HolidayHelper.isHolidayModeActive(appContext)
                    // Skipped if an imported calendar class replaced or cancelled it today.
                    val overridden = `in`.hridayan.driftly.calendarsync.reminders.ManualClassOverrides
                        .isOverridden(appContext, subjectId, startTime, endTime)
                    if (notificationsEnabled && !isHoliday && !overridden) {
                        showNotification(appContext, subjectId, subjectName, startTime, endTime, location, scheduleId)
                    }
                } finally {
                    rescheduleForNextWeek(appContext, intent)
                    pendingResult.finish()
                }
            }
        } else {
            rescheduleForNextWeek(appContext, intent)
        }
    }

    private fun showNotification(
        context: Context,
        subjectId: Int,
        subjectName: String,
        startTime: String,
        endTime: String,
        location: String?,
        scheduleId: Int
    ) {
        val formattedStart = `in`.hridayan.driftly.core.utils.TimeUtils.format24To12Hour(startTime)
        val formattedEnd = `in`.hridayan.driftly.core.utils.TimeUtils.format24To12Hour(endTime)
        val duration = `in`.hridayan.driftly.core.utils.TimeUtils.formatDurationCompact(
            `in`.hridayan.driftly.core.utils.TimeUtils.calculateDuration(startTime, endTime)
        )

        val message = buildString {
            append("$formattedStart - $formattedEnd ($duration)")
            if (!location.isNullOrBlank()) {
                append("\n📍 $location")
            }
        }

        val iconRes = R.drawable.ic_notifications

        `in`.hridayan.driftly.notification.helper.NotificationHelper.showNotificationWithActions(
            context = context,
            channelId = NotificationSetup.TIMETABLE_CHANNEL_ID,
            channelName = "Class Timetable",
            channelDescription = "Notifications for scheduled classes",
            notificationId = scheduleId,
            title = "Class Started: $subjectName",
            message = message,
            smallIconResId = iconRes,
            subjectId = subjectId,
            scheduleId = scheduleId,
            classDate = java.time.LocalDate.now().toString()
        )
    }

    private fun rescheduleForNextWeek(context: Context, intent: Intent) {
        val scheduleId = intent.getIntExtra("scheduleId", -1)
        val subjectId = intent.getIntExtra("subjectId", -1)
        val subjectName = intent.getStringExtra("subjectName") ?: return
        val startTime = intent.getStringExtra("startTime") ?: return
        val endTime = intent.getStringExtra("endTime") ?: return
        val location = intent.getStringExtra("location")
        val type = intent.getStringExtra("type") ?: "START"
        val dayOfWeek = intent.getIntExtra("dayOfWeek", -1)

        if (scheduleId == -1 || dayOfWeek == -1) return
        TimetableAlarmScheduler.scheduleAlarm(
            context = context,
            scheduleId = scheduleId,
            subjectId = subjectId,
            subjectName = subjectName,
            dayOfWeek = dayOfWeek,
            startTime = startTime,
            endTime = endTime,
            location = location,
            type = type
        )
    }
}
