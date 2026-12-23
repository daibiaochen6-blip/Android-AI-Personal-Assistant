package com.personal.aiassistant.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@kotlinx.serialization.Serializable
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String
)

data class ApiMessage(
    val role: String,
    val content: String? = null,
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
    val name: String? = null
)

data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: JsonObject
)

sealed interface ChatStreamEvent {
    data class TextDelta(val text: String) : ChatStreamEvent
    data class ToolCallProgress(val name: String) : ChatStreamEvent
    data class Completed(val content: String, val toolCalls: List<ToolCall>) : ChatStreamEvent
    data class Failed(val message: String) : ChatStreamEvent
}

class OpenAiClient(
    private val httpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun streamChat(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        tools: List<ToolSpec>
    ): Flow<ChatStreamEvent> = flow {
        if (apiKey.isBlank()) {
            emit(ChatStreamEvent.Failed("尚未配置 API Key，请到“设置”中填写你的密钥。"))
            return@flow
        }
        if (model.isBlank()) {
            emit(ChatStreamEvent.Failed("尚未配置模型名称，请到“设置”中选择或填写模型。"))
            return@flow
        }
        val payload = buildJsonObject {
            put("model", model.trim())
            put("stream", true)
            putJsonArray("messages") {
                messages.forEach { add(encodeMessage(it)) }
            }
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    tools.forEach { spec ->
                        add(
                            buildJsonObject {
                                put("type", "function")
                                putJsonObject("function") {
                                    put("name", spec.name)
                                    put("description", spec.description)
                                    put("parameters", spec.parameters)
                                }
                            }
                        )
                    }
                }
            }
        }
        val request = Request.Builder()
            .url(completionsUrl(baseUrl))
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            val call = httpClient.newCall(request)
            val job = currentCoroutineContext()[Job]
            val handle = job?.invokeOnCompletion { call.cancel() }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val body = response.body?.string().orEmpty()
                        emit(ChatStreamEvent.Failed(httpError(response.code, body)))
                        return@flow
                    }
                    val source = response.body?.source()
                    if (source == null) {
                        emit(ChatStreamEvent.Failed("服务端返回了空的响应体。"))
                        return@flow
                    }
                    val content = StringBuilder()
                    val toolCalls = LinkedHashMap<Int, MutableToolCall>()
                    var finished = false
                    while (!finished) {
                        currentCoroutineContext().ensureActive()
                        val line = source.readUtf8Line() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isEmpty() || !trimmed.startsWith("data:")) continue
                        val data = trimmed.removePrefix("data:").trim()
                        if (data == "[DONE]") {
                            finished = true
                            continue
                        }
                        val chunk = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull()
                            ?: continue
                        val error = chunk["error"] as? JsonObject
                        if (error != null) {
                            val message = error["message"]?.jsonPrimitive?.contentOrNull
                                ?: "服务端返回了错误。"
                            emit(ChatStreamEvent.Failed(message))
                            return@flow
                        }
                        val choices = chunk["choices"] as? JsonArray ?: continue
                        val first = choices.firstOrNull()?.jsonObject ?: continue
                        val delta = first["delta"]?.jsonObject
                        val text = (delta?.get("content") as? JsonPrimitive)?.contentOrNull
                        if (!text.isNullOrEmpty()) {
                            content.append(text)
                            emit(ChatStreamEvent.TextDelta(text))
                        }
                        val tcArray = delta?.get("tool_calls") as? JsonArray
                        tcArray?.forEach { element ->
                            val tc = element.jsonObject
                            val index = tc["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                            val entry = toolCalls.getOrPut(index) { MutableToolCall() }
                            tc["id"]?.jsonPrimitive?.contentOrNull?.let { if (it.isNotBlank()) entry.id = it }
                            val fn = tc["function"]?.jsonObject
                            fn?.get("name")?.jsonPrimitive?.contentOrNull?.let {
                                if (it.isNotBlank()) {
                                    if (entry.name.isBlank()) emit(ChatStreamEvent.ToolCallProgress(it))
                                    entry.name += it
                                }
                            }
                            fn?.get("arguments")?.jsonPrimitive?.contentOrNull?.let {
                                entry.arguments.append(it)
                            }
                        }
                        val finish = first["finish_reason"]?.jsonPrimitive?.contentOrNull
                        if (finish != null && finish != "null") finished = true
                    }
                    val calls = toolCalls.toSortedMap().values.mapIndexed { i, tc ->
                        ToolCall(
                            id = tc.id.ifBlank { "call_${System.currentTimeMillis()}_$i" },
                            name = tc.name,
                            arguments = tc.arguments.toString().ifBlank { "{}" }
                        )
                    }.filter { it.name.isNotBlank() }
                    emit(ChatStreamEvent.Completed(content.toString(), calls))
                }
            } finally {
                handle?.dispose()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(ChatStreamEvent.Failed(friendlyNetworkError(e)))
        }
    }.flowOn(Dispatchers.IO)

    suspend fun testConnection(baseUrl: String, apiKey: String): ToolResultLite {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) return ToolResultLite(false, "API Key 为空，请先填写密钥。")
        val url = modelsUrl(baseUrl)
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $trimmedKey")
                    .get()
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        val count = parseModelIds(body).size
                        val suffix = if (count > 0) "，发现 $count 个可用模型" else ""
                        ToolResultLite(true, "连接成功（HTTP ${response.code}）$suffix。")
                    } else {
                        ToolResultLite(false, httpError(response.code, body))
                    }
                }
            } catch (e: Exception) {
                ToolResultLite(false, friendlyNetworkError(e))
            }
        }
    }

    /** Fetches the exact model IDs supported by the configured endpoint (/models). */
    suspend fun fetchModels(baseUrl: String, apiKey: String): ModelListResult {
        val url = modelsUrl(baseUrl)
        return withContext(Dispatchers.IO) {
            try {
                val builder = Request.Builder().url(url).get()
                if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer ${apiKey.trim()}")
                httpClient.newCall(builder.build()).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        ModelListResult(false, emptyList(), httpError(response.code, body))
                    } else {
                        val ids = parseModelIds(body)
                        if (ids.isEmpty()) {
                            ModelListResult(
                                false,
                                emptyList(),
                                "接口返回了空的模型列表，请手动填写模型名（需与服务商完全一致）。"
                            )
                        } else {
                            ModelListResult(true, ids, "已获取 ${ids.size} 个可用模型，点击即可选用。")
                        }
                    }
                }
            } catch (e: Exception) {
                ModelListResult(false, emptyList(), friendlyNetworkError(e))
            }
        }
    }

    private fun parseModelIds(body: String): List<String> {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return emptyList()
        val array: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["data"] as? JsonArray)
                ?: (root["models"] as? JsonArray)
                ?: (root["result"] as? JsonArray)
                ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            (obj["id"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["name"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["model"] as? JsonPrimitive)?.contentOrNull
        }.distinct().sorted()
    }

    private fun encodeMessage(message: ApiMessage): JsonObject = buildJsonObject {
        put("role", message.role)
        if (message.toolCalls.isNotEmpty()) {
            put("content", message.content ?: "")
            putJsonArray("tool_calls") {
                message.toolCalls.forEach { call ->
                    add(
                        buildJsonObject {
                            put("id", call.id)
                            put("type", "function")
                            putJsonObject("function") {
                                put("name", call.name)
                                put("arguments", call.arguments)
                            }
                        }
                    )
                }
            }
        } else if (message.content != null) {
            put("content", message.content)
        } else {
            put("content", "")
        }
        if (message.role == "tool") {
            message.toolCallId?.let { put("tool_call_id", it) }
            message.name?.let { put("name", it) }
        }
    }

    private fun apiBase(baseUrl: String): String {
        var base = baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) base = "https://api.openai.com/v1"
        if (base.endsWith("/chat/completions")) {
            base = base.removeSuffix("/chat/completions")
        }
        return base
    }

    private fun completionsUrl(baseUrl: String): String {
        val base = apiBase(baseUrl)
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    private fun modelsUrl(baseUrl: String): String {
        val base = apiBase(baseUrl)
        return if (base.endsWith("/models")) base else "$base/models"
    }

    private fun httpError(code: Int, body: String): String {
        val parsed = runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            val err = root["error"]
            when (err) {
                is JsonObject -> err["message"]?.jsonPrimitive?.contentOrNull
                is JsonPrimitive -> err.contentOrNull
                else -> root["message"]?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull()
        val detail = parsed?.take(400) ?: body.take(240).ifBlank { "无响应内容" }
        return when (code) {
            400 -> "请求被拒绝（HTTP 400）。模型名称必须与服务端支持的名称完全一致，" +
                "请到“设置”中点击“获取模型列表”选择可用模型。\n$detail"
            401, 403 -> "认证失败（HTTP $code），请检查 API Key 是否正确、是否有该模型的权限。\n$detail"
            404 -> "接口或模型不存在（HTTP 404），请检查 Base URL 和模型名。\n$detail"
            429 -> "请求过于频繁或额度不足（HTTP 429）。\n$detail"
            else -> "请求失败（HTTP $code）：$detail"
        }
    }

    private fun friendlyNetworkError(e: Exception): String {
        val raw = e.message ?: e.javaClass.simpleName
        return "网络错误：$raw（请检查网络、Base URL 或代理设置）"
    }

    private class MutableToolCall {
        var id: String = ""
        var name: String = ""
        val arguments = StringBuilder()
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

data class ToolResultLite(val success: Boolean, val message: String)

data class ModelListResult(val success: Boolean, val models: List<String>, val message: String)
