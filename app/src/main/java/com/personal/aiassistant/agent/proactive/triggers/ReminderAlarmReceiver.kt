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

/** Receives AlarmManager broadcasts and posts the reminder notification. */
class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TRIGGER_REMINDER) return
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0) return
        val pendingResult = goAsync()
        val app = context.applicationContext as? AssistantApplication ?: run {
            pendingResult.finish()
            return
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val container = app.container
                val reminder = container.reminderRepository.markTriggered(reminderId)
                if (reminder != null) {
                    NotificationHelper.showReminderNotification(app, reminder)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_TRIGGER_REMINDER = "com.personal.aiassistant.action.TRIGGER_REMINDER"
        const val EXTRA_REMINDER_ID = "reminder_id"
    }
}
