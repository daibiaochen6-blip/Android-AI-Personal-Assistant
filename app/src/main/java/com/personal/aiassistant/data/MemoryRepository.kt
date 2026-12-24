package com.personal.aiassistant.data

import com.personal.aiassistant.core.database.MemoryDao
import com.personal.aiassistant.core.database.MemoryEntity
import kotlinx.coroutines.flow.Flow

class MemoryRepository(private val dao: MemoryDao) {

    fun observeAll(): Flow<List<MemoryEntity>> = dao.observeAll()

    suspend fun getAll(): List<MemoryEntity> = dao.getAll()

    /** Markdown block injected into the assistant's system prompt on every turn. */
    suspend fun getPromptBlock(): String =
        dao.getAll().joinToString("\n\n") { memory ->
            val body = memory.content.trim()
            if (body.startsWith("#")) body else "## ${memory.title}\n$body"
        }.trim()

    suspend fun upsertConversationSummary(
        conversationId: Long,
        markdown: String,
        title: String = "对话记忆"
    ): MemoryEntity {
        val now = System.currentTimeMillis()
        val existing = dao.getByConversation(conversationId)
        return if (existing != null) {
            val updated = existing.copy(title = title, content = markdown, updatedAt = now)
            dao.update(updated)
            updated
        } else {
            val entity = MemoryEntity(
                title = title,
                content = markdown,
                sourceConversationId = conversationId,
                createdAt = now,
                updatedAt = now
            )
            val id = dao.insert(entity)
            entity.copy(id = id)
        }
    }

    suspend fun addManual(title: String, content: String): Long {
        val now = System.currentTimeMillis()
        return dao.insert(
            MemoryEntity(
                title = title.trim().ifEmpty { "手动笔记" },
                content = content.trim(),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun update(id: Long, title: String, content: String) {
        val existing = dao.getById(id) ?: return
        dao.update(
            existing.copy(
                title = title.trim().ifEmpty { existing.title },
                content = content.trim(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun delete(id: Long) = dao.deleteById(id)

    suspend fun deleteAll() = dao.deleteAll()
}
