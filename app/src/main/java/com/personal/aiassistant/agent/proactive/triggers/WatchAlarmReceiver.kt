package com.personal.aiassistant.agent.proactive.triggers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.agent.proactive.workers.ProactiveWorkScheduler
import com.personal.aiassistant.domain.WatchRunMode
import com.personal.aiassistant.domain.WatchStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Fired by AlarmManager when a watched event starts. Posts an immediate notification from the
 * stored details (works offline), then enqueues a background LLM job to enrich the message.
 */
class WatchAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_WATCH_EVENT) return
        val watchId = intent.getLongExtra(EXTRA_WATCH_ID, -1L)
        if (watchId <= 0) return
        val pendingResult = goAsync()
        val app = context.applicationContext as? AssistantApplication ?: run {
            pendingResult.finish()
            return
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repository = app.container.watchRepository
                val watch = repository.getById(watchId) ?: return@launch
                if (watch.status != WatchStatus.ACTIVE) return@launch
                if (repository.markEventNotified(watchId)) {
                    NotificationHelper.showWatchEventNotification(
                        app,
                        watch.copy(eventNotified = true),
                        NotificationHelper.buildStoredWatchMessage(watch)
                    )
                }
                ProactiveWorkScheduler.enqueueWatchRun(
                    app,
                    watchId,
                    WatchRunMode.EVENT,
                    networkRequired = false
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_WATCH_EVENT = "com.personal.aiassistant.action.WATCH_EVENT"
        const val EXTRA_WATCH_ID = "watch_id"
    }
}
