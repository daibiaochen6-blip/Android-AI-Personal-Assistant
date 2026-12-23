package com.personal.aiassistant.data.email

import com.personal.aiassistant.domain.EmailDraft
import com.personal.aiassistant.domain.EmailSummary
import com.personal.aiassistant.domain.EmailThread

/**
 * Extension point for email backends. Phase 1 ships only this contract plus an unconfigured
 * provider; Gmail API and IMAP implementations can be added behind the same interface later.
 *
 * Deliberately no send method: the first release never sends email automatically.
 */
interface EmailProvider {
    val id: String
    val displayName: String

    suspend fun isConfigured(): Boolean

    /** Returns unread messages, newest first. Returns an empty list when not configured. */
    suspend fun listUnread(limit: Int): List<EmailSummary>

    /** Full-text search is implementation-specific; returns an empty list when not configured. */
    suspend fun search(query: String, limit: Int): List<EmailSummary>

    /** Loads a thread for summarization. Returns null when unavailable. */
    suspend fun summarizeThread(threadId: String): EmailThread?

    /**
     * Produces a local reply draft. The draft is never sent by the app.
     * Returns null when no provider is configured.
     */
    suspend fun createReplyDraft(messageId: String): EmailDraft?
}

class UnconfiguredEmailProvider : EmailProvider {
    override val id: String = "none"
    override val displayName: String = "Not connected"
    override suspend fun isConfigured(): Boolean = false
    override suspend fun listUnread(limit: Int): List<EmailSummary> = emptyList()
    override suspend fun search(query: String, limit: Int): List<EmailSummary> = emptyList()
    override suspend fun summarizeThread(threadId: String): EmailThread? = null
    override suspend fun createReplyDraft(messageId: String): EmailDraft? = null
}

class EmailRepository(private val provider: EmailProvider) {
    val providerName: String get() = provider.displayName

    suspend fun isConfigured(): Boolean = provider.isConfigured()

    suspend fun listUnread(limit: Int = 10): List<EmailSummary> {
        if (!provider.isConfigured()) return emptyList()
        return runCatching { provider.listUnread(limit) }.getOrDefault(emptyList())
    }

    suspend fun search(query: String, limit: Int = 10): List<EmailSummary> {
        if (!provider.isConfigured()) return emptyList()
        return runCatching { provider.search(query, limit) }.getOrDefault(emptyList())
    }

    suspend fun summarizeThread(threadId: String): EmailThread? {
        if (!provider.isConfigured()) return null
        return runCatching { provider.summarizeThread(threadId) }.getOrNull()
    }

    suspend fun createReplyDraft(messageId: String): EmailDraft? {
        if (!provider.isConfigured()) return null
        return runCatching { provider.createReplyDraft(messageId) }.getOrNull()
    }
}
