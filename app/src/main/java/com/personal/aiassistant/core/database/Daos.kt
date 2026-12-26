package com.personal.aiassistant.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun getById(id: Long): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observeById(id: Long): Flow<ConversationEntity?>

    @Insert
    suspend fun insert(conversation: ConversationEntity): Long

    @Update
    suspend fun update(conversation: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateTitle(id: Long, title: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE conversations SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touch(id: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY id ASC")
    fun observeForConversation(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY id ASC")
    suspend fun getAllForConversation(conversationId: Long): List<MessageEntity>

    @Query(
        "SELECT * FROM messages WHERE conversationId = :conversationId " +
            "ORDER BY id DESC LIMIT :limit"
    )
    suspend fun getRecent(conversationId: Long, limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getById(id: Long): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: MessageEntity): Long

    @Update
    suspend fun update(message: MessageEntity)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM messages")
    suspend fun deleteAll()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY triggerAt ASC")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE status = 'ACTIVE' ORDER BY nextTriggerAt ASC")
    fun observeActive(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE status = 'ACTIVE' ORDER BY nextTriggerAt ASC")
    suspend fun getAllActive(): List<ReminderEntity>

    @Query("SELECT * FROM reminders ORDER BY triggerAt ASC")
    suspend fun getAll(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun getById(id: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE id = :id")
    fun observeById(id: Long): Flow<ReminderEntity?>

    @Query(
        "SELECT * FROM reminders WHERE status = 'ACTIVE' AND nextTriggerAt <= :now " +
            "ORDER BY nextTriggerAt ASC"
    )
    suspend fun getDue(now: Long): List<ReminderEntity>

    @Insert
    suspend fun insert(reminder: ReminderEntity): Long

    @Update
    suspend fun update(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM reminders")
    suspend fun deleteAll()
}

@Dao
interface PendingActionDao {
    @Query("SELECT * FROM pending_actions WHERE conversationId = :conversationId ORDER BY id ASC")
    fun observeForConversation(conversationId: Long): Flow<List<PendingActionEntity>>

    @Query("SELECT * FROM pending_actions WHERE status = 'pending' ORDER BY id DESC")
    fun observeAllPending(): Flow<List<PendingActionEntity>>

    @Query("SELECT * FROM pending_actions WHERE id = :id")
    suspend fun getById(id: Long): PendingActionEntity?

    @Query("SELECT COUNT(*) FROM pending_actions WHERE conversationId = :conversationId AND status = 'pending'")
    suspend fun countPending(conversationId: Long): Int

    @Insert
    suspend fun insert(action: PendingActionEntity): Long

    @Update
    suspend fun update(action: PendingActionEntity)

    @Query("DELETE FROM pending_actions WHERE conversationId = :conversationId")
    suspend fun deleteForConversation(conversationId: Long)

    @Query("DELETE FROM pending_actions")
    suspend fun deleteAll()
}

@Dao
interface WorkerRunDao {
    @Query("SELECT * FROM worker_runs ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<WorkerRunEntity>>

    @Query("SELECT * FROM worker_runs ORDER BY startedAt DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 20): List<WorkerRunEntity>

    @Insert
    suspend fun insert(run: WorkerRunEntity)

    @Query("DELETE FROM worker_runs")
    suspend fun deleteAll()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY updatedAt ASC")
    suspend fun getAll(): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE id = :id")
    suspend fun getById(id: Long): MemoryEntity?

    @Query("SELECT * FROM memories WHERE sourceConversationId = :conversationId LIMIT 1")
    suspend fun getByConversation(conversationId: Long): MemoryEntity?

    @Insert
    suspend fun insert(memory: MemoryEntity): Long

    @Update
    suspend fun update(memory: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM memories")
    suspend fun deleteAll()
}

@Dao
interface WatchDao {
    @Query("SELECT * FROM watches ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<WatchEntity>>

    @Query("SELECT * FROM watches WHERE status = 'ACTIVE' ORDER BY createdAt DESC")
    fun observeActive(): Flow<List<WatchEntity>>

    @Query("SELECT * FROM watches WHERE status = 'ACTIVE' ORDER BY createdAt ASC")
    suspend fun getAllActive(): List<WatchEntity>

    @Query("SELECT * FROM watches ORDER BY createdAt DESC")
    suspend fun getAll(): List<WatchEntity>

    @Query("SELECT * FROM watches WHERE id = :id")
    suspend fun getById(id: Long): WatchEntity?

    @Query("UPDATE watches SET eventNotified = 1 WHERE id = :id AND eventNotified = 0 AND status = 'ACTIVE'")
    suspend fun markEventNotified(id: Long): Int

    @Insert
    suspend fun insert(watch: WatchEntity): Long

    @Update
    suspend fun update(watch: WatchEntity)

    @Query("DELETE FROM watches WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM watches")
    suspend fun deleteAll()
}

@Dao
interface WebSourceDao {
    @Query("SELECT * FROM web_sources WHERE conversationId = :conversationId ORDER BY id ASC")
    fun observeForConversation(conversationId: Long): Flow<List<WebSourceEntity>>

    @Query("SELECT * FROM web_sources WHERE conversationId = :conversationId ORDER BY id ASC")
    suspend fun getAllForConversation(conversationId: Long): List<WebSourceEntity>

    @Query("SELECT * FROM web_sources WHERE conversationId = :conversationId AND sourceKey = :sourceKey LIMIT 1")
    suspend fun getByKey(conversationId: Long, sourceKey: String): WebSourceEntity?

    @Insert
    suspend fun insert(source: WebSourceEntity): Long

    @Insert
    suspend fun insertAll(sources: List<WebSourceEntity>)

    @Update
    suspend fun update(source: WebSourceEntity)

    @Query("UPDATE web_sources SET messageId = :messageId WHERE conversationId = :conversationId AND messageId IS NULL")
    suspend fun bindPending(conversationId: Long, messageId: Long): Int

    @Query("DELETE FROM web_sources WHERE conversationId = :conversationId")
    suspend fun deleteForConversation(conversationId: Long)

    @Query("DELETE FROM web_sources")
    suspend fun deleteAll()
}
