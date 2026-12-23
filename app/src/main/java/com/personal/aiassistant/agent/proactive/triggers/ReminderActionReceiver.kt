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

/** Handles notification actions: mark complete or snooze for 10 minutes. */
class ReminderActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_COMPLETE_REMINDER && action != ACTION_SNOOZE_REMINDER) return
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0) return
        val pendingResult = goAsync()
        val app = context.applicationContext as? AssistantApplication ?: run {
            pendingResult.finish()
            return
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repository = app.container.reminderRepository
                if (action == ACTION_COMPLETE_REMINDER) {
                    repository.complete(reminderId)
                } else {
                    repository.snooze(reminderId, 10)
                }
                NotificationHelper.cancelReminderNotification(app, reminderId)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_COMPLETE_REMINDER = "com.personal.aiassistant.action.COMPLETE_REMINDER"
        const val ACTION_SNOOZE_REMINDER = "com.personal.aiassistant.action.SNOOZE_REMINDER"
        const val EXTRA_REMINDER_ID = "reminder_id"
    }
}
