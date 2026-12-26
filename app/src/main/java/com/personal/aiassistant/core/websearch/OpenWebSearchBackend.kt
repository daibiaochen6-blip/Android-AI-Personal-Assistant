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
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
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

data class OwsConfig(
    val baseUrl: String = OpenWebSearchBackend.DEFAULT_BASE_URL,
    val timeoutSec: Int = 25
)

/**
 * HTTP client for the Open-WebSearch Local Daemon REST API
 * (`GET /health`, `GET /status`, `POST /search`, `POST /fetch-web`).
 * Independent timeouts (cloned client, never touching the long-lived SSE client), retries with
 * exponential backoff for transient failures, and cooperative cancellation via call.cancel().
 */
class OpenWebSearchBackend(
    private val client: OkHttpClient,
    private val config: suspend () -> OwsConfig = { OwsConfig() },
    private val retryDelaysMs: List<Long> = listOf(300L, 900L)
) : WebSearchBackend {
    override val id: String = "open-websearch"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun health(baseUrlOverride: String?): BackendHealth {
        val cfg = config()
        val rawBase = baseUrlOverride?.takeIf { it.isNotBlank() } ?: cfg.baseUrl
        val base = try {
            normalizeBaseUrl(rawBase)
        } catch (e: BackendException) {
            return BackendHealth(reachable = false, message = e.message ?: "Open-WebSearch 地址无效")
        }
        return try {
            val healthBody = getJson("$base/health", timeoutSec = 5)
            val root = runCatching { json.parseToJsonElement(healthBody).jsonObject }.getOrNull()
                ?: return BackendHealth(
                    reachable = false,
                    message = "无法连接 $base：返回内容不是有效 JSON，请确认地址指向 Open-WebSearch Local Daemon（默认端口 3210）。"
                )
            if (root.str("status") == "error") {
                val err = root.obj("error")
                return BackendHealth(
                    reachable = false,
                    message = "Open-WebSearch 返回错误：${err?.str("message") ?: root.str("hint") ?: "未知错误"}"
                )
            }
            var version: String? = null
            var capabilities: List<String> = emptyList()
            var effectiveMode: String? = null
            var playwright: Boolean? = null
            var statusNote = ""
            try {
                val statusBody = getJson("$base/status", timeoutSec = 5)
                val statusRoot = runCatching { json.parseToJsonElement(statusBody).jsonObject }.getOrNull()
                val data = statusRoot?.obj("data") ?: statusRoot
                if (data != null) {
                    version = data.str("version")
                    capabilities = data.array("capabilities")
                        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                        .orEmpty()
                    val summary = data.obj("configSummary")
                    effectiveMode = summary?.str("effectiveSearchMode")
                        ?: summary?.str("searchMode")
                        ?: data.str("effectiveSearchMode")
                    playwright = summary?.bool("playwrightAvailable")
                        ?: data.bool("playwrightAvailable")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusNote = "（/status 详情暂不可用）"
            }
            val message = buildString {
                append("连接成功：Open-WebSearch")
                if (!version.isNullOrBlank()) append(" v$version")
                if (!effectiveMode.isNullOrBlank()) append("，搜索模式：$effectiveMode")
                if (playwright != null) {
                    append("，Playwright：")
                    append(if (playwright == true) "可用" else "未安装（使用纯请求模式）")
                }
                if (capabilities.isNotEmpty()) {
                    append("，能力：${capabilities.joinToString("、")}")
                }
                append(statusNote)
            }
            BackendHealth(
                reachable = true,
                version = version,
                capabilities = capabilities,
                effectiveSearchMode = effectiveMode,
                playwrightAvailable = playwright,
                message = message
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendException) {
            BackendHealth(reachable = false, message = connectionHelp(base, e.message ?: "无法连接"))
        } catch (e: Exception) {
            BackendHealth(reachable = false, message = connectionHelp(base, e.message ?: e.javaClass.simpleName))
        }
    }

    private fun connectionHelp(base: String, reason: String): String =
        "无法连接 $base：$reason\n排查建议：确认已在电脑/NAS 或 Termux 运行 open-websearch serve；" +
            "Docker 镜像默认启动的是 3000 端口 MCP，需要把启动命令覆盖为 node build/index.js serve --host 0.0.0.0 --port 3210；" +
            "daemon 在电脑上时请填写局域网 IP（如 http://192.168.1.10:3210）并确保手机与它在同一 Wi-Fi；" +
            "daemon 没有鉴权，请只在可信局域网或 VPN 内使用。"

    override suspend fun search(request: WebSearchRequest): BackendSearchResponse {
        val cfg = config()
        val base = normalizeBaseUrl(cfg.baseUrl)
        val queries = request.queries.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (queries.isEmpty()) {
            throw BackendException(BackendErrorKind.INVALID_URL, "搜索关键词为空。")
        }
        val allHits = mutableListOf<RawHit>()
        val failures = mutableListOf<EngineFailure>()
        val enginesUsed = LinkedHashSet<String>()
        var lastFatal: BackendException? = null

        for (query in queries) {
            currentCoroutineContext().ensureActive()
            val payload = buildJsonObject {
                put("query", query)
                put("limit", request.limitPerQuery.coerceIn(1, 50))
                if (!request.engines.isNullOrEmpty()) {
                    putJsonArray("engines") { request.engines.forEach { add(it) } }
                }
                if (!request.searchMode.isNullOrBlank()) {
                    put("searchMode", request.searchMode)
                }
            }
            val body = try {
                postWithRetry("$base/search", payload.toString(), timeoutSec = cfg.timeoutSec)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackendException) {
                if (allHits.isEmpty() && e.kind == BackendErrorKind.UNREACHABLE) {
                    lastFatal = e
                    break
                }
                failures.add(EngineFailure("搜索", e.message ?: "搜索失败"))
                continue
            }
            val root = parseEnvelope(body, "$base/search")
            val data = root.obj("data")
                ?: throw BackendException(BackendErrorKind.PARSE, "搜索服务返回的数据格式不完整。")
            enginesUsed.addAll(data.array("engines")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty())
            val queryFailures = parsePartialFailures(data.array("partialFailures"))
            failures.addAll(queryFailures)
            val results = data.array("results").orEmpty()
            results.forEachIndexed { index, element ->
                val obj = element as? JsonObject ?: return@forEachIndexed
                val url = obj.str("url") ?: return@forEachIndexed
                if (url.isBlank()) return@forEachIndexed
                val engine = obj.str("engine") ?: "unknown"
                allHits.add(
                    RawHit(
                        title = (obj.str("title") ?: url).trim(),
                        url = url.trim(),
                        snippet = (obj.str("description") ?: obj.str("snippet") ?: "").trim(),
                        source = obj.str("source") ?: engine,
                        engine = engine,
                        rank = index + 1
                    )
                )
            }
            if (results.isEmpty() && queryFailures.isNotEmpty()) {
                lastFatal = BackendException(
                    BackendErrorKind.ENVELOPE,
                    "搜索没有返回结果：${queryFailures.joinToString("；") { "${it.engine} ${it.message}" }}",
                    retryable = false
                )
            }
        }
        if (allHits.isEmpty()) {
            lastFatal?.let { throw it }
            if (failures.isNotEmpty()) {
                throw BackendException(
                    BackendErrorKind.ENVELOPE,
                    "搜索失败：${failures.joinToString("；") { "${it.engine} ${it.message}" }}",
                    retryable = false
                )
            }
        }
        return BackendSearchResponse(
            hits = allHits,
            partialFailures = failures.distinctBy { it.engine to it.message },
            effectiveEngines = enginesUsed.toList(),
            backendId = id
        )
    }

    private fun parsePartialFailures(array: JsonArray?): List<EngineFailure> {
        if (array == null) return emptyList()
        return array.mapNotNull { element ->
            when (element) {
                is JsonObject -> {
                    val engine = element.str("engine") ?: element.str("source") ?: "未知引擎"
                    val message = element.str("message") ?: element.str("error") ?: element.str("reason") ?: "请求失败"
                    EngineFailure(engine, message)
                }
                is JsonPrimitive -> EngineFailure("部分引擎", element.contentOrNull.orEmpty().ifBlank { "请求失败" })
                else -> null
            }
        }
    }

    override suspend fun fetch(request: WebFetchRequest): BackendFetchResponse {
        val cfg = config()
        val base = normalizeBaseUrl(cfg.baseUrl)
        val guard = PublicUrlGuard.check(request.url)
        if (guard is PublicUrlGuard.Result.Rejected) {
            throw BackendException(BackendErrorKind.BLOCKED, "已拒绝读取该网址：${guard.reason}")
        }
        val primaryMode = request.renderMode?.takeIf { it.isNotBlank() } ?: "auto"
        val firstError: BackendException = try {
            return fetchWithMode(base, request, primaryMode, cfg.timeoutSec, retryDelaysMs.size + 1)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendException) {
            if (e.kind == BackendErrorKind.BLOCKED ||
                e.kind == BackendErrorKind.INVALID_URL ||
                e.kind == BackendErrorKind.UNREACHABLE ||
                primaryMode == "request"
            ) {
                throw e
            }
            e
        }
        // Fallback to plain HTTP extraction when browser rendering is unavailable or auto mode fails.
        return try {
            fetchWithMode(base, request, "request", cfg.timeoutSec, 1)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendException) {
            if (firstError.errorCode == "browser_unavailable" && e.errorCode != "browser_unavailable") {
                throw BackendException(
                    BackendErrorKind.ENVELOPE,
                    "未安装 Playwright 或浏览器不可用，纯请求模式也未能读取该网页：${e.message}",
                    retryable = false,
                    errorCode = e.errorCode
                )
            }
            throw firstError
        }
    }

    private suspend fun fetchWithMode(
        base: String,
        request: WebFetchRequest,
        renderMode: String,
        timeoutSec: Int,
        maxAttempts: Int
    ): BackendFetchResponse {
        currentCoroutineContext().ensureActive()
        val payload = buildJsonObject {
            put("url", request.url.trim())
            put("maxChars", request.maxChars.coerceIn(1000, 200000))
            put("readability", request.readability)
            put("includeLinks", request.includeLinks)
            put("renderMode", renderMode)
        }
        val body = postWithRetry("$base/fetch-web", payload.toString(), timeoutSec = timeoutSec, maxAttempts = maxAttempts)
        val root = parseEnvelope(body, "$base/fetch-web")
        val data = root.obj("data")
            ?: throw BackendException(BackendErrorKind.PARSE, "网页读取服务返回的数据格式不完整。")
        val finalUrl = data.str("finalUrl") ?: data.str("url") ?: request.url
        val finalGuard = PublicUrlGuard.check(finalUrl)
        if (finalGuard is PublicUrlGuard.Result.Rejected) {
            throw BackendException(BackendErrorKind.BLOCKED, "网页跳转到了不允许访问的地址：${finalGuard.reason}")
        }
        val links = data.array("links")?.mapNotNull { element ->
            when (element) {
                is JsonPrimitive -> element.contentOrNull
                is JsonObject -> element.str("url") ?: element.str("href")
                else -> null
            }
        }.orEmpty()
        return BackendFetchResponse(
            url = data.str("url") ?: request.url,
            finalUrl = finalUrl,
            contentType = data.str("contentType").orEmpty(),
            title = data.str("title").orEmpty(),
            retrievalMethod = data.str("retrievalMethod").orEmpty(),
            truncated = data.bool("truncated") ?: false,
            content = data.str("content").orEmpty(),
            byline = data.str("byline").orEmpty(),
            excerpt = data.str("excerpt").orEmpty(),
            siteName = data.str("siteName").orEmpty(),
            links = links,
            readabilityApplied = data.bool("readabilityApplied") ?: request.readability,
            backendId = id
        )
    }

    private suspend fun getJson(url: String, timeoutSec: Int): String {
        val httpUrl = url.toHttpUrlOrNull()
            ?: throw BackendException(BackendErrorKind.INVALID_URL, "无效地址：$url")
        val request = Request.Builder()
            .url(httpUrl)
            .header("Accept", "application/json")
            .get()
            .build()
        val response = executeCall(request, timeoutSec)
        if (!response.successful) {
            throw BackendException(
                BackendErrorKind.HTTP,
                "Open-WebSearch 返回 HTTP ${response.code}（请确认地址指向 Local Daemon，默认端口 3210）。",
                retryable = false,
                httpCode = response.code
            )
        }
        return response.body
    }

    private suspend fun postWithRetry(
        url: String,
        body: String,
        timeoutSec: Int,
        maxAttempts: Int = retryDelaysMs.size + 1
    ): String {
        val attempts = maxAttempts.coerceAtLeast(1)
        var attempt = 0
        var last: BackendException? = null
        while (attempt < attempts) {
            currentCoroutineContext().ensureActive()
            try {
                return postJson(url, body, timeoutSec)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackendException) {
                last = e
                if (!e.retryable || attempt == attempts - 1) throw e
                val waitMs = retryDelaysMs.getOrElse(attempt) { retryDelaysMs.lastOrNull() ?: 300L }
                delay(waitMs)
                attempt++
            }
        }
        throw last ?: BackendException(BackendErrorKind.UNREACHABLE, "请求失败。")
    }

    private suspend fun postJson(url: String, body: String, timeoutSec: Int): String {
        val httpUrl = url.toHttpUrlOrNull()
            ?: throw BackendException(BackendErrorKind.INVALID_URL, "无效地址：$url")
        val request = Request.Builder()
            .url(httpUrl)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json; charset=utf-8")
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val response = executeCall(request, timeoutSec)
        if (!response.successful) {
            val envelopeError = parseEnvelopeError(response.body)
            val errorCode = envelopeError?.second
            val nonRetryableCode = errorCode == "invalid_request" ||
                errorCode == "validation_failed" ||
                errorCode == "browser_unavailable"
            val retryable = (response.code == 429 || response.code >= 500) && !nonRetryableCode
            val message = envelopeError?.first
                ?: "Open-WebSearch 返回 HTTP ${response.code}：${response.body.take(200).ifBlank { "无响应内容" }}"
            throw BackendException(
                kind = BackendErrorKind.HTTP,
                message = message,
                retryable = retryable,
                httpCode = response.code,
                errorCode = errorCode
            )
        }
        return response.body
    }

    private suspend fun executeCall(request: Request, timeoutSec: Int): RawResponse =
        withContext(Dispatchers.IO) {
            val totalTimeout = timeoutSec.coerceIn(3, 120).toLong()
            val callClient = client.newBuilder()
                .connectTimeout(minOf(totalTimeout, 5L), TimeUnit.SECONDS)
                .readTimeout(totalTimeout, TimeUnit.SECONDS)
                .writeTimeout(minOf(totalTimeout, 15L), TimeUnit.SECONDS)
                .callTimeout(totalTimeout + 5L, TimeUnit.SECONDS)
                .build()
            val call = callClient.newCall(request)
            val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
            try {
                call.execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    RawResponse(response.code, text, response.isSuccessful)
                }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                val reason = when (e) {
                    is SocketTimeoutException -> "请求超时"
                    is ConnectException -> "连接被拒绝"
                    is UnknownHostException -> "无法解析主机名"
                    else -> e.message ?: e.javaClass.simpleName
                }
                throw BackendException(BackendErrorKind.UNREACHABLE, reason, retryable = true)
            } finally {
                handle?.dispose()
            }
        }

    private fun parseEnvelope(body: String, endpoint: String): JsonObject {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: throw BackendException(
                BackendErrorKind.PARSE,
                "Open-WebSearch 返回了无法解析的内容（$endpoint）：请确认地址指向 Local Daemon（默认端口 3210），而不是 3000 端口的 MCP 服务。"
            )
        if (root.str("status") == "error") {
            val errObj = root.obj("error")
            val code = errObj?.str("code") ?: root.str("code") ?: "unknown"
            val message = errObj?.str("message") ?: root.str("message") ?: "服务返回错误"
            val hint = root.str("hint")
            // Only retry when the daemon explicitly marks fetch_failed as retryable; engine_error envelopes
            // already aggregate per-engine failures and should surface immediately to the model.
            val retryable = errObj?.bool("retryable") ?: (code == "fetch_failed")
            throw BackendException(
                kind = BackendErrorKind.ENVELOPE,
                message = translateError(code, message, hint),
                retryable = retryable,
                errorCode = code
            )
        }
        return root
    }

    private fun parseEnvelopeError(body: String): Pair<String, String?>? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val errObj = root.obj("error")
        val code = errObj?.str("code") ?: root.str("code")
        val message = errObj?.str("message") ?: root.str("message") ?: root.str("hint") ?: return null
        return translateError(code ?: "http_error", message, root.str("hint")) to code
    }

    private fun translateError(code: String, message: String, hint: String?): String {
        val base = when (code) {
            "invalid_request", "validation_failed" -> "请求参数不合法：$message"
            "browser_unavailable" -> "未安装 Playwright 或浏览器不可用：$message"
            "engine_error" -> "搜索引擎出错：$message"
            "fetch_failed" -> "网页读取失败：$message"
            else -> message
        }
        return if (hint.isNullOrBlank()) base else "$base（提示：$hint）"
    }

    private data class RawResponse(val code: Int, val body: String, val successful: Boolean)

    companion object {
        const val DEFAULT_BASE_URL = "http://127.0.0.1:3210"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /** Trims trailing slashes and tolerates a pasted `/mcp` or `/sse` endpoint. */
        fun normalizeBaseUrl(raw: String): String {
            var value = raw.trim().ifEmpty { DEFAULT_BASE_URL }
            if (!value.startsWith("http://", ignoreCase = true) &&
                !value.startsWith("https://", ignoreCase = true)
            ) {
                value = "http://$value"
            }
            while (value.endsWith("/")) value = value.dropLast(1)
            for (suffix in listOf("/mcp", "/sse")) {
                if (value.endsWith(suffix, ignoreCase = true)) value = value.dropLast(suffix.length)
            }
            val parsed = value.toHttpUrlOrNull()
                ?: throw BackendException(
                    BackendErrorKind.INVALID_URL,
                    "Open-WebSearch 地址无效：${raw.take(80)}（示例：http://192.168.1.10:3210）"
                )
            if (parsed.scheme != "http" && parsed.scheme != "https") {
                throw BackendException(BackendErrorKind.INVALID_URL, "Open-WebSearch 只支持 http/https 地址。")
            }
            return parsed.toString().trimEnd('/')
        }
    }
}

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
