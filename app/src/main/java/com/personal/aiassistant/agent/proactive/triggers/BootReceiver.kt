package com.personal.aiassistant.agent.proactive.triggers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.proactive.workers.ProactiveWorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Restores alarms and periodic workers after reboot, app update, or timezone/time changes. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in HANDLED_ACTIONS) return
        val pendingResult = goAsync()
        val app = context.applicationContext as? AssistantApplication ?: run {
            pendingResult.finish()
            return
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                app.container.reminderRepository.rescheduleAll()
                app.container.watchRepository.rescheduleAll()
                ProactiveWorkScheduler.scheduleAll(app)
                if (app.container.settingsRepository.isGuardEnabled()) {
                    com.personal.aiassistant.agent.proactive.guard.ProactiveGuardService.start(app)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
    }
}
