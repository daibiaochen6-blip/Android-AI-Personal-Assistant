package com.personal.aiassistant.agent.proactive.triggers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Handles "取消关注" on live status notifications and "知道了" on watch event alerts. */
class WatchActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_CANCEL_WATCH && action != ACTION_ACK_WATCH) return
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
                if (action == ACTION_CANCEL_WATCH) {
                    repository.cancel(watchId)
                } else {
                    repository.finish(watchId)
                    NotificationHelper.cancelWatchNotifications(app, watchId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_CANCEL_WATCH = "com.personal.aiassistant.action.CANCEL_WATCH"
        const val ACTION_ACK_WATCH = "com.personal.aiassistant.action.ACK_WATCH"
        const val EXTRA_WATCH_ID = "watch_id"
    }
}
