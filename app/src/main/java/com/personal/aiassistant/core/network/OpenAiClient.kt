package com.personal.aiassistant.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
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
            emit(ChatStreamEvent.Failed("API key is not configured. Open Settings to add your key."))
            return@flow
        }
        val payload = buildJsonObject {
            put("model", model)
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

        var call: okhttp3.Call? = null
        try {
            call = httpClient.newCall(request)
            val job = currentCoroutineContext()[kotlinx.coroutines.Job]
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
                        emit(ChatStreamEvent.Failed("Empty response body from server."))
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
                                ?: "Server returned an error."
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
        if (apiKey.isBlank()) return ToolResultLite(false, "API key is empty.")
        val url = baseUrl.trim().trimEnd('/') + "/models"
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    ToolResultLite(true, "Connected successfully (HTTP ${response.code}).")
                } else {
                    ToolResultLite(false, httpError(response.code, body))
                }
            }
        } catch (e: Exception) {
            ToolResultLite(false, friendlyNetworkError(e))
        }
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
            if (message.role == "assistant" && message.toolCallId != null) {
                put("tool_call_id", message.toolCallId)
            }
        } else {
            put("content", "")
        }
        if (message.role == "tool") {
            message.toolCallId?.let { put("tool_call_id", it) }
            message.name?.let { put("name", it) }
        }
    }

    private fun completionsUrl(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/').ifEmpty { "https://api.openai.com/v1" }
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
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
        val detail = parsed?.take(300) ?: body.take(200).ifBlank { "No response body" }
        return when (code) {
            401, 403 -> "Authentication failed (HTTP $code). Check your API key. $detail"
            404 -> "Endpoint or model not found (HTTP 404). Check Base URL and model name. $detail"
            429 -> "Rate limited or out of quota (HTTP 429). $detail"
            else -> "Request failed (HTTP $code): $detail"
        }
    }

    private fun friendlyNetworkError(e: Exception): String {
        val raw = e.message ?: e.javaClass.simpleName
        return "Network error: $raw"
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
