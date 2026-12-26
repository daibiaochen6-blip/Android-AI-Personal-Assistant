package com.personal.aiassistant.domain

data class ToolResult(
    val success: Boolean,
    val content: String
) {
    companion object {
        fun ok(message: String) = ToolResult(true, message)
        fun error(message: String) = ToolResult(false, message)
    }
}

data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val source: String
)

data class CalendarEvent(
    val id: Long,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val location: String,
    val description: String,
    val calendarId: Long,
    val allDay: Boolean,
    val timezone: String
)

data class EmailSummary(
    val id: String,
    val threadId: String,
    val from: String,
    val subject: String,
    val snippet: String,
    val receivedAt: Long,
    val unread: Boolean
)

data class EmailThread(
    val id: String,
    val subject: String,
    val messages: List<EmailSummary>
)

data class EmailDraft(
    val inReplyToMessageId: String,
    val subject: String,
    val body: String
)

enum class SearchProvider(val label: String) {
    BRAVE("Brave Search"),
    TAVILY("Tavily"),
    SERPER("Serper"),
    CUSTOM("Custom")
}

enum class WebSearchMode(val label: String) {
    /** Zero-config free mode: Bing RSS + direct HTML fetch, no key and no computer required. */
    BUILTIN("内置免 Key"),
    /** Reuses the DeepSeek official API key already configured for chat (paid per successful call). */
    DEEPSEEK("DeepSeek 搜索"),
    /** DeepSeek (when available) -> built-in free -> direct API (when configured). */
    AUTO("自动回退"),
    OPEN_WEBSEARCH("Open-WebSearch"),
    DIRECT("直连 API")
}

object ReminderRepeat {
    const val NONE = "NONE"
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"

    val all = listOf(NONE, DAILY, WEEKLY, MONTHLY)
}

object ReminderStatus {
    const val ACTIVE = "ACTIVE"
    const val COMPLETED = "COMPLETED"
    const val CANCELLED = "CANCELLED"
}

object PendingStatus {
    const val PENDING = "pending"
    const val APPROVED = "approved"
    const val REJECTED = "rejected"
    const val EXECUTED = "executed"
    const val FAILED = "failed"
}

object WatchStatus {
    const val ACTIVE = "ACTIVE"
    const val DONE = "DONE"
    const val CANCELLED = "CANCELLED"
}

object WatchRunMode {
    const val EVENT = "event"
    const val CHECK = "check"
}
