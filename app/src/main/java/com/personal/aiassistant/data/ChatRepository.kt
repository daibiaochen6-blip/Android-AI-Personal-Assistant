package com.personal.aiassistant.data

import com.personal.aiassistant.core.database.ConversationDao
import com.personal.aiassistant.core.database.ConversationEntity
import com.personal.aiassistant.core.database.MessageDao
import com.personal.aiassistant.core.database.MessageEntity
import com.personal.aiassistant.core.database.PendingActionDao
import com.personal.aiassistant.core.database.WebSourceDao
import kotlinx.coroutines.flow.Flow

class ChatRepository(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val pendingActionDao: PendingActionDao,
    private val webSourceDao: WebSourceDao
) {
    fun observeConversations(): Flow<List<ConversationEntity>> = conversationDao.observeAll()

    fun observeConversation(id: Long): Flow<ConversationEntity?> = conversationDao.observeById(id)

    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> =
        messageDao.observeForConversation(conversationId)

    suspend fun getConversation(id: Long): ConversationEntity? = conversationDao.getById(id)

    suspend fun createConversation(title: String = "New chat"): Long =
        conversationDao.insert(ConversationEntity(title = title))

    suspend fun deleteConversation(id: Long) {
        pendingActionDao.deleteForConversation(id)
        webSourceDao.deleteForConversation(id)
        conversationDao.deleteById(id)
    }

    suspend fun addMessage(message: MessageEntity): Long {
        val id = messageDao.insert(message)
        conversationDao.touch(message.conversationId)
        if (message.role == "user") {
            val all = messageDao.getAllForConversation(message.conversationId)
            if (all.count { it.role == "user" } == 1) {
                val title = message.content.trim().replace("\n", " ").take(42)
                    .ifEmpty { "New chat" }
                conversationDao.updateTitle(message.conversationId, title)
            }
        }
        return id
    }

    suspend fun updateMessage(message: MessageEntity) = messageDao.update(message)

    suspend fun deleteMessage(id: Long) = messageDao.deleteById(id)

    suspend fun getRecentMessages(conversationId: Long, limit: Int): List<MessageEntity> =
        messageDao.getRecent(conversationId, limit).reversed()

    suspend fun getAllMessages(conversationId: Long): List<MessageEntity> =
        messageDao.getAllForConversation(conversationId)

    suspend fun clearChatHistory() {
        pendingActionDao.deleteAll()
        webSourceDao.deleteAll()
        messageDao.deleteAll()
        conversationDao.deleteAll()
    }
}
