package com.personal.aiassistant.core.websearch

import com.personal.aiassistant.domain.WebSearchMode
import kotlinx.coroutines.CancellationException

/**
 * Decides which backend handles a request based on the user's configured mode:
 * - BUILTIN: zero-config Bing RSS search + direct HTML fetch (default, free, no PC).
 * - DEEPSEEK: DeepSeek official `/v1/tools/search` & `/v1/tools/fetch` using the existing DeepSeek key.
 * - AUTO: DeepSeek (if configured) -> built-in free -> direct API (if configured).
 * - OPEN_WEBSEARCH: self-hosted Open-WebSearch daemon only.
 * - DIRECT: Brave / Tavily / Serper / custom endpoint only.
 */
class WebSearchRouter(
    private val openWebSearch: WebSearchBackend,
    private val direct: WebSearchBackend,
    private val modeProvider: suspend () -> WebSearchMode,
    private val directConfigured: suspend () -> Boolean = { false },
    private val deepSeek: WebSearchBackend? = null,
    private val builtIn: WebSearchBackend? = null
) {
    suspend fun search(request: WebSearchRequest): BackendSearchResponse {
        return when (modeProvider()) {
            WebSearchMode.OPEN_WEBSEARCH -> openWebSearch.search(request)
            WebSearchMode.DIRECT -> direct.search(request)
            WebSearchMode.DEEPSEEK -> deepSeek?.search(request)
                ?: throw BackendException(BackendErrorKind.NOT_CONFIGURED, "DeepSeek 搜索未启用。")
            WebSearchMode.BUILTIN -> builtIn?.search(request)
                ?: throw BackendException(BackendErrorKind.NOT_CONFIGURED, "内置免 Key 搜索未启用。")
            WebSearchMode.AUTO -> searchAuto(request)
        }
    }

    private suspend fun searchAuto(request: WebSearchRequest): BackendSearchResponse {
        val order = mutableListOf<Pair<String, suspend () -> BackendSearchResponse>>()
        deepSeek?.let { backend -> order.add("DeepSeek 搜索" to { backend.search(request) }) }
        builtIn?.let { backend -> order.add("内置免 Key" to { backend.search(request) }) }
        if (directConfigured()) order.add("直连 API" to { direct.search(request) })
        return runWithFallback(order)
    }

    suspend fun fetch(request: WebFetchRequest): BackendFetchResponse {
        return when (modeProvider()) {
            WebSearchMode.OPEN_WEBSEARCH -> openWebSearch.fetch(request)
            WebSearchMode.DIRECT -> throw BackendException(
                BackendErrorKind.UNSUPPORTED,
                "直连搜索 API 不支持读取网页正文，请把搜索模式切换为“内置免 Key”、“DeepSeek 搜索”或 Open-WebSearch。"
            )
            WebSearchMode.DEEPSEEK -> deepSeek?.fetch(request)
                ?: throw BackendException(BackendErrorKind.NOT_CONFIGURED, "DeepSeek 搜索未启用。")
            WebSearchMode.BUILTIN -> builtIn?.fetch(request)
                ?: throw BackendException(BackendErrorKind.NOT_CONFIGURED, "内置免 Key 搜索未启用。")
            WebSearchMode.AUTO -> {
                val order = mutableListOf<Pair<String, suspend () -> BackendFetchResponse>>()
                deepSeek?.let { backend -> order.add("DeepSeek 搜索" to { backend.fetch(request) }) }
                builtIn?.let { backend -> order.add("内置免 Key" to { backend.fetch(request) }) }
                runWithFallback(order)
            }
        }
    }

    private suspend fun <T> runWithFallback(order: List<Pair<String, suspend () -> T>>): T {
        if (order.isEmpty()) {
            throw BackendException(
                BackendErrorKind.NOT_CONFIGURED,
                "没有可用的搜索后端，请到“我的 → 联网搜索”选择“内置免 Key”或配置其他后端。"
            )
        }
        var lastError: BackendException? = null
        val notes = mutableListOf<String>()
        for ((label, call) in order) {
            try {
                return call()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackendException) {
                lastError = e
                notes.add("$label：${e.message?.take(120) ?: e.kind.name}")
            }
        }
        throw BackendException(
            kind = lastError?.kind ?: BackendErrorKind.NOT_CONFIGURED,
            message = "搜索失败 —— ${notes.joinToString("；")}",
            retryable = false,
            httpCode = lastError?.httpCode,
            errorCode = lastError?.errorCode
        )
    }

    /** Tests the currently selected mode; Open-WebSearch accepts an unsaved base URL override. */
    suspend fun testConnection(mode: WebSearchMode, openWebSearchBaseUrl: String? = null): BackendHealth {
        return when (mode) {
            WebSearchMode.OPEN_WEBSEARCH -> openWebSearch.health(openWebSearchBaseUrl)
            WebSearchMode.DIRECT -> direct.health()
            WebSearchMode.DEEPSEEK -> deepSeek?.health()
                ?: BackendHealth(false, message = "DeepSeek 搜索未启用。")
            WebSearchMode.BUILTIN -> builtIn?.health()
                ?: BackendHealth(false, message = "内置免 Key 搜索未启用。")
            WebSearchMode.AUTO -> {
                val deepHealth = deepSeek?.health()
                if (deepHealth?.reachable == true) {
                    BackendHealth(
                        reachable = true,
                        message = "自动模式：${deepHealth.message} 调用失败时会自动回退到内置免 Key 搜索。"
                    )
                } else {
                    val builtHealth = builtIn?.health()
                        ?: BackendHealth(false, message = "内置免 Key 搜索未启用。")
                    val reason = deepHealth?.message?.takeIf { it.isNotBlank() }
                    BackendHealth(
                        reachable = builtHealth.reachable,
                        message = if (reason != null) {
                            "自动模式：DeepSeek 搜索未启用（${reason.take(100)}），将使用内置免 Key。${builtHealth.message}"
                        } else {
                            "自动模式：将使用内置免 Key。${builtHealth.message}"
                        }
                    )
                }
            }
        }
    }
}
