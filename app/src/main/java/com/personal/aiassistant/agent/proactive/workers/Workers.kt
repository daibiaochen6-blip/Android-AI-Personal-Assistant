package com.personal.aiassistant.agent.proactive.workers

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.core.database.WorkerRunEntity
import java.util.concurrent.TimeUnit

private suspend fun logRun(
    app: AssistantApplication,
    workerName: String,
    startedAt: Long,
    success: Boolean,
    message: String
) {
    runCatching {
        app.container.database.workerRunDao().insert(
            WorkerRunEntity(
                workerName = workerName,
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis(),
                success = success,
                message = message
            )
        )
    }
}

/**
 * Periodic safety net for reminders: catches anything missed because an alarm was dropped by the
 * system (force-stop, OEM battery manager, etc.) and advances repeating reminders.
 */
class ReminderCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val startedAt = System.currentTimeMillis()
        val app = applicationContext as? AssistantApplication ?: return Result.success()
        return try {
            val repository = app.container.reminderRepository
            val due = repository.getDue(startedAt)
            var notified = 0
            due.forEach { reminder ->
                val advanced = repository.markTriggered(reminder.id, startedAt)
                if (advanced != null) {
                    NotificationHelper.showReminderNotification(app, advanced)
                    notified++
                }
            }
            logRun(
                app, WORK_NAME, startedAt, true,
                "Checked ${due.size} due reminder(s), delivered $notified notification(s)."
            )
            Result.success()
        } catch (e: Exception) {
            logRun(app, WORK_NAME, startedAt, false, e.message ?: "Unknown error")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "proactive_reminder_check"
    }
}

/**
 * Checks the device calendar every 30 minutes and notifies about events starting soon.
 * Deduplicates alerts per event occurrence in SharedPreferences.
 */
class CalendarCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val startedAt = System.currentTimeMillis()
        val app = applicationContext as? AssistantApplication ?: return Result.success()
        return try {
            val calendar = app.container.calendarRepository
            if (!calendar.hasReadPermission()) {
                logRun(app, WORK_NAME, startedAt, true, "Calendar permission not granted; skipped.")
                return Result.success()
            }
            val now = startedAt
            val lookAhead = now + TimeUnit.HOURS.toMillis(2)
            val notifyWindowEnd = now + TimeUnit.MINUTES.toMillis(45)
            val events = calendar.queryEvents(now, lookAhead)
            val prefs = app.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val alreadyNotified = prefs.getStringSet(KEY_CALENDAR_NOTIFIED, emptySet())
                ?.toMutableSet() ?: mutableSetOf()
            var notified = 0
            events.forEach { event ->
                if (event.allDay) return@forEach
                if (event.startMillis in now..notifyWindowEnd) {
                    val key = "${event.id}:${event.startMillis}"
                    if (alreadyNotified.add(key)) {
                        NotificationHelper.showCalendarNotification(app, event)
                        notified++
                    }
                }
            }
            val trimmed = alreadyNotified.toList().takeLast(300).toSet()
            prefs.edit().putStringSet(KEY_CALENDAR_NOTIFIED, trimmed).apply()
            logRun(
                app, WORK_NAME, startedAt, true,
                "Upcoming events: ${events.size}, new alerts: $notified."
            )
            Result.success()
        } catch (e: Exception) {
            logRun(app, WORK_NAME, startedAt, false, e.message ?: "Unknown error")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "proactive_calendar_check"
        private const val PREFS_NAME = "proactive_state"
        private const val KEY_CALENDAR_NOTIFIED = "calendar_notified"
    }
}

/**
 * Periodic email check skeleton. Requires network; currently records a clear "not configured"
 * result until a Gmail/IMAP provider is plugged into EmailRepository.
 */
class EmailCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val startedAt = System.currentTimeMillis()
        val app = applicationContext as? AssistantApplication ?: return Result.success()
        return try {
            val email = app.container.emailRepository
            val message = if (!email.isConfigured()) {
                "Email provider not connected; check skipped."
            } else {
                val unread = email.listUnread(20)
                "Email provider (${email.providerName}) reachable; unread: ${unread.size}."
            }
            logRun(app, WORK_NAME, startedAt, true, message)
            Result.success()
        } catch (e: Exception) {
            logRun(app, WORK_NAME, startedAt, false, e.message ?: "Unknown error")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "proactive_email_check"
    }
}

object ProactiveWorkScheduler {
    fun scheduleAll(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)

        val reminders = PeriodicWorkRequestBuilder<ReminderCheckWorker>(15, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            ReminderCheckWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            reminders
        )

        val calendar = PeriodicWorkRequestBuilder<CalendarCheckWorker>(30, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            CalendarCheckWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            calendar
        )

        val emailConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val email = PeriodicWorkRequestBuilder<EmailCheckWorker>(60, TimeUnit.MINUTES)
            .setConstraints(emailConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            EmailCheckWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            email
        )
    }
}
