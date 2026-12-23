package com.personal.aiassistant.agent.proactive.triggers

import android.database.ContentObserver
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import com.personal.aiassistant.agent.proactive.scheduler.AlarmScheduler
import com.personal.aiassistant.data.ReminderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

interface EventWatcher {
    val name: String
    fun start()
    fun stop()
}

/** Reserved extension point for push-based email events (Gmail push / IMAP IDLE). */
interface EmailPushWatcher : EventWatcher {
    fun onEmailEvent(listener: (threadId: String) -> Unit)
}

class NoOpEmailPushWatcher : EmailPushWatcher {
    override val name: String = "Email push watcher (not connected)"
    override fun start() = Unit
    override fun stop() = Unit
    override fun onEmailEvent(listener: (threadId: String) -> Unit) = Unit
}

/**
 * Watches the local reminders table and keeps AlarmManager in sync whenever an active reminder
 * is added or rescheduled inside the app.
 */
class InternalTaskWatcher(
    private val repository: ReminderRepository,
    private val scheduler: AlarmScheduler,
    private val scope: CoroutineScope
) : EventWatcher {
    override val name: String = "Internal reminder watcher"

    private var job: Job? = null
    private val scheduled = mutableMapOf<Long, Long>()

    override fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            repository.observeActive().collect { active ->
                val current = active.associate { it.id to it.nextTriggerAt }
                current.forEach { (id, nextTriggerAt) ->
                    if (scheduled[id] != nextTriggerAt) {
                        repository.getById(id)?.let { reminder ->
                            scheduler.schedule(reminder)
                            scheduled[id] = nextTriggerAt
                        }
                    }
                }
                scheduled.keys.retainAll(current.keys)
            }
        }
    }

    override fun stop() {
        job?.cancel()
        job = null
    }
}

/**
 * Observes changes to the device calendar provider. UI layers can use it to refresh when an
 * event is edited outside the app.
 */
class CalendarEventWatcher(
    private val context: Context,
    private val onChange: () -> Unit
) : EventWatcher {
    override val name: String = "Calendar event watcher"

    private var observer: ContentObserver? = null

    override fun start() {
        if (observer != null) return
        val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                onChange()
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                CalendarContract.Events.CONTENT_URI,
                true,
                contentObserver
            )
            observer = contentObserver
        }
    }

    override fun stop() {
        observer?.let { runCatching { context.contentResolver.unregisterContentObserver(it) } }
        observer = null
    }
}
