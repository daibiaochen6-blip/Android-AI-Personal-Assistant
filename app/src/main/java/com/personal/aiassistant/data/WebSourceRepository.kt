package com.personal.aiassistant.data

import com.personal.aiassistant.core.database.WebSourceDao
import com.personal.aiassistant.core.database.WebSourceEntity
import com.personal.aiassistant.core.websearch.SessionSource
import com.personal.aiassistant.core.websearch.WebSourceStore
import kotlinx.coroutines.flow.Flow

/** Persists cited web sources and binds them to the assistant message that used them. */
class WebSourceRepository(
    private val dao: WebSourceDao
) : WebSourceStore {
    fun observeForConversation(conversationId: Long): Flow<List<WebSourceEntity>> =
        dao.observeForConversation(conversationId)

    override suspend fun saveSources(conversationId: Long, sources: List<SessionSource>) {
        for (source in sources) {
            if (source.sourceKey.isBlank()) continue
            val existing = dao.getByKey(conversationId, source.sourceKey)
            if (existing == null) {
                dao.insert(
                    WebSourceEntity(
                        conversationId = conversationId,
                        sourceKey = source.sourceKey,
                        url = source.url,
                        canonicalUrl = source.canonicalUrl,
                        title = source.title,
                        siteName = source.siteName,
                        snippet = source.snippet.take(400),
                        engine = source.engine,
                        backend = source.backend,
                        fetchedAt = source.fetchedAt,
                        contentExcerpt = source.contentExcerpt.take(2000),
                        contentHash = source.contentHash
                    )
                )
            } else {
                dao.update(
                    existing.copy(
                        url = source.url.ifBlank { existing.url },
                        canonicalUrl = source.canonicalUrl.ifBlank { existing.canonicalUrl },
                        title = source.title.ifBlank { existing.title },
                        siteName = source.siteName.ifBlank { existing.siteName },
                        snippet = source.snippet.ifBlank { existing.snippet }.take(400),
                        engine = source.engine.ifBlank { existing.engine },
                        backend = source.backend.ifBlank { existing.backend },
                        fetchedAt = source.fetchedAt ?: existing.fetchedAt,
                        contentExcerpt = source.contentExcerpt.take(2000).ifBlank { existing.contentExcerpt },
                        contentHash = source.contentHash.ifBlank { existing.contentHash }
                    )
                )
            }
        }
    }

    suspend fun bindPendingToMessage(conversationId: Long, messageId: Long) {
        dao.bindPending(conversationId, messageId)
    }

    suspend fun deleteForConversation(conversationId: Long) {
        dao.deleteForConversation(conversationId)
    }

    suspend fun clearAll() {
        dao.deleteAll()
    }
}
