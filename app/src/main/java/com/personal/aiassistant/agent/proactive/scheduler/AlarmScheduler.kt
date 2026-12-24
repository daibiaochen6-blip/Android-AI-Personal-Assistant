package com.personal.aiassistant.agent.proactive.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.personal.aiassistant.agent.proactive.triggers.ReminderAlarmReceiver
import com.personal.aiassistant.agent.proactive.workers.ReminderCheckWorker
import com.personal.aiassistant.core.database.ReminderEntity
import java.util.concurrent.TimeUnit

/**
 * Exact one-shot / next-occurrence scheduling via AlarmManager. Repeating reminders are
 * re-scheduled for their next occurrence after each trigger, which keeps them aligned with
 * Doze-friendly exact alarms instead of a free-running repeating alarm.
 *
 * Every scheduled alarm also gets a WorkManager backup job: if the alarm is dropped (OEM battery
 * manager, force stop, missed Doze window), the backup worker runs as soon as the device allows
 * and delivers any due reminder that has not been notified yet.
 */
class AlarmScheduler(private val context: Context) {

    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    fun schedule(reminder: ReminderEntity): ScheduleResult {
        val triggerAt = reminder.nextTriggerAt
        val pendingIntent = buildPendingIntent(reminder.id)
        scheduleBackup(reminder.id, triggerAt)
        return try {
            if (canScheduleExact()) {
                // setAlarmClock is treated as a real alarm by the system and most OEM ROMs:
                // it wakes from Doze, survives swiping the task away and shows an alarm icon.
                alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, null), pendingIntent)
                ScheduleResult(scheduled = true, exact = true, message = "Alarm clock scheduled")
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
        cancelBackup(reminderId)
    }

    private fun scheduleBackup(reminderId: Long, triggerAt: Long) {
        runCatching {
            val delay = (triggerAt - System.currentTimeMillis()).coerceAtLeast(0L) + 5_000L
            val request = OneTimeWorkRequestBuilder<ReminderCheckWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                backupName(reminderId),
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    private fun cancelBackup(reminderId: Long) {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(backupName(reminderId))
        }
    }

    private fun backupName(reminderId: Long): String = "reminder_backup_$reminderId"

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
