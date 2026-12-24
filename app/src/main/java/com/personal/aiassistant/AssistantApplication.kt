package com.personal.aiassistant

import android.app.Application
import com.personal.aiassistant.agent.proactive.guard.ProactiveGuardService
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.agent.proactive.triggers.InternalTaskWatcher
import com.personal.aiassistant.agent.proactive.workers.ProactiveWorkScheduler
import com.personal.aiassistant.core.common.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AssistantApplication : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var taskWatcher: InternalTaskWatcher? = null

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationHelper.ensureChannels(this)
        ProactiveWorkScheduler.scheduleAll(this)

        appScope.launch {
            runCatching { container.settingsRepository.migratePersonaIfNeeded() }
            runCatching { container.reminderRepository.rescheduleAll() }
            runCatching { container.watchRepository.rescheduleAll() }
            val guardEnabled = runCatching {
                container.settingsRepository.settings.first().guardEnabled
            }.getOrDefault(true)
            if (guardEnabled) runCatching { ProactiveGuardService.start(this@AssistantApplication) }
        }

        taskWatcher = InternalTaskWatcher(
            repository = container.reminderRepository,
            scheduler = container.alarmScheduler,
            scope = appScope
        ).also { it.start() }
    }

    override fun onTerminate() {
        taskWatcher?.stop()
        super.onTerminate()
    }
}
