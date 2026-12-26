package com.personal.aiassistant.core.websearch

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps [S1]..[Sn] source numbering stable across tool calls in the same conversation so the model
 * can cite `[S1]` in a follow-up `web_fetch` or answer. In-memory only; a session expires after
 * [ttlMillis] of inactivity so stale citations are never reused for a much later turn.
 */
class SearchSessionCache(
    private val ttlMillis: Long = 15 * 60_000L,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val maxEntries: Int = 60
) {
    private class Session(
        var touchedAt: Long,
        val entries: LinkedHashMap<String, SessionSource> = LinkedHashMap()
    )

    private val mutex = Mutex()
    private val sessions = HashMap<Long, Session>()

    suspend fun register(conversationId: Long, drafts: List<SessionSource>): List<SessionSource> =
        mutex.withLock {
            if (drafts.isEmpty()) return emptyList()
            val t = now()
            val session = sessions[conversationId]?.takeIf { t - it.touchedAt <= ttlMillis }
                ?: Session(t).also { sessions[conversationId] = it }
            session.touchedAt = t
            var nextIndex = (session.entries.values
                .mapNotNull { it.sourceKey.removePrefix("S").toIntOrNull() }
                .maxOrNull() ?: 0) + 1

            val result = drafts.map { draft ->
                val existing = session.entries[draft.sourceKey]
                    ?: session.entries.values.firstOrNull { it.canonicalUrl == draft.canonicalUrl }
                if (existing != null) {
                    val merged = existing.copy(
                        url = draft.url.ifBlank { existing.url },
                        title = draft.title.ifBlank { existing.title },
                        siteName = draft.siteName.ifBlank { existing.siteName },
                        snippet = draft.snippet.ifBlank { existing.snippet },
                        engine = draft.engine.ifBlank { existing.engine },
                        backend = draft.backend.ifBlank { existing.backend },
                        fetchedAt = draft.fetchedAt ?: existing.fetchedAt,
                        contentExcerpt = draft.contentExcerpt.ifBlank { existing.contentExcerpt },
                        contentHash = draft.contentHash.ifBlank { existing.contentHash },
                        truncated = draft.truncated || existing.truncated
                    )
                    session.entries[existing.sourceKey] = merged
                    merged
                } else {
                    val created = draft.copy(sourceKey = "S${nextIndex++}")
                    session.entries[created.sourceKey] = created
                    created
                }
            }
            while (session.entries.size > maxEntries) {
                val oldestKey = session.entries.keys.firstOrNull() ?: break
                session.entries.remove(oldestKey)
            }
            result
        }

    suspend fun get(conversationId: Long, sourceKey: String): SessionSource? = mutex.withLock {
        live(conversationId)?.entries?.get(sourceKey)
    }

    suspend fun find(conversationId: Long, canonicalUrl: String): SessionSource? = mutex.withLock {
        live(conversationId)?.entries?.values?.firstOrNull { it.canonicalUrl == canonicalUrl }
    }

    suspend fun snapshot(conversationId: Long): List<SessionSource> = mutex.withLock {
        live(conversationId)?.entries?.values?.toList().orEmpty()
    }

    suspend fun clear(conversationId: Long) {
        mutex.withLock { sessions.remove(conversationId) }
    }

    suspend fun clearAll() {
        mutex.withLock { sessions.clear() }
    }

    private fun live(conversationId: Long): Session? {
        val session = sessions[conversationId] ?: return null
        if (now() - session.touchedAt > ttlMillis) {
            sessions.remove(conversationId)
            return null
        }
        return session
    }
}
