package com.personal.aiassistant.websearch

import com.personal.aiassistant.core.websearch.BackendErrorKind
import com.personal.aiassistant.core.websearch.BackendException
import com.personal.aiassistant.core.websearch.DeepSeekSearchBackend
import com.personal.aiassistant.core.websearch.DeepSeekToolsConfig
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

class DeepSeekSearchBackendTest {
    private lateinit var server: MockWebServer
    private lateinit var backend: DeepSeekSearchBackend

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        backend = DeepSeekSearchBackend(
            client = OkHttpClient(),
            config = {
                DeepSeekToolsConfig(
                    apiKey = "sk-deepseek-test",
                    baseUrl = "https://api.deepseek.com/v1",
                    timeoutSec = 5,
                    toolsBaseUrl = server.url("/").toString().trimEnd('/')
                )
            },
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
    fun searchParsesResultsAndSendsAuthAndPayload() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"results":[
                  {"rerank_score":2.4,"title":"DeepSeek V4 发布","url":"https://example.com/v4",
                   "snippet":"短摘要","summary":"长摘要内容","content":"","site_name":"Example News",
                   "date":"2026-06-01T00:00:00+00:00","authority":3},
                  {"rerank_score":1.2,"title":"Second","url":"https://other.org/b",
                   "snippet":"S2","summary":"","site_name":null,"date":null,"authority":-1}
                ]}
                """.trimIndent()
            )
        )
        val result = backend.search(WebSearchRequest(listOf("DeepSeek V4 发布"), limitPerQuery = 5))
        assertEquals(2, result.hits.size)
        assertEquals(listOf("deepseek"), result.effectiveEngines)
        assertEquals("deepseek", result.backendId)
        val first = result.hits[0]
        assertEquals("DeepSeek V4 发布", first.title)
        assertEquals("https://example.com/v4", first.url)
        assertEquals("长摘要内容", first.snippet)
        assertEquals("Example News", first.source)
        assertEquals("deepseek", first.engine)
        assertEquals(1, first.rank)
        assertEquals(2, result.hits[1].rank)
        assertEquals("other.org", result.hits[1].source)

        val recorded = server.takeRequest()
        assertEquals("/v1/tools/search", recorded.path)
        assertEquals("Bearer sk-deepseek-test", recorded.getHeader("Authorization"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"query\":\"DeepSeek V4 发布\""))
        assertTrue(body.contains("\"count\":5"))
        assertTrue(body.contains("\"need_content\":false"))
    }

    @Test
    fun fetchReturnsTitleAndMarkdownContent() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"title":"Example article","content":"# Example article\n\nBody text."}"""
            )
        )
        val page = backend.fetch(WebFetchRequest(url = "https://example.com/article"))
        assertEquals("Example article", page.title)
        assertEquals("# Example article\n\nBody text.", page.content)
        assertEquals("https://example.com/article", page.finalUrl)
        assertEquals("deepseek-fetch", page.retrievalMethod)
        assertEquals("deepseek", page.backendId)

        val recorded = server.takeRequest()
        assertEquals("/v1/tools/fetch", recorded.path)
        assertEquals("Bearer sk-deepseek-test", recorded.getHeader("Authorization"))
        assertTrue(recorded.body.readUtf8().contains("\"url\":\"https://example.com/article\""))
    }

    @Test
    fun insufficientBalanceIsMappedToFriendly402MessageWithoutRetry() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(402).setBody(
                """{"error":{"message":"Insufficient Balance","type":"insufficient_balance","param":null,"code":"insufficient_balance"}}"""
            )
        )
        val error = expectError { backend.search(WebSearchRequest(listOf("AI"))) }
        assertEquals(BackendErrorKind.HTTP, error.kind)
        assertEquals(402, error.httpCode)
        assertTrue(error.message!!.contains("余额不足"))
        assertTrue(error.message!!.contains("0.005"))
        assertFalse(error.retryable)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun retriesOn429ThenSucceeds() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"rate limit"}}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"results":[{"title":"T","url":"https://example.com","summary":"S"}]}"""
            )
        )
        val result = backend.search(WebSearchRequest(listOf("AI")))
        assertEquals(1, result.hits.size)
        assertEquals("example.com", result.hits.single().source)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun unauthorized401IsNotRetried() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"invalid key"}}"""))
        val error = expectError { backend.search(WebSearchRequest(listOf("AI"))) }
        assertEquals(401, error.httpCode)
        assertTrue(error.message!!.contains("API Key"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun fetchRejectsPrivateUrlBeforeCallingApi() = runBlocking {
        val error = expectError { backend.fetch(WebFetchRequest(url = "http://127.0.0.1/secret")) }
        assertEquals(BackendErrorKind.BLOCKED, error.kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun notConfiguredForNonDeepSeekProviderOrMissingKey() = runBlocking {
        val openAiBackend = DeepSeekSearchBackend(
            client = OkHttpClient(),
            config = {
                DeepSeekToolsConfig(
                    apiKey = "sk-openai",
                    baseUrl = "https://api.openai.com/v1",
                    timeoutSec = 5
                )
            }
        )
        val providerError = expectError { openAiBackend.search(WebSearchRequest(listOf("AI"))) }
        assertEquals(BackendErrorKind.NOT_CONFIGURED, providerError.kind)
        assertTrue(providerError.message!!.contains("DeepSeek 官方"))

        val noKeyBackend = DeepSeekSearchBackend(
            client = OkHttpClient(),
            config = { DeepSeekToolsConfig(apiKey = "", baseUrl = "https://api.deepseek.com/v1") }
        )
        val health = noKeyBackend.health()
        assertFalse(health.reachable)
        assertTrue(health.message.contains("API Key"))
    }
}
