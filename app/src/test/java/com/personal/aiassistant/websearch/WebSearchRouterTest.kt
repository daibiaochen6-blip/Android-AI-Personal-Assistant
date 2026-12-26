package com.personal.aiassistant.websearch

import com.personal.aiassistant.core.websearch.BackendErrorKind
import com.personal.aiassistant.core.websearch.BackendException
import com.personal.aiassistant.core.websearch.BackendFetchResponse
import com.personal.aiassistant.core.websearch.BackendHealth
import com.personal.aiassistant.core.websearch.BackendSearchResponse
import com.personal.aiassistant.core.websearch.RawHit
import com.personal.aiassistant.core.websearch.WebFetchRequest
import com.personal.aiassistant.core.websearch.WebSearchBackend
import com.personal.aiassistant.core.websearch.WebSearchRequest
import com.personal.aiassistant.core.websearch.WebSearchRouter
import com.personal.aiassistant.domain.WebSearchMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class RouterFakeBackend(
    override val id: String,
    var onSearch: suspend (WebSearchRequest) -> BackendSearchResponse = {
        BackendSearchResponse(emptyList(), backendId = id)
    },
    var onFetch: suspend (WebFetchRequest) -> BackendFetchResponse = {
        throw BackendException(BackendErrorKind.UNSUPPORTED, "fetch not supported")
    },
    var healthResult: BackendHealth = BackendHealth(true, message = "$id ok")
) : WebSearchBackend {
    var searchCalls = 0
    var fetchCalls = 0

    override suspend fun health(baseUrlOverride: String?): BackendHealth = healthResult

    override suspend fun search(request: WebSearchRequest): BackendSearchResponse {
        searchCalls++
        return onSearch(request)
    }

    override suspend fun fetch(request: WebFetchRequest): BackendFetchResponse {
        fetchCalls++
        return onFetch(request)
    }
}

class WebSearchRouterTest {

    private fun hit(title: String, url: String, engine: String): RawHit =
        RawHit(title, url, "snippet", "Example", engine, 1)

    private fun router(
        mode: WebSearchMode,
        deepSeek: WebSearchBackend? = null,
        builtIn: WebSearchBackend? = null,
        direct: WebSearchBackend = RouterFakeBackend("direct"),
        openWebSearch: WebSearchBackend = RouterFakeBackend("open-websearch"),
        directConfigured: Boolean = false
    ): WebSearchRouter = WebSearchRouter(
        openWebSearch = openWebSearch,
        direct = direct,
        modeProvider = { mode },
        directConfigured = { directConfigured },
        deepSeek = deepSeek,
        builtIn = builtIn
    )

    @Test
    fun autoPrefersDeepSeekWhenItSucceeds() = runBlocking {
        val deepSeek = RouterFakeBackend(
            id = "deepseek",
            onSearch = {
                BackendSearchResponse(
                    hits = listOf(hit("DS", "https://example.com/ds", "deepseek")),
                    effectiveEngines = listOf("deepseek"),
                    backendId = "deepseek"
                )
            }
        )
        val builtIn = RouterFakeBackend(
            id = "builtin",
            onSearch = {
                BackendSearchResponse(
                    hits = listOf(hit("BI", "https://example.com/bi", "bing")),
                    effectiveEngines = listOf("bing"),
                    backendId = "builtin"
                )
            }
        )
        val result = router(WebSearchMode.AUTO, deepSeek = deepSeek, builtIn = builtIn)
            .search(WebSearchRequest(listOf("q")))
        assertEquals("deepseek", result.backendId)
        assertEquals(1, deepSeek.searchCalls)
        assertEquals(0, builtIn.searchCalls)
    }

    @Test
    fun autoFallsBackToBuiltInWhenDeepSeekIsNotConfiguredOrFails() = runBlocking {
        val deepSeek = RouterFakeBackend(
            id = "deepseek",
            onSearch = { throw BackendException(BackendErrorKind.NOT_CONFIGURED, "未配置 DeepSeek Key") }
        )
        val builtIn = RouterFakeBackend(
            id = "builtin",
            onSearch = {
                BackendSearchResponse(
                    hits = listOf(hit("BI", "https://example.com/bi", "bing")),
                    effectiveEngines = listOf("bing"),
                    backendId = "builtin"
                )
            }
        )
        val result = router(WebSearchMode.AUTO, deepSeek = deepSeek, builtIn = builtIn)
            .search(WebSearchRequest(listOf("q")))
        assertEquals("builtin", result.backendId)
        assertEquals(1, builtIn.searchCalls)
    }

