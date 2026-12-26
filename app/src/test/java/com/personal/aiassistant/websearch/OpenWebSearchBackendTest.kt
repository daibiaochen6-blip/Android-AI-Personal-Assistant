package com.personal.aiassistant.websearch

import com.personal.aiassistant.core.websearch.BackendErrorKind
import com.personal.aiassistant.core.websearch.BackendException
import com.personal.aiassistant.core.websearch.OpenWebSearchBackend
import com.personal.aiassistant.core.websearch.OwsConfig
import com.personal.aiassistant.core.websearch.WebFetchRequest
import com.personal.aiassistant.core.websearch.WebSearchRequest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenWebSearchBackendTest {
    private lateinit var server: MockWebServer
    private lateinit var backend: OpenWebSearchBackend

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        backend = OpenWebSearchBackend(
            client = OkHttpClient(),
            config = { OwsConfig(baseUrl = server.url("/").toString().trimEnd('/'), timeoutSec = 5) },
            retryDelaysMs = listOf(1L, 1L)
        )
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private suspend fun expectError(block: suspend () -> Unit): BackendException {
        try {
            block()
        } catch (e: BackendException) {
            return e
        }
        throw AssertionError("Expected BackendException")
    }

    @Test
    fun searchParsesEnvelopeHitsEnginesAndPartialFailures() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"status":"ok","data":{"query":"AI","engines":["bing","baidu"],"totalResults":2,
                "results":[
                  {"title":"标题1","url":"https://example.com/a?utm_source=x","description":"摘要1","source":"Example","engine":"bing"},
                  {"title":"标题二","url":"https://example.org/b","description":"摘要二","source":"Org","engine":"baidu"}
                ],
                "partialFailures":[{"engine":"sogou","message":"timeout"}]}}
                """.trimIndent()
            )
        )
        val result = backend.search(
            WebSearchRequest(queries = listOf("AI"), engines = listOf("bing", "baidu"), limitPerQuery = 5)
        )
        assertEquals(2, result.hits.size)
        assertEquals("https://example.com/a?utm_source=x", result.hits[0].url)
        assertEquals("bing", result.hits[0].engine)
        assertEquals(1, result.hits[0].rank)
        assertEquals(2, result.hits[1].rank)
        assertEquals(listOf("bing", "baidu"), result.effectiveEngines)
        assertEquals(1, result.partialFailures.size)
        assertEquals("sogou", result.partialFailures[0].engine)
        assertEquals("open-websearch", result.backendId)

        val recorded = server.takeRequest()
        assertEquals("/search", recorded.path)
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"query\":\"AI\""))
        assertTrue(body.contains("\"engines\":[\"bing\",\"baidu\"]"))
        assertTrue(body.contains("\"limit\":5"))
    }

    @Test
    fun searchEnvelopeErrorIsTranslatedToChinese() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"status":"error","error":{"code":"engine_error","message":"all engines failed"},"hint":"try bing"}"""
            )
        )
        val error = expectError { backend.search(WebSearchRequest(listOf("AI"))) }
        assertEquals(BackendErrorKind.ENVELOPE, error.kind)
        assertEquals("engine_error", error.errorCode)
        assertTrue(error.message!!.contains("搜索引擎出错"))
        assertTrue(error.message!!.contains("try bing"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun retriesOn5xxThenSucceeds() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"status":"ok","data":{"engines":["bing"],"results":[{"title":"T","url":"https://example.com","description":"D","source":"Example","engine":"bing"}],"partialFailures":[]}}"""
            )
        )
        val result = backend.search(WebSearchRequest(listOf("AI")))
        assertEquals(1, result.hits.size)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun doesNotRetryOn4xx() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(400).setBody(
                """{"status":"error","error":{"code":"invalid_request","message":"bad query"}}"""
            )
        )
        val error = expectError { backend.search(WebSearchRequest(listOf("AI"))) }
        assertEquals(BackendErrorKind.HTTP, error.kind)
        assertEquals(400, error.httpCode)
        assertTrue(error.message!!.contains("请求参数不合法"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun invalidJsonThrowsParseError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html>not json</html>"))
        val error = expectError { backend.search(WebSearchRequest(listOf("AI"))) }
        assertEquals(BackendErrorKind.PARSE, error.kind)
    }

    @Test
    fun fetchParsesPageContentAndSendsExpectedPayload() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"status":"ok","data":{"url":"https://example.com/post","finalUrl":"https://example.com/post",
                "contentType":"text/html","title":"文章标题","retrievalMethod":"request","truncated":true,
                "content":"正文内容","byline":"作者","excerpt":"摘要","siteName":"Example",
                "links":[{"url":"https://example.com/x"}]}}
                """.trimIndent()
            )
        )
        val page = backend.fetch(WebFetchRequest(url = "https://example.com/post", maxChars = 6000))
        assertEquals("文章标题", page.title)
        assertEquals("正文内容", page.content)
        assertTrue(page.truncated)
        assertEquals("Example", page.siteName)
        assertEquals(listOf("https://example.com/x"), page.links)

        val recorded = server.takeRequest()
        assertEquals("/fetch-web", recorded.path)
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"maxChars\":6000"))
        assertTrue(body.contains("\"url\":\"https://example.com/post\""))
    }

    @Test
    fun fetchRejectsPrivateTargetBeforeCallingBackend() = runBlocking {
        val error = expectError {
            backend.fetch(WebFetchRequest(url = "http://127.0.0.1:3210/status"))
        }
        assertEquals(BackendErrorKind.BLOCKED, error.kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun fetchRejectsRedirectToPrivateFinalUrl() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"status":"ok","data":{"url":"https://example.com","finalUrl":"http://192.168.1.1/admin","content":"x"}}"""
            )
        )
        val error = expectError { backend.fetch(WebFetchRequest(url = "https://example.com")) }
        assertEquals(BackendErrorKind.BLOCKED, error.kind)
    }

    @Test
    fun fetchFallsBackToRequestModeWhenAutoFails() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"status":"error","error":{"code":"browser_unavailable","message":"playwright missing"}}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"status":"ok","data":{"url":"https://example.com/post","finalUrl":"https://example.com/post","title":"纯请求","content":"正文","retrievalMethod":"request"}}"""
            )
        )
        val page = backend.fetch(WebFetchRequest(url = "https://example.com/post"))
        assertEquals("纯请求", page.title)
        val first = server.takeRequest().body.readUtf8()
        val second = server.takeRequest().body.readUtf8()
        assertTrue(first.contains("\"renderMode\":\"auto\""))
        assertTrue(second.contains("\"renderMode\":\"request\""))
    }

    @Test
    fun healthReportsVersionCapabilitiesAndPlaywright() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok","data":{"daemon":"running"}}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"status":"ok","data":{"version":"2.2.0","capabilities":["search","fetch-web"],
                "configSummary":{"effectiveSearchMode":"request","playwrightAvailable":false}}}
                """.trimIndent()
            )
        )
        val health = backend.health()
        assertTrue(health.reachable)
        assertEquals("2.2.0", health.version)
        assertEquals("request", health.effectiveSearchMode)
        assertEquals(false, health.playwrightAvailable)
        assertEquals(listOf("search", "fetch-web"), health.capabilities)
        assertTrue(health.message.contains("2.2.0"))
        assertTrue(health.message.contains("未安装"))
    }

    @Test
    fun unreachableServerIsReportedWithHelpfulMessage() = runBlocking {
        val port = server.port
        server.shutdown()
        val health = backend.health("http://127.0.0.1:$port")
        assertFalse(health.reachable)
        assertTrue(health.message.contains("无法连接"))
        assertTrue(health.message.contains("3210"))
    }

    @Test
    fun normalizeBaseUrlStripsMcpSuffixAndTrailingSlashes() {
        assertEquals("http://127.0.0.1:3210", OpenWebSearchBackend.normalizeBaseUrl("http://127.0.0.1:3210/mcp"))
        assertEquals("http://192.168.1.10:3210", OpenWebSearchBackend.normalizeBaseUrl("192.168.1.10:3210/"))
        assertEquals("https://search.example.com", OpenWebSearchBackend.normalizeBaseUrl("https://search.example.com///"))
    }
}
