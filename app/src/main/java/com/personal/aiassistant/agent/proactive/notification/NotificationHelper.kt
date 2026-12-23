package com.personal.aiassistant.agent.proactive.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.personal.aiassistant.MainActivity
import com.personal.aiassistant.R
import com.personal.aiassistant.agent.proactive.triggers.ReminderActionReceiver
import com.personal.aiassistant.core.database.ReminderEntity
import com.personal.aiassistant.domain.CalendarEvent
import com.personal.aiassistant.domain.ReminderRepeat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object NotificationHelper {
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_PROACTIVE = "proactive"
    const val CHANNEL_CALENDAR = "calendar"
    const val CHANNEL_BACKGROUND = "background"

    const val EXTRA_OPEN_CONVERSATION_ID = "open_conversation_id"
    const val EXTRA_OPEN_TAB = "open_tab"

    private const val REMINDER_NOTIFICATION_BASE = 10_000
    private const val CALENDAR_NOTIFICATION_BASE = 20_000

    private val timeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d 'at' HH:mm")

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val reminders = NotificationChannel(
            CHANNEL_REMINDERS,
            "Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Exact reminders you create, including AI-scheduled reminders."
            enableVibration(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
        }
        val proactive = NotificationChannel(
            CHANNEL_PROACTIVE,
            "Proactive assistant",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Background checks and assistant follow-ups."
        }
        val calendar = NotificationChannel(
            CHANNEL_CALENDAR,
            "Calendar alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Upcoming events detected from your device calendar."
        }
        val background = NotificationChannel(
            CHANNEL_BACKGROUND,
            "Background task status",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Low-priority status from background workers."
        }
        manager.createNotificationChannel(reminders)
        manager.createNotificationChannel(proactive)
        manager.createNotificationChannel(calendar)
        manager.createNotificationChannel(background)
    }

    fun canPostNotifications(context: Context): Boolean {
        val runtimeGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return runtimeGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun reminderNotificationId(reminderId: Long): Int =
        REMINDER_NOTIFICATION_BASE + (reminderId % 5_000_000L).toInt()

    fun showReminderNotification(context: Context, reminder: ReminderEntity) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return
        // markTriggered() records the occurrence that just fired in triggerAt, while
        // nextTriggerAt already points at the following occurrence for repeating reminders.
        val whenMillis = reminder.triggerAt
        val whenText = Instant.ofEpochMilli(whenMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
        val repeatText = repeatLabel(reminder.repeatRule)
        val body = buildString {
            if (reminder.notes.isNotBlank()) append(reminder.notes).append("\n")
            append(whenText)
            if (repeatText.isNotEmpty()) append(" · ").append(repeatText)
        }
        val openIntent = openAppIntent(
            context = context,
            conversationId = reminder.conversationId,
            tab = null,
            requestCode = reminderNotificationId(reminder.id)
        )
        val completeIntent = actionIntent(
            context, reminder.id, ReminderActionReceiver.ACTION_COMPLETE_REMINDER
        )
        val snoozeIntent = actionIntent(
            context, reminder.id, ReminderActionReceiver.ACTION_SNOOZE_REMINDER
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("⏰ ${reminder.title}")
            .setContentText(body.replace("\n", " · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .addAction(0, "Complete", completeIntent)
            .addAction(0, "Snooze 10m", snoozeIntent)
            .build()
        NotificationManagerCompat.from(context).notify(reminderNotificationId(reminder.id), notification)
    }

    fun cancelReminderNotification(context: Context, reminderId: Long) {
        NotificationManagerCompat.from(context).cancel(reminderNotificationId(reminderId))
    }

    fun showCalendarNotification(context: Context, event: CalendarEvent) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return
        val whenText = Instant.ofEpochMilli(event.startMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
        val openIntent = openAppIntent(
            context = context,
            conversationId = null,
            tab = "calendar",
            requestCode = CALENDAR_NOTIFICATION_BASE + (event.id % 5_000_000L).toInt()
        )
        val text = buildString {
            append("Starts at $whenText")
            if (event.location.isNotBlank()) append(" · ${event.location}")
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_CALENDAR)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("📅 ${event.title}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        NotificationManagerCompat.from(context).notify(
            CALENDAR_NOTIFICATION_BASE + (event.id % 5_000_000L).toInt(),
            notification
        )
    }

    private fun repeatLabel(rule: String): String = when (rule) {
        ReminderRepeat.DAILY -> "Repeats daily"
        ReminderRepeat.WEEKLY -> "Repeats weekly"
        ReminderRepeat.MONTHLY -> "Repeats monthly"
        else -> ""
    }

    private fun openAppIntent(
        context: Context,
        conversationId: Long?,
        tab: String?,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (conversationId != null) putExtra(EXTRA_OPEN_CONVERSATION_ID, conversationId)
            if (tab != null) putExtra(EXTRA_OPEN_TAB, tab)
            data = Uri.parse("pulse-assistant://open/$requestCode")
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionIntent(context: Context, reminderId: Long, action: String): PendingIntent {
        val suffix = if (action == ReminderActionReceiver.ACTION_SNOOZE_REMINDER) "snooze" else "complete"
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("pulse-assistant://reminder-action/$reminderId/$suffix")
            putExtra(ReminderActionReceiver.EXTRA_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            (reminderId.toString() + suffix).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
