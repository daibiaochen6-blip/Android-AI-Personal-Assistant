package com.personal.aiassistant.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId")]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    /** user | assistant | tool | system */
    val role: String,
    val content: String,
    /** JSON array of OpenAI tool_calls produced by an assistant message. */
    val toolCallsJson: String? = null,
    val toolCallId: String? = null,
    val toolName: String? = null,
    /** complete | error | cancelled | running */
    val status: String = "complete",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "reminders", indices = [Index("status"), Index("nextTriggerAt")])
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    /** Epoch millis of the next (or only) occurrence. */
    val triggerAt: Long,
    /** NONE | DAILY | WEEKLY | MONTHLY */
    val repeatRule: String = "NONE",
    /** ACTIVE | COMPLETED | CANCELLED */
    val status: String = "ACTIVE",
    /** Scheduled alarm time, used to avoid duplicate notifications on reboot. */
    val nextTriggerAt: Long = triggerAt,
    val lastTriggeredAt: Long? = null,
    val source: String = "user",
    val conversationId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pending_actions",
    indices = [Index("conversationId"), Index("status")]
)
data class PendingActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val toolCallId: String,
    val toolName: String,
    val argumentsJson: String,
    val preview: String,
    /** pending | approved | rejected | executed | failed */
    val status: String = "pending",
    val resultJson: String? = null,
    val resultSuccess: Boolean? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val resolvedAt: Long? = null
)

@Entity(tableName = "worker_runs", indices = [Index("startedAt")])
data class WorkerRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workerName: String,
    val startedAt: Long,
    val finishedAt: Long,
    val success: Boolean,
    val message: String
)

@Entity(tableName = "memories", indices = [Index("updatedAt")])
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    /** Markdown content, either auto-summarized from chats or written by the user. */
    val content: String,
    val sourceConversationId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * A long-running "follow this" task. The app wakes up by itself at [eventAt] (AlarmManager +
 * WorkManager backup) and optionally checks for updates every [checkIntervalMinutes].
 */
@Entity(
    tableName = "watches",
    indices = [Index("status"), Index("eventAt"), Index("nextCheckAt")]
)
data class WatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val topic: String,
    val details: String = "",
    val eventAt: Long? = null,
    val location: String = "",
    val url: String = "",
    val instruction: String = "",
    val checkIntervalMinutes: Int = 0,
    val nextCheckAt: Long? = null,
    val lastCheckedAt: Long? = null,
    val lastUpdate: String = "",
    val eventNotified: Boolean = false,
    /** ACTIVE | DONE | CANCELLED */
    val status: String = "ACTIVE",
    val conversationId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/** A web source cited as [S1]..[Sn] in a conversation, bound to the assistant answer it supports. */
@Entity(
    tableName = "web_sources",
    indices = [
        Index("conversationId"),
        Index("messageId"),
        Index("conversationId", "sourceKey")
    ]
)
data class WebSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val messageId: Long? = null,
    val sourceKey: String,
    val url: String,
    val canonicalUrl: String,
    val title: String,
    val siteName: String = "",
    val snippet: String = "",
    val engine: String = "",
    val backend: String = "",
    val fetchedAt: Long? = null,
    val contentExcerpt: String = "",
    val contentHash: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