    @Test
    fun builtInModeNeverCallsDeepSeek() = runBlocking {
        val deepSeek = RouterFakeBackend(
            id = "deepseek",
            onSearch = {
                BackendSearchResponse(
                    hits = listOf(hit("DS", "https://example.com/ds", "deepseek")),
                    backendId = "deepseek"
                )
            }
        )
        val builtIn = RouterFakeBackend(
            id = "builtin",
            onSearch = {
                BackendSearchResponse(
                    hits = listOf(hit("BI", "https://example.com/bi", "bing")),
                    backendId = "builtin"
                )
            }
        )
        val result = router(WebSearchMode.BUILTIN, deepSeek = deepSeek, builtIn = builtIn)
            .search(WebSearchRequest(listOf("q")))
        assertEquals("builtin", result.backendId)
        assertEquals(0, deepSeek.searchCalls)
        assertEquals(1, builtIn.searchCalls)
    }

    @Test
    fun deepSeekModePropagatesErrorInsteadOfFallingBack() = runBlocking {
        val deepSeek = RouterFakeBackend(
            id = "deepseek",
            onSearch = { throw BackendException(BackendErrorKind.HTTP, "余额不足", httpCode = 402) }
        )
        val builtIn = RouterFakeBackend(id = "builtin")
        try {
            router(WebSearchMode.DEEPSEEK, deepSeek = deepSeek, builtIn = builtIn)
                .search(WebSearchRequest(listOf("q")))
            throw AssertionError("Expected BackendException")
        } catch (e: BackendException) {
            assertTrue(e.message!!.contains("余额不足"))
            assertEquals(0, builtIn.searchCalls)
        }
    }

    @Test
    fun autoFetchFallsBackFromDeepSeekToBuiltIn() = runBlocking {
        val deepSeek = RouterFakeBackend(
            id = "deepseek",
            onFetch = { throw BackendException(BackendErrorKind.ENVELOPE, "网页读取失败", httpCode = 404) }
        )
        val builtIn = RouterFakeBackend(
            id = "builtin",
            onFetch = { req ->
                BackendFetchResponse(
                    url = req.url,
                    finalUrl = req.url,
                    title = "BuiltIn Page",
                    content = "hello",
                    backendId = "builtin"
                )
            }
        )
        val page = router(WebSearchMode.AUTO, deepSeek = deepSeek, builtIn = builtIn)
            .fetch(WebFetchRequest(url = "https://example.com/a"))
        assertEquals("builtin", page.backendId)
        assertEquals("BuiltIn Page", page.title)
        assertEquals(1, deepSeek.fetchCalls)
        assertEquals(1, builtIn.fetchCalls)
    }

    @Test
    fun autoReportsCombinedErrorWhenAllBackendsFail() = runBlocking {
        val deepSeek = RouterFakeBackend(
            id = "deepseek",
            onSearch = { throw BackendException(BackendErrorKind.NOT_CONFIGURED, "未配置 DeepSeek") }
        )
        val builtIn = RouterFakeBackend(
            id = "builtin",
            onSearch = { throw BackendException(BackendErrorKind.UNREACHABLE, "必应不可达") }
        )
        try {
            router(WebSearchMode.AUTO, deepSeek = deepSeek, builtIn = builtIn)
                .search(WebSearchRequest(listOf("q")))
            throw AssertionError("Expected BackendException")
        } catch (e: BackendException) {
            assertTrue(e.message!!.contains("DeepSeek 搜索"))
            assertTrue(e.message!!.contains("内置免 Key"))
        }
    }

    @Test
    fun testConnectionDispatchesToSelectedBackend() = runBlocking {
        val deepSeek = RouterFakeBackend(
            id = "deepseek",
            healthResult = BackendHealth(false, message = "未配置 DeepSeek Key")
        )
        val builtIn = RouterFakeBackend(
            id = "builtin",
            healthResult = BackendHealth(true, message = "必应 RSS 正常")
        )
        val autoHealth = router(WebSearchMode.AUTO, deepSeek = deepSeek, builtIn = builtIn)
            .testConnection(WebSearchMode.AUTO)
        assertTrue(autoHealth.reachable)
        assertTrue(autoHealth.message.contains("必应 RSS 正常"))
        assertTrue(autoHealth.message.contains("未启用"))

        val builtInHealth = router(WebSearchMode.BUILTIN, deepSeek = deepSeek, builtIn = builtIn)
            .testConnection(WebSearchMode.BUILTIN)
        assertTrue(builtInHealth.reachable)
    }
}
