package com.personal.aiassistant.data

import android.content.Context
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.agent.proactive.scheduler.WatchScheduler
import com.personal.aiassistant.agent.proactive.workers.ProactiveWorkScheduler
import com.personal.aiassistant.core.database.WatchDao
import com.personal.aiassistant.core.database.WatchEntity
import com.personal.aiassistant.domain.WatchRunMode
import com.personal.aiassistant.domain.WatchStatus
import kotlinx.coroutines.flow.Flow

class WatchRepository(
    private val dao: WatchDao,
    private val scheduler: WatchScheduler,
    private val context: Context
) {
    fun observeAll(): Flow<List<WatchEntity>> = dao.observeAll()

    fun observeActive(): Flow<List<WatchEntity>> = dao.observeActive()

    suspend fun getById(id: Long): WatchEntity? = dao.getById(id)

    suspend fun getAll(): List<WatchEntity> = dao.getAll()

    suspend fun getAllActive(): List<WatchEntity> = dao.getAllActive()

    suspend fun create(
        topic: String,
        details: String = "",
        eventAt: Long? = null,
        location: String = "",
        url: String = "",
        instruction: String = "",
        checkIntervalMinutes: Int = 0,
        conversationId: Long? = null
    ): WatchEntity {
        require(topic.isNotBlank()) { "关注主题不能为空。" }
        val now = System.currentTimeMillis()
        if (eventAt != null) require(eventAt > now) { "关注事件的时间必须在未来。" }
        val interval = checkIntervalMinutes.coerceIn(0, 24 * 60)
        require(eventAt != null || interval > 0) {
            "请提供事件时间（event_iso），或提供定时巡检间隔（check_interval_minutes，至少 15 分钟）。"
        }
        val id = dao.insert(
            WatchEntity(
                topic = topic.trim(),
                details = details.trim(),
                eventAt = eventAt,
                location = location.trim(),
                url = url.trim(),
                instruction = instruction.trim(),
                checkIntervalMinutes = interval,
                nextCheckAt = if (interval > 0) now + interval * 60_000L else null,
                status = WatchStatus.ACTIVE,
                conversationId = conversationId,
                createdAt = now
            )
        )
        val saved = dao.getById(id)!!
        if (saved.eventAt != null) scheduler.scheduleEvent(saved)
        NotificationHelper.showLiveWatchStatus(context, saved)
        if (saved.checkIntervalMinutes > 0) {
            ProactiveWorkScheduler.enqueueWatchRun(
                context = context,
                watchId = saved.id,
                mode = WatchRunMode.CHECK,
                networkRequired = true
            )
        }
        return saved
    }

    /** Atomically marks the event as notified; returns true only for the first caller. */
    suspend fun markEventNotified(id: Long): Boolean = dao.markEventNotified(id) > 0

    suspend fun finish(id: Long) {
        val watch = dao.getById(id) ?: return
        if (watch.status != WatchStatus.ACTIVE) return
        dao.update(watch.copy(status = WatchStatus.DONE, nextCheckAt = null))
        scheduler.cancel(id)
        NotificationHelper.cancelLiveWatchStatus(context, id)
    }

    suspend fun cancel(id: Long) {
        val watch = dao.getById(id) ?: return
        dao.update(watch.copy(status = WatchStatus.CANCELLED, nextCheckAt = null))
        scheduler.cancel(id)
        NotificationHelper.cancelWatchNotifications(context, id)
    }

    suspend fun delete(id: Long) {
        scheduler.cancel(id)
        NotificationHelper.cancelWatchNotifications(context, id)
        dao.deleteById(id)
    }

    suspend fun markChecked(id: Long, updateText: String, nextCheckAt: Long?) {
        val watch = dao.getById(id) ?: return
        if (watch.status != WatchStatus.ACTIVE) return
        val meaningful = updateText.isNotBlank() && !updateText.contains("暂无新消息")
        val mergedDetails = if (meaningful) {
            if (watch.details.isBlank()) updateText
            else watch.details + "\n更新：" + updateText
        } else watch.details
        dao.update(
            watch.copy(
                lastCheckedAt = System.currentTimeMillis(),
                lastUpdate = updateText,
                nextCheckAt = nextCheckAt,
                details = mergedDetails.take(2000)
            )
        )
    }

    suspend fun rescheduleAll() {
        dao.getAllActive().forEach { watch ->
            val eventAt = watch.eventAt
            if (eventAt != null && eventAt > System.currentTimeMillis() && !watch.eventNotified) {
                scheduler.scheduleEvent(watch)
            }
            if (watch.checkIntervalMinutes > 0) {
                val next = watch.nextCheckAt ?: (System.currentTimeMillis() + watch.checkIntervalMinutes * 60_000L)
                dao.update(watch.copy(nextCheckAt = next))
            }
        }
    }

    suspend fun deleteAll() {
        dao.getAll().forEach { watch ->
            scheduler.cancel(watch.id)
            NotificationHelper.cancelWatchNotifications(context, watch.id)
        }
        dao.deleteAll()
    }
}
