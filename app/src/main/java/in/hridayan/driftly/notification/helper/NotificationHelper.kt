package `in`.hridayan.driftly.notification.helper

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import `in`.hridayan.driftly.MainActivity
import `in`.hridayan.driftly.R

object NotificationHelper {

    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    fun showNotification(
        context: Context,
        channelId: String,
        channelName: String,
        channelDescription: String,
        notificationId: Int,
        title: String,
        message: String,
        @DrawableRes smallIconResId: Int,
        priority: Int = NotificationCompat.PRIORITY_DEFAULT
    ) {
        createNotificationChannel(context, channelId, channelName, channelDescription)

        val notificationSmallIcon =
            if (smallIconResId == 0) R.drawable.ic_check_circle else smallIconResId

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(notificationSmallIcon)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    fun showNotificationWithActions(
        context: Context,
        channelId: String,
        channelName: String,
        channelDescription: String,
        notificationId: Int,
        title: String,
        message: String,
        @DrawableRes smallIconResId: Int,
        subjectId: Int,
        scheduleId: Int,
        priority: Int = NotificationCompat.PRIORITY_HIGH,
        /** Date of the class ("yyyy-MM-dd"), so a late tap still marks the right day. */
        classDate: String? = null
    ) {
        createNotificationChannel(context, channelId, channelName, channelDescription)

        val notificationSmallIcon =
            if (smallIconResId == 0) R.drawable.ic_check_circle else smallIconResId

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Create action intents for Attended and Missed
        val attendedIntent = Intent(context, `in`.hridayan.driftly.notification.AttendanceActionReceiver::class.java).apply {
            putExtra("subjectId", subjectId)
            putExtra("notificationId", scheduleId)
            putExtra("action", "ATTENDED")
            putExtra("date", classDate)
        }
        val attendedPendingIntent = PendingIntent.getBroadcast(
            context,
            scheduleId * 10 + 1,
            attendedIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val missedIntent = Intent(context, `in`.hridayan.driftly.notification.AttendanceActionReceiver::class.java).apply {
            putExtra("subjectId", subjectId)
            putExtra("notificationId", scheduleId)
            putExtra("action", "MISSED")
            putExtra("date", classDate)
        }
        val missedPendingIntent = PendingIntent.getBroadcast(
            context,
            scheduleId * 10 + 2,
            missedIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val cancelledIntent = Intent(context, `in`.hridayan.driftly.notification.AttendanceActionReceiver::class.java).apply {
            putExtra("subjectId", subjectId)
            putExtra("notificationId", scheduleId)
            putExtra("action", "CANCELLED")
            putExtra("date", classDate)
        }
        val cancelledPendingIntent = PendingIntent.getBroadcast(
            context,
            scheduleId * 10 + 3,
            cancelledIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(notificationSmallIcon)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(priority)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_input_add, context.getString(R.string.present), attendedPendingIntent)
            .addAction(android.R.drawable.ic_delete, context.getString(R.string.absent), missedPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, context.getString(R.string.cancelled), cancelledPendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    private fun createNotificationChannel(
        context: Context,
        channelId: String,
        name: String,
        descriptionText: String
    ) {
        val importance = NotificationManager.IMPORTANCE_HIGH
        val channel = NotificationChannel(channelId, name, importance).apply {
            description = descriptionText
        }
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
    }
}