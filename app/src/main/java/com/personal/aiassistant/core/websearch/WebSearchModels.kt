package com.personal.aiassistant.core.websearch

/**
 * Unified request/response models shared by every search backend.
 * Kept free of Android dependencies so the whole web-search layer can be unit tested on the JVM.
 */

data class WebSearchRequest(
    val queries: List<String>,
    /** null/empty = daemon default or engines selected in settings. */
    val engines: List<String>? = null,
    val limitPerQuery: Int = 8,
    /** request / auto / playwright; null = daemon default. */
    val searchMode: String? = null
)

data class RawHit(
    val title: String,
    val url: String,
    val snippet: String,
    val source: String,
    val engine: String,
    val rank: Int
)

data class EngineFailure(
    val engine: String,
    val message: String
)

data class BackendSearchResponse(
    val hits: List<RawHit>,
    val partialFailures: List<EngineFailure> = emptyList(),
    val effectiveEngines: List<String> = emptyList(),
    val backendId: String = ""
)

data class WebFetchRequest(
    val url: String,
    val maxChars: Int = 12000,
    val renderMode: String? = "auto",
    val readability: Boolean = true,
    val includeLinks: Boolean = false
)

data class BackendFetchResponse(
    val url: String,
    val finalUrl: String,
    val contentType: String = "",
    val title: String = "",
    val retrievalMethod: String = "",
    val truncated: Boolean = false,
    val content: String = "",
    val byline: String = "",
    val excerpt: String = "",
    val siteName: String = "",
    val links: List<String> = emptyList(),
    val readabilityApplied: Boolean = true,
    val backendId: String = ""
)

data class BackendHealth(
    val reachable: Boolean,
    val version: String? = null,
    val capabilities: List<String> = emptyList(),
    val effectiveSearchMode: String? = null,
    val playwrightAvailable: Boolean? = null,
    val message: String = ""
)

enum class BackendErrorKind {
    NOT_CONFIGURED,
    UNREACHABLE,
    HTTP,
    ENVELOPE,
    PARSE,
    INVALID_URL,
    BLOCKED,
    UNSUPPORTED,
    CANCELLED
}

class BackendException(
    val kind: BackendErrorKind,
    message: String,
    val retryable: Boolean = false,
    val httpCode: Int? = null,
    val errorCode: String? = null
) : Exception(message)

interface WebSearchBackend {
    val id: String

    /** Checks connectivity. [baseUrlOverride] lets the settings page test an unsaved address. */
    suspend fun health(baseUrlOverride: String? = null): BackendHealth

    suspend fun search(request: WebSearchRequest): BackendSearchResponse

    suspend fun fetch(request: WebFetchRequest): BackendFetchResponse
}

/** A source registered with a stable [sourceKey] such as "S1" for citations. */
data class SessionSource(
    val sourceKey: String = "",
    val url: String,
    val canonicalUrl: String,
    val title: String,
    val siteName: String = "",
    val snippet: String = "",
    val engine: String = "",
    val backend: String = "",
    val fetchedAt: Long? = null,
    /** In memory this may hold up to the requested maxChars; the DB keeps only the first 2000 chars. */
    val contentExcerpt: String = "",
    val contentHash: String = "",
    val truncated: Boolean = false
)

typealias WebProgress = suspend (stage: String, detail: String) -> Unit
