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
import com.personal.aiassistant.agent.proactive.guard.ProactiveGuardService
import com.personal.aiassistant.agent.proactive.triggers.ReminderActionReceiver
import com.personal.aiassistant.agent.proactive.triggers.WatchActionReceiver
import com.personal.aiassistant.core.database.ReminderEntity
import com.personal.aiassistant.core.database.WatchEntity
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
    const val CHANNEL_LIVE = "live_updates"
    const val CHANNEL_GUARD = "background_guard"
    const val GUARD_NOTIFICATION_ID = 9901

    const val EXTRA_OPEN_CONVERSATION_ID = "open_conversation_id"
    const val EXTRA_OPEN_TAB = "open_tab"

    private const val REMINDER_NOTIFICATION_BASE = 10_000
    private const val CALENDAR_NOTIFICATION_BASE = 20_000
    private const val LIVE_WATCH_BASE = 30_000
    private const val WATCH_EVENT_BASE = 40_000
    private const val WATCH_UPDATE_BASE = 50_000

    private val timeFormatter = DateTimeFormatter.ofPattern("M月d日 EEE HH:mm", java.util.Locale.CHINA)

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val reminders = NotificationChannel(
            CHANNEL_REMINDERS,
            "提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "你创建的提醒以及 AI 安排的提醒。"
            enableVibration(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
        }
        val proactive = NotificationChannel(
            CHANNEL_PROACTIVE,
            "主动助理",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "后台检查与助理主动跟进。"
        }
        val calendar = NotificationChannel(
            CHANNEL_CALENDAR,
            "日历提醒",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "从设备日历检测到的即将开始的日程。"
        }
        val background = NotificationChannel(
            CHANNEL_BACKGROUND,
            "后台任务状态",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "后台任务的低优先级状态通知。"
        }
        val live = NotificationChannel(
            CHANNEL_LIVE,
            "实况提醒",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "正在关注的活动的常驻实况提醒（只用于少数重要关注项，不会把所有通知都放进来）。"
            setShowBadge(false)
            setSound(null, null)
        }
        val guard = NotificationChannel(
            CHANNEL_GUARD,
            "后台守护",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "保持 Pulse 在后台存活，划掉最近任务后仍尽量准时触发提醒（可随时在设置中关闭）。"
            setShowBadge(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(reminders)
        manager.createNotificationChannel(proactive)
        manager.createNotificationChannel(calendar)
        manager.createNotificationChannel(background)
        manager.createNotificationChannel(live)
        manager.createNotificationChannel(guard)
    }

    fun buildGuardNotification(context: Context): android.app.Notification {
        val openIntent = openAppIntent(
            context = context,
            conversationId = null,
            tab = "settings",
            requestCode = GUARD_NOTIFICATION_ID
        )
        val stopIntent = PendingIntent.getService(
            context,
            GUARD_NOTIFICATION_ID + 1,
            Intent(context, ProactiveGuardService::class.java).apply {
                action = ProactiveGuardService.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_GUARD)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Pulse 正在守护提醒")
            .setContentText("划掉后台也会尽量准时提醒 · 点击查看可靠性设置")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "停止守护", stopIntent)
            .build()
    }

    fun notifyGuard(context: Context) {
        if (!canPostNotifications(context)) return
        NotificationManagerCompat.from(context).notify(GUARD_NOTIFICATION_ID, buildGuardNotification(context))
    }

    fun showTestNotification(context: Context): Boolean {
        ensureChannels(context)
        if (!canPostNotifications(context)) return false
        val openIntent = openAppIntent(
            context = context,
            conversationId = null,
            tab = "settings",
            requestCode = 70_001
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("测试提醒")
            .setContentText("看到这条，说明通知工作正常，到点我也会这样叫你。")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        NotificationManagerCompat.from(context).notify(70_001, notification)
        return true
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
            .addAction(0, "完成", completeIntent)
            .addAction(0, "延后 10 分钟", snoozeIntent)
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
            append("开始于 $whenText")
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

    // ---------- 实况提醒（仅用于主动关注 / watch 项，不会把所有通知都变成实况） ----------

    fun liveWatchNotificationId(watchId: Long): Int =
        LIVE_WATCH_BASE + (watchId % 5_000_000L).toInt()

    fun watchEventNotificationId(watchId: Long): Int =
        WATCH_EVENT_BASE + (watchId % 5_000_000L).toInt()

    fun showLiveWatchStatus(context: Context, watch: WatchEntity) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return
        val timeText = watch.eventAt?.let {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(timeFormatter)
        } ?: "持续关注中"
        val body = buildString {
            append(timeText)
            if (watch.location.isNotBlank()) append(" · ${watch.location}")
            if (watch.details.isNotBlank()) append("\n${watch.details.take(120)}")
        }
        val openIntent = openAppIntent(
            context = context,
            conversationId = watch.conversationId,
            tab = null,
            requestCode = liveWatchNotificationId(watch.id)
        )
        val cancelIntent = watchActionIntent(
            context, watch.id, WatchActionReceiver.ACTION_CANCEL_WATCH
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("实况 · 正在关注「${watch.topic}」")
            .setContentText(body.replace("\n", " · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "取消关注", cancelIntent)
            .build()
        NotificationManagerCompat.from(context).notify(liveWatchNotificationId(watch.id), notification)
    }

    fun cancelLiveWatchStatus(context: Context, watchId: Long) {
        NotificationManagerCompat.from(context).cancel(liveWatchNotificationId(watchId))
    }

    fun cancelWatchNotifications(context: Context, watchId: Long) {
        NotificationManagerCompat.from(context).cancel(liveWatchNotificationId(watchId))
        NotificationManagerCompat.from(context).cancel(watchEventNotificationId(watchId))
    }

    fun showWatchEventNotification(context: Context, watch: WatchEntity, message: String) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return
        cancelLiveWatchStatus(context, watch.id)
        val finalMessage = message.ifBlank { buildStoredWatchMessage(watch) }
        val openIntent = openAppIntent(
            context = context,
            conversationId = watch.conversationId,
            tab = null,
            requestCode = watchEventNotificationId(watch.id)
        )
        val ackIntent = watchActionIntent(
            context, watch.id, WatchActionReceiver.ACTION_ACK_WATCH
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("📍 ${watch.topic}")
            .setContentText(finalMessage.replace("\n", " "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(finalMessage))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .addAction(0, "知道了", ackIntent)
            .build()
        NotificationManagerCompat.from(context).notify(watchEventNotificationId(watch.id), notification)
    }

    fun showWatchUpdateNotification(context: Context, watch: WatchEntity, message: String) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return
        val openIntent = openAppIntent(
            context = context,
            conversationId = watch.conversationId,
            tab = null,
            requestCode = WATCH_UPDATE_BASE + (watch.id % 5_000_000L).toInt()
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_PROACTIVE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("关注更新 · ${watch.topic}")
            .setContentText(message.replace("\n", " "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        NotificationManagerCompat.from(context).notify(
            WATCH_UPDATE_BASE + (watch.id % 5_000_000L).toInt(),
            notification
        )
    }

    fun buildStoredWatchMessage(watch: WatchEntity): String = buildString {
        val timeText = watch.eventAt?.let {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(timeFormatter)
        }
        if (timeText != null) append("「${watch.topic}」现在开始啦（$timeText）")
        else append("你关注的事件有消息了：「${watch.topic}」")
        if (watch.location.isNotBlank()) append("，地点在${watch.location}")
        append("。")
        if (watch.details.isNotBlank()) append(watch.details.take(180))
        else if (watch.instruction.isNotBlank()) append(watch.instruction.take(120))
        if (watch.url.isNotBlank()) append(" 详情：${watch.url}")
    }

    private fun watchActionIntent(context: Context, watchId: Long, action: String): PendingIntent {
        val suffix = if (action == WatchActionReceiver.ACTION_CANCEL_WATCH) "cancel" else "ack"
        val intent = Intent(context, WatchActionReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("pulse-assistant://watch-action/$watchId/$suffix")
            putExtra(WatchActionReceiver.EXTRA_WATCH_ID, watchId)
        }
        return PendingIntent.getBroadcast(
            context,
            (watchId.toString() + "watch" + suffix).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun repeatLabel(rule: String): String = when (rule) {
        ReminderRepeat.DAILY -> "每天重复"
        ReminderRepeat.WEEKLY -> "每周重复"
        ReminderRepeat.MONTHLY -> "每月重复"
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
