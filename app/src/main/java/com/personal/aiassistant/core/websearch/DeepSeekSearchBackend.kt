package com.personal.aiassistant.core.websearch

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class DeepSeekToolsConfig(
    val apiKey: String = "",
    val baseUrl: String = "https://api.deepseek.com/v1",
    val timeoutSec: Int = 40,
    /** Optional explicit tools origin (used by tests); when null it is derived from the DeepSeek base URL. */
    val toolsBaseUrl: String? = null
)

/**
 * DeepSeek official standalone search & fetch APIs:
 * `POST https://api.deepseek.com/v1/tools/search` and `POST .../v1/tools/fetch`.
 * Reuses the DeepSeek API key already configured for chat; no extra signup or local daemon.
 * Independent calls are billed per successful request (~¥0.005 each), failures are not billed.
 */
class DeepSeekSearchBackend(
    private val client: OkHttpClient,
    private val config: suspend () -> DeepSeekToolsConfig,
    private val retryDelaysMs: List<Long> = listOf(400L, 1200L)
) : WebSearchBackend {
    override val id: String = "deepseek"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun health(baseUrlOverride: String?): BackendHealth {
        return try {
            requireConfig()
            BackendHealth(
                reachable = true,
                message = "DeepSeek 搜索已就绪：复用“模型服务”里的 DeepSeek 官方 API Key，搜索和网页读取由 DeepSeek 服务端完成。" +
                    "独立接口按成功请求计费（约 ¥0.005/次，1000 次约 ¥5；失败或搜索无结果不计费）。"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendException) {
            BackendHealth(reachable = false, message = e.message ?: "DeepSeek 搜索不可用")
        } catch (e: Exception) {
            BackendHealth(reachable = false, message = e.message ?: "DeepSeek 搜索不可用")
        }
    }

    private data class Endpoint(val toolsOrigin: String, val apiKey: String, val timeoutSec: Int)

    private suspend fun requireConfig(): Endpoint {
        val cfg = config()
        val key = cfg.apiKey.trim()
        if (key.isBlank()) {
            throw BackendException(
                BackendErrorKind.NOT_CONFIGURED,
                "尚未填写 DeepSeek 官方 API Key。请到“我的 → 模型服务”填写，或把联网搜索切换为“内置免 Key”。"
            )
        }
        val toolsOverride = cfg.toolsBaseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        if (toolsOverride != null) {
            val parsed = toolsOverride.toHttpUrlOrNull()
                ?: throw BackendException(
                    BackendErrorKind.INVALID_URL,
                    "DeepSeek 搜索地址无效：${toolsOverride.take(80)}"
                )
            val origin = buildString {
                append(parsed.scheme).append("://").append(parsed.host)
                if (parsed.port != 443 && parsed.port != 80) append(':').append(parsed.port)
            }
            return Endpoint(origin, key, cfg.timeoutSec)
        }
        val base = cfg.baseUrl.trim().toHttpUrlOrNull()
            ?: throw BackendException(
                BackendErrorKind.NOT_CONFIGURED,
                "“模型服务”的 Base URL 无效，无法启用 DeepSeek 搜索。"
            )
        val host = base.host.lowercase()
        if (host != "deepseek.com" && !host.endsWith(".deepseek.com")) {
            throw BackendException(
                BackendErrorKind.NOT_CONFIGURED,
                "DeepSeek 搜索只能复用 DeepSeek 官方接口（当前 Base URL 是 ${base.host}）。" +
                    "请把“模型服务”的 Base URL 设为 https://api.deepseek.com/v1 并填写 DeepSeek Key；" +
                    "如果你用的是其他模型服务，请选择“内置免 Key”或 Open-WebSearch。"
            )
        }
        val origin = buildString {
            append(base.scheme).append("://").append(base.host)
            if (base.port != 443 && base.port != 80) append(':').append(base.port)
        }
        return Endpoint(origin, key, cfg.timeoutSec)
    }

    override suspend fun search(request: WebSearchRequest): BackendSearchResponse {
        val endpoint = requireConfig()
        val queries = request.queries.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (queries.isEmpty()) {
            throw BackendException(BackendErrorKind.INVALID_URL, "搜索关键词为空。")
        }
        val hits = mutableListOf<RawHit>()
        val failures = mutableListOf<EngineFailure>()
        var lastError: BackendException? = null
        for (query in queries) {
            currentCoroutineContext().ensureActive()
            val payload = buildJsonObject {
                put("query", query)
                put("count", request.limitPerQuery.coerceIn(1, 50))
                put("need_content", false)
            }
            val body = try {
                postWithRetry("${endpoint.toolsOrigin}/v1/tools/search", payload.toString(), endpoint)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackendException) {
                lastError = e
                failures.add(EngineFailure("deepseek", e.message ?: "搜索失败"))
                if (e.kind == BackendErrorKind.NOT_CONFIGURED ||
                    e.kind == BackendErrorKind.UNREACHABLE ||
                    e.httpCode == 401 ||
                    e.httpCode == 402 ||
                    e.httpCode == 403
                ) {
                    break
                }
                continue
            }
            val root = parseJsonObject(body)
            val results = root.array("results").orEmpty()
            results.forEachIndexed { index, element ->
                val obj = element as? JsonObject ?: return@forEachIndexed
                val url = obj.str("url") ?: return@forEachIndexed
                if (url.isBlank()) return@forEachIndexed
                hits.add(
                    RawHit(
                        title = (obj.str("title") ?: url).trim(),
                        url = url.trim(),
                        snippet = (obj.str("summary") ?: obj.str("snippet") ?: "").trim(),
                        source = obj.str("site_name") ?: deepSeekHostOf(url),
                        engine = "deepseek",
                        rank = index + 1
                    )
                )
            }
        }
        if (hits.isEmpty()) {
            lastError?.let { throw it }
            if (failures.isNotEmpty()) {
                throw BackendException(
                    BackendErrorKind.ENVELOPE,
                    "DeepSeek 搜索失败：${failures.joinToString("；") { it.message }}",
                    retryable = false
                )
            }
        }
        return BackendSearchResponse(
            hits = hits,
            partialFailures = failures.distinctBy { it.engine to it.message },
            effectiveEngines = if (hits.isNotEmpty()) listOf("deepseek") else emptyList(),
            backendId = id
        )
    }

    override suspend fun fetch(request: WebFetchRequest): BackendFetchResponse {
        val endpoint = requireConfig()
        val guard = PublicUrlGuard.check(request.url)
        if (guard is PublicUrlGuard.Result.Rejected) {
            throw BackendException(BackendErrorKind.BLOCKED, "已拒绝读取该网址：${guard.reason}")
        }
        val url = request.url.trim()
        val payload = buildJsonObject { put("url", url) }
        val body = postWithRetry("${endpoint.toolsOrigin}/v1/tools/fetch", payload.toString(), endpoint)
        val root = parseJsonObject(body)
        val title = root.str("title").orEmpty()
        val content = root.str("content").orEmpty()
        if (content.isBlank()) {
            throw BackendException(
                BackendErrorKind.ENVELOPE,
                "DeepSeek 没有返回网页正文（可能页面需要登录、被目标站点拦截或没有可提取内容）。",
                retryable = false,
                httpCode = 404
            )
        }
        return BackendFetchResponse(
            url = url,
            finalUrl = url,
            contentType = "text/markdown",
            title = title.ifBlank { deepSeekHostOf(url) },
            retrievalMethod = "deepseek-fetch",
            truncated = false,
            content = content,
            excerpt = content.take(300),
            siteName = deepSeekHostOf(url),
            links = emptyList(),
            readabilityApplied = true,
            backendId = id
        )
    }

    private suspend fun postWithRetry(url: String, body: String, endpoint: Endpoint): String {
        val attempts = retryDelaysMs.size + 1
        var attempt = 0
        var last: BackendException? = null
        while (attempt < attempts) {
            currentCoroutineContext().ensureActive()
            try {
                return postJson(url, body, endpoint)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackendException) {
                last = e
                if (!e.retryable || attempt == attempts - 1) throw e
                delay(retryDelaysMs.getOrElse(attempt) { retryDelaysMs.lastOrNull() ?: 400L })
                attempt++
            }
        }
        throw last ?: BackendException(BackendErrorKind.UNREACHABLE, "DeepSeek 搜索请求失败。")
    }

    private suspend fun postJson(url: String, body: String, endpoint: Endpoint): String {
        val httpUrl = url.toHttpUrlOrNull()
            ?: throw BackendException(BackendErrorKind.INVALID_URL, "无效地址：$url")
        val request = Request.Builder()
            .url(httpUrl)
            .header("Authorization", "Bearer ${endpoint.apiKey}")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json; charset=utf-8")
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val timeout = endpoint.timeoutSec.coerceIn(5, 120).toLong()
        val callClient = client.newBuilder()
            .connectTimeout(minOf(timeout, 10L), TimeUnit.SECONDS)
            .readTimeout(timeout, TimeUnit.SECONDS)
            .writeTimeout(minOf(timeout, 15L), TimeUnit.SECONDS)
            .callTimeout(timeout + 5L, TimeUnit.SECONDS)
            .build()
        val (code, responseBody) = withContext(Dispatchers.IO) {
            val call = callClient.newCall(request)
            val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
            try {
                call.execute().use { response -> response.code to response.body?.string().orEmpty() }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                val reason = when (e) {
                    is SocketTimeoutException -> "请求超时"
                    is ConnectException -> "连接被拒绝"
                    is UnknownHostException -> "无法解析主机名"
                    else -> e.message ?: e.javaClass.simpleName
                }
                throw BackendException(BackendErrorKind.UNREACHABLE, "无法连接 DeepSeek 搜索接口（$reason）。", retryable = true)
            } finally {
                handle?.dispose()
            }
        }
        if (code !in 200..299) throw mapHttpError(code, responseBody)
        return responseBody
    }

    private fun mapHttpError(code: Int, body: String): BackendException {
        val message = runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            val err = root["error"] as? JsonObject
            err?.str("message") ?: root.str("message")
        }.getOrNull().orEmpty()
        val detail = message.take(180)
        return when (code) {
            401 -> BackendException(
                BackendErrorKind.HTTP,
                "DeepSeek API Key 无效或未填写，请到“我的 → 模型服务”检查。",
                retryable = false,
                httpCode = code,
                errorCode = "unauthorized"
            )
            402 -> BackendException(
                BackendErrorKind.HTTP,
                "DeepSeek 账户余额不足（搜索接口按成功请求计费，约 ¥0.005/次）。请充值或把联网搜索切换为“内置免 Key”。",
                retryable = false,
                httpCode = code,
                errorCode = "insufficient_balance"
            )
            403 -> BackendException(
                BackendErrorKind.HTTP,
                "DeepSeek 拒绝了该请求（安全策略）${if (detail.isNotBlank()) "：$detail" else ""}",
                retryable = false,
                httpCode = code
            )
            404 -> BackendException(
                BackendErrorKind.ENVELOPE,
                "DeepSeek 未能读取该网页（可能被目标站点拦截、需要登录或没有可提取的正文）。",
                retryable = false,
                httpCode = code,
                errorCode = "not_found"
            )
            408, 429, 500, 502, 503, 504 -> BackendException(
                BackendErrorKind.HTTP,
                "DeepSeek 服务繁忙或触发限速（HTTP $code），请稍后重试。",
                retryable = true,
                httpCode = code
            )
            413 -> BackendException(
                BackendErrorKind.HTTP,
                "请求内容过大（HTTP 413）。",
                retryable = false,
                httpCode = code
            )
            else -> BackendException(
                BackendErrorKind.HTTP,
                "DeepSeek 搜索接口出错（HTTP $code）${if (detail.isNotBlank()) "：$detail" else ""}",
                retryable = code >= 500,
                httpCode = code
            )
        }
    }

    private fun parseJsonObject(body: String): JsonObject =
        runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: throw BackendException(BackendErrorKind.PARSE, "DeepSeek 搜索接口返回了无法解析的内容。")

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

private fun deepSeekHostOf(url: String): String =
    url.trim().toHttpUrlOrNull()?.host?.removePrefix("www.") ?: url.trim().take(40)

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray
