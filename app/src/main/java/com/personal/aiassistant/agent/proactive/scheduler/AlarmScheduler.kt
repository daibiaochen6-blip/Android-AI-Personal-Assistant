package com.personal.aiassistant.agent.proactive.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.personal.aiassistant.agent.proactive.triggers.ReminderAlarmReceiver
import com.personal.aiassistant.core.database.ReminderEntity

/**
 * Exact one-shot / next-occurrence scheduling via AlarmManager. Repeating reminders are
 * re-scheduled for their next occurrence after each trigger, which keeps them aligned with
 * Doze-friendly exact alarms instead of a free-running repeating alarm.
 */
class AlarmScheduler(private val context: Context) {

    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    fun schedule(reminder: ReminderEntity): ScheduleResult {
        val triggerAt = reminder.nextTriggerAt
        val pendingIntent = buildPendingIntent(reminder.id)
        return try {
            if (canScheduleExact()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                ScheduleResult(scheduled = true, exact = true, message = "Exact alarm scheduled")
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                ScheduleResult(
                    scheduled = true,
                    exact = false,
                    message = "Exact alarm permission not granted; scheduled as inexact alarm"
                )
            }
        } catch (e: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            ScheduleResult(scheduled = true, exact = false, message = "Fell back to inexact alarm")
        }
    }

    fun cancel(reminderId: Long) {
        alarmManager.cancel(buildPendingIntent(reminderId))
    }

    private fun buildPendingIntent(reminderId: Long): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_TRIGGER_REMINDER
            data = Uri.parse("pulse-assistant://reminder/$reminderId")
            putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            reminderId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    data class ScheduleResult(val scheduled: Boolean, val exact: Boolean, val message: String)
}
