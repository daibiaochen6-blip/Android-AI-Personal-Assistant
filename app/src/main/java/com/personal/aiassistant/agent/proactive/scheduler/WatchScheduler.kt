package com.personal.aiassistant.agent.proactive.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.personal.aiassistant.agent.proactive.triggers.WatchAlarmReceiver
import com.personal.aiassistant.agent.proactive.workers.ProactiveWorkScheduler
import com.personal.aiassistant.core.database.WatchEntity

/** Wakes the app at a watched event's time even when the app is closed. */
class WatchScheduler(private val context: Context) {

    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    fun scheduleEvent(watch: WatchEntity): Boolean {
        val eventAt = watch.eventAt ?: return false
        ProactiveWorkScheduler.scheduleWatchEventBackup(context, watch.id, eventAt)
        val pendingIntent = buildPendingIntent(watch.id)
        return try {
            if (canScheduleExact()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, eventAt, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, eventAt, pendingIntent)
            }
            true
        } catch (e: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, eventAt, pendingIntent)
            true
        }
    }

    fun cancel(watchId: Long) {
        alarmManager.cancel(buildPendingIntent(watchId))
        ProactiveWorkScheduler.cancelWatchEventBackup(context, watchId)
    }

    private fun buildPendingIntent(watchId: Long): PendingIntent {
        val intent = Intent(context, WatchAlarmReceiver::class.java).apply {
            action = WatchAlarmReceiver.ACTION_WATCH_EVENT
            data = Uri.parse("pulse-assistant://watch/$watchId")
            putExtra(WatchAlarmReceiver.EXTRA_WATCH_ID, watchId)
        }
        return PendingIntent.getBroadcast(
            context,
            (watchId.toString() + "watch").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
