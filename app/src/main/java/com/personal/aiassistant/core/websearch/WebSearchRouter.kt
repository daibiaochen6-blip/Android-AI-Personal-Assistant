package com.personal.aiassistant.core.websearch

import com.personal.aiassistant.domain.WebSearchMode

/**
 * Decides which backend handles a request based on the user's configured mode:
 * - OPEN_WEBSEARCH: only the Open-WebSearch daemon.
 * - AUTO: daemon first, fall back to the direct API provider when the daemon fails.
 * - DIRECT: only the existing Brave/Tavily/Serper/custom provider.
 */
class WebSearchRouter(
    private val openWebSearch: WebSearchBackend,
    private val direct: WebSearchBackend,
    private val modeProvider: suspend () -> WebSearchMode,
    private val directConfigured: suspend () -> Boolean = { false }
) {
    suspend fun mode(): WebSearchMode = modeProvider()

    suspend fun search(request: WebSearchRequest): BackendSearchResponse {
        return when (modeProvider()) {
            WebSearchMode.OPEN_WEBSEARCH -> openWebSearch.search(request)
            WebSearchMode.DIRECT -> direct.search(request)
            WebSearchMode.AUTO -> {
                try {
                    openWebSearch.search(request)
                } catch (e: BackendException) {
                    if (directConfigured()) {
                        try {
                            direct.search(request)
                        } catch (fallbackError: BackendException) {
                            throw BackendException(
                                kind = fallbackError.kind,
                                message = "Open-WebSearch 不可用（${e.message}），直连 API 也失败：${fallbackError.message}",
                                retryable = false
                            )
                        }
                    } else {
                        throw BackendException(
                            kind = e.kind,
                            message = "Open-WebSearch 不可用：${e.message} 可在“我的 → 联网搜索”测试连接，或切换到直连 API。",
                            retryable = e.retryable,
                            httpCode = e.httpCode,
                            errorCode = e.errorCode
                        )
                    }
                }
            }
        }
    }

    suspend fun fetch(request: WebFetchRequest): BackendFetchResponse {
        return when (modeProvider()) {
            WebSearchMode.DIRECT -> throw BackendException(
                BackendErrorKind.UNSUPPORTED,
                "当前是直连 API 模式，不支持读取网页正文；请切换为 Open-WebSearch 或自动回退。"
            )
            WebSearchMode.AUTO, WebSearchMode.OPEN_WEBSEARCH -> openWebSearch.fetch(request)
        }
    }

    /** Settings page connectivity test; always targets Open-WebSearch regardless of active mode. */
    suspend fun testOpenWebSearch(baseUrlOverride: String? = null): BackendHealth =
        openWebSearch.health(baseUrlOverride)
}
