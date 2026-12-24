package com.personal.aiassistant.agent.proactive.workers

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.core.database.WorkerRunEntity
import com.personal.aiassistant.domain.WatchRunMode
import java.util.concurrent.TimeUnit

internal suspend fun logRun(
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
                "检查了 ${due.size} 个到期提醒，补发 $notified 条通知。"
            )
            Result.success()
        } catch (e: Exception) {
            logRun(app, WORK_NAME, startedAt, false, e.message ?: "未知错误")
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
                logRun(app, WORK_NAME, startedAt, true, "未授予日历权限，已跳过。")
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
                "即将开始的日程：${events.size} 个，新发送提醒：$notified 条。"
            )
            Result.success()
        } catch (e: Exception) {
            logRun(app, WORK_NAME, startedAt, false, e.message ?: "未知错误")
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
                "邮箱服务商未连接，已跳过检查。"
            } else {
                val unread = email.listUnread(20)
                "邮箱服务商（${email.providerName}）可用，未读邮件 ${unread.size} 封。"
            }
            logRun(app, WORK_NAME, startedAt, true, message)
            Result.success()
        } catch (e: Exception) {
            logRun(app, WORK_NAME, startedAt, false, e.message ?: "未知错误")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "proactive_email_check"
    }
}

/**
 * Background runner for proactive watches: wakes up with no UI, posts a notification and
 * optionally enriches it with the LLM + read-only tools.
 */
class WatchWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val startedAt = System.currentTimeMillis()
        val app = applicationContext as? AssistantApplication ?: return Result.success()
        val watchId = inputData.getLong(KEY_WATCH_ID, -1L)
        val mode = inputData.getString(KEY_MODE) ?: WatchRunMode.EVENT
        if (watchId <= 0) return Result.success()
        return try {
            app.container.watchRunner.run(watchId, mode)
            logRun(
                app, WORK_NAME, startedAt, true,
                if (mode == WatchRunMode.EVENT) "已处理关注任务的到点提醒。" else "已完成关注任务巡检。"
            )
            Result.success()
        } catch (e: Exception) {
            logRun(app, WORK_NAME, startedAt, false, e.message ?: "未知错误")
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "proactive_watch_run"
        const val KEY_WATCH_ID = "watch_id"
        const val KEY_MODE = "watch_mode"
    }
}

/** Periodic scanner: finds active watches whose event time or check interval is due. */
class WatchCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val startedAt = System.currentTimeMillis()
        val app = applicationContext as? AssistantApplication ?: return Result.success()
        return try {
            val repository = app.container.watchRepository
            val active = repository.getAllActive()
            val now = startedAt
            var queued = 0
            active.forEach { watch ->
                val eventAt = watch.eventAt
                if (eventAt != null && eventAt <= now && !watch.eventNotified) {
                    ProactiveWorkScheduler.enqueueWatchRun(app, watch.id, WatchRunMode.EVENT, networkRequired = false)
                    queued++
                }
                val nextCheck = watch.nextCheckAt
                if (watch.checkIntervalMinutes > 0 && nextCheck != null && nextCheck <= now) {
                    ProactiveWorkScheduler.enqueueWatchRun(app, watch.id, WatchRunMode.CHECK, networkRequired = true)
                    queued++
                }
            }
            logRun(app, WORK_NAME, startedAt, true, "活跃关注 ${active.size} 个，本次排队处理 $queued 个。")
            Result.success()
        } catch (e: Exception) {
            logRun(app, WORK_NAME, startedAt, false, e.message ?: "未知错误")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "proactive_watch_check"
    }
}

object ProactiveWorkScheduler {
    fun enqueueWatchRun(
        context: Context,
        watchId: Long,
        mode: String,
        networkRequired: Boolean
    ) {
        runCatching {
            val builder = OneTimeWorkRequestBuilder<WatchWorker>()
                .setInputData(
                    workDataOf(
                        WatchWorker.KEY_WATCH_ID to watchId,
                        WatchWorker.KEY_MODE to mode
                    )
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            if (networkRequired) {
                builder.setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
            }
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "watch_run_${watchId}_$mode",
                ExistingWorkPolicy.KEEP,
                builder.build()
            )
        }
    }

    fun scheduleWatchEventBackup(context: Context, watchId: Long, eventAt: Long) {
        runCatching {
            val delay = (eventAt - System.currentTimeMillis()).coerceAtLeast(0L) + 5_000L
            val request = OneTimeWorkRequestBuilder<WatchWorker>()
                .setInputData(
                    workDataOf(
                        WatchWorker.KEY_WATCH_ID to watchId,
                        WatchWorker.KEY_MODE to WatchRunMode.EVENT
                    )
                )
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "watch_event_backup_$watchId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    fun cancelWatchEventBackup(context: Context, watchId: Long) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork("watch_event_backup_$watchId")
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork("watch_run_${watchId}_${WatchRunMode.EVENT}")
        }
    }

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

        val watchCheck = PeriodicWorkRequestBuilder<WatchCheckWorker>(15, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            WatchCheckWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            watchCheck
        )
    }
}
