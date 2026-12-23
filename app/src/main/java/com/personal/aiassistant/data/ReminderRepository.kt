package com.personal.aiassistant.data

import com.personal.aiassistant.agent.proactive.scheduler.AlarmScheduler
import com.personal.aiassistant.core.database.ReminderDao
import com.personal.aiassistant.core.database.ReminderEntity
import com.personal.aiassistant.domain.ReminderRepeat
import com.personal.aiassistant.domain.ReminderStatus
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.ZoneId

class ReminderRepository(
    private val dao: ReminderDao,
    private val alarmScheduler: AlarmScheduler
) {
    fun observeAll(): Flow<List<ReminderEntity>> = dao.observeAll()

    fun observeActive(): Flow<List<ReminderEntity>> = dao.observeActive()

    fun observeById(id: Long): Flow<ReminderEntity?> = dao.observeById(id)

    suspend fun getById(id: Long): ReminderEntity? = dao.getById(id)

    suspend fun getAllActive(): List<ReminderEntity> = dao.getAllActive()

    suspend fun getAll(): List<ReminderEntity> = dao.getAll()

    suspend fun getDue(now: Long = System.currentTimeMillis()): List<ReminderEntity> = dao.getDue(now)

    suspend fun create(
        title: String,
        notes: String = "",
        triggerAt: Long,
        repeatRule: String = ReminderRepeat.NONE,
        source: String = "user",
        conversationId: Long? = null
    ): ReminderEntity {
        require(title.isNotBlank()) { "Reminder title cannot be empty." }
        val rule = normalizeRule(repeatRule)
        val now = System.currentTimeMillis()
        require(triggerAt > now) { "Reminder time must be in the future." }
        val id = dao.insert(
            ReminderEntity(
                title = title.trim(),
                notes = notes.trim(),
                triggerAt = triggerAt,
                repeatRule = rule,
                status = ReminderStatus.ACTIVE,
                nextTriggerAt = triggerAt,
                source = source,
                conversationId = conversationId,
                createdAt = now
            )
        )
        val saved = dao.getById(id)!!
        alarmScheduler.schedule(saved)
        return saved
    }

    suspend fun update(
        id: Long,
        title: String? = null,
        notes: String? = null,
        triggerAt: Long? = null,
        repeatRule: String? = null
    ): ReminderEntity {
        val existing = dao.getById(id) ?: error("Reminder #$id was not found.")
        val now = System.currentTimeMillis()
        val newTrigger = triggerAt ?: existing.nextTriggerAt
        if (triggerAt != null) require(triggerAt > now) { "Reminder time must be in the future." }
        val newRule = repeatRule?.let { normalizeRule(it) } ?: existing.repeatRule
        val reactivated = existing.status != ReminderStatus.ACTIVE
        val updated = existing.copy(
            title = title?.trim()?.ifEmpty { existing.title } ?: existing.title,
            notes = notes?.trim() ?: existing.notes,
            triggerAt = if (triggerAt != null) triggerAt else existing.triggerAt,
            repeatRule = newRule,
            nextTriggerAt = if (triggerAt != null || reactivated) newTrigger else existing.nextTriggerAt,
            status = ReminderStatus.ACTIVE
        )
        dao.update(updated)
        alarmScheduler.schedule(updated)
        return updated
    }

    suspend fun cancel(id: Long) {
        val existing = dao.getById(id) ?: return
        dao.update(existing.copy(status = ReminderStatus.CANCELLED, nextTriggerAt = Long.MAX_VALUE))
        alarmScheduler.cancel(id)
    }

    suspend fun complete(id: Long) {
        val existing = dao.getById(id) ?: return
        dao.update(existing.copy(status = ReminderStatus.COMPLETED, nextTriggerAt = Long.MAX_VALUE))
        alarmScheduler.cancel(id)
    }

    suspend fun delete(id: Long) {
        alarmScheduler.cancel(id)
        dao.deleteById(id)
    }

    suspend fun deleteAll() {
        dao.getAllActive().forEach { alarmScheduler.cancel(it.id) }
        dao.getAll().forEach { alarmScheduler.cancel(it.id) }
        dao.deleteAll()
    }

    suspend fun snooze(id: Long, minutes: Int = 10): ReminderEntity? {
        val existing = dao.getById(id) ?: return null
        if (existing.status != ReminderStatus.ACTIVE) return null
        val newTime = System.currentTimeMillis() + minutes.coerceIn(1, 24 * 60) * 60_000L
        val updated = existing.copy(
            triggerAt = newTime,
            nextTriggerAt = newTime
        )
        dao.update(updated)
        alarmScheduler.schedule(updated)
        return updated
    }

    /**
     * Advances a reminder after it fires. Returns the reminder (with the next occurrence if
     * repeating) or null when it is no longer active / already advanced.
     */
    suspend fun markTriggered(id: Long, now: Long = System.currentTimeMillis()): ReminderEntity? {
        val reminder = dao.getById(id) ?: return null
        if (reminder.status != ReminderStatus.ACTIVE) return null
        if (reminder.nextTriggerAt > now + 2_000L) return null
        if (reminder.repeatRule == ReminderRepeat.NONE) {
            val completed = reminder.copy(
                status = ReminderStatus.COMPLETED,
                lastTriggeredAt = now,
                nextTriggerAt = Long.MAX_VALUE
            )
            dao.update(completed)
            alarmScheduler.cancel(id)
            return completed
        }
        val firedAt = reminder.nextTriggerAt
        val next = computeNextTrigger(firedAt, reminder.repeatRule, now)
        val advanced = reminder.copy(
            triggerAt = firedAt,
            nextTriggerAt = next,
            lastTriggeredAt = now
        )
        dao.update(advanced)
        alarmScheduler.schedule(advanced)
        return advanced
    }

    suspend fun rescheduleAll() {
        dao.getAllActive().forEach { reminder ->
            if (reminder.nextTriggerAt > Long.MIN_VALUE) {
                alarmScheduler.schedule(reminder)
            }
        }
    }

    private fun normalizeRule(rule: String): String {
        val candidate = rule.trim().uppercase()
        return if (candidate in ReminderRepeat.all) candidate else ReminderRepeat.NONE
    }

    companion object {
        fun computeNextTrigger(scheduledMillis: Long, rule: String, now: Long): Long {
            val zone = ZoneId.systemDefault()
            var cursor = Instant.ofEpochMilli(scheduledMillis).atZone(zone)
            var guard = 0
            while (guard < 1000) {
                cursor = when (rule) {
                    ReminderRepeat.DAILY -> cursor.plusDays(1)
                    ReminderRepeat.WEEKLY -> cursor.plusWeeks(1)
                    ReminderRepeat.MONTHLY -> cursor.plusMonths(1)
                    else -> return scheduledMillis
                }
                val millis = cursor.toInstant().toEpochMilli()
                if (millis > now) return millis
                guard++
            }
            return now + 60_000L
        }
    }
}
