package com.personal.aiassistant.agent.loop

import com.personal.aiassistant.agent.approval.ApprovalManager
import com.personal.aiassistant.agent.tools.ToolContext
import com.personal.aiassistant.agent.tools.ToolRegistry
import com.personal.aiassistant.agent.tools.parseArguments
import com.personal.aiassistant.core.database.MessageEntity
import com.personal.aiassistant.core.database.PendingActionEntity
import com.personal.aiassistant.core.network.ApiMessage
import com.personal.aiassistant.core.network.ChatStreamEvent
import com.personal.aiassistant.core.network.OpenAiClient
import com.personal.aiassistant.core.network.ToolCall
import com.personal.aiassistant.data.ChatRepository
import com.personal.aiassistant.data.SettingsRepository
import com.personal.aiassistant.domain.ToolResult
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDateTime
import java.time.ZoneId

sealed interface AgentEvent {
    data class TextDelta(val text: String) : AgentEvent
    data class ToolStarted(val name: String, val requiresConfirmation: Boolean, val detail: String = "") : AgentEvent
    data class ToolFinished(val name: String, val success: Boolean, val summary: String) : AgentEvent
    data class ApprovalRequired(val action: PendingActionEntity) : AgentEvent
    data class Error(val message: String) : AgentEvent
    data object Done : AgentEvent
}

/**
 * Runs the tool-calling loop against an OpenAI-compatible Chat Completions endpoint.
 * Read-only tools execute inline; write tools are turned into pending approvals and never run here.
 */
class AgentEngine(
    private val settingsRepository: SettingsRepository,
    private val chatRepository: ChatRepository,
    private val openAiClient: OpenAiClient,
    private val toolRegistry: ToolRegistry,
    private val approvalManager: ApprovalManager,
    private val toolContext: ToolContext
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val toolCallListSerializer = ListSerializer(ToolCall.serializer())

    suspend fun sendUserMessage(
        conversationId: Long,
        text: String,
        onEvent: suspend (AgentEvent) -> Unit
    ) {
        chatRepository.addMessage(
            MessageEntity(conversationId = conversationId, role = "user", content = text)
        )
        runLoop(conversationId, onEvent)
    }

    suspend fun confirmAction(
        conversationId: Long,
        actionId: Long,
        onEvent: suspend (AgentEvent) -> Unit
    ) {
        val action = approvalManager.executeApproved(actionId, toolContext, toolRegistry) ?: run {
            val message = "Pending action #$actionId no longer exists."
            chatRepository.addMessage(
                MessageEntity(conversationId = conversationId, role = "assistant", content = message, status = "error")
            )
            onEvent(AgentEvent.Error(message))
            onEvent(AgentEvent.Done)
            return
        }
        onEvent(AgentEvent.ToolStarted(action.toolName, true, "Executing approved action"))
        val success = action.resultSuccess == true
        val content = action.resultJson ?: if (success) "Action completed." else "Action failed."
        saveToolResult(conversationId, action.toolCallId, action.toolName, content, success)
        onEvent(AgentEvent.ToolFinished(action.toolName, success, content.take(240)))
        if (approvalManager.hasPending(conversationId)) {
            onEvent(AgentEvent.Done)
        } else {
            runLoop(conversationId, onEvent)
        }
    }

    suspend fun rejectAction(
        conversationId: Long,
        actionId: Long,
        onEvent: suspend (AgentEvent) -> Unit
    ) {
        val action = approvalManager.reject(actionId) ?: run {
            val message = "Pending action #$actionId no longer exists."
            chatRepository.addMessage(
                MessageEntity(conversationId = conversationId, role = "assistant", content = message, status = "error")
            )
            onEvent(AgentEvent.Error(message))
            onEvent(AgentEvent.Done)
            return
        }
        val content = action.resultJson ?: "The user declined this action. It was NOT executed."
        saveToolResult(conversationId, action.toolCallId, action.toolName, content, success = false)
        onEvent(AgentEvent.ToolFinished(action.toolName, false, "Declined by user"))
        if (approvalManager.hasPending(conversationId)) {
            onEvent(AgentEvent.Done)
        } else {
            runLoop(conversationId, onEvent)
        }
    }

    suspend fun recordCancelled(conversationId: Long, partialText: String) {
        if (partialText.isNotBlank()) {
            chatRepository.addMessage(
                MessageEntity(
                    conversationId = conversationId,
                    role = "assistant",
                    content = partialText.trim(),
                    status = "cancelled"
                )
            )
        }
    }

    private suspend fun saveToolResult(
        conversationId: Long,
        toolCallId: String,
        toolName: String,
        content: String,
        success: Boolean
    ) {
        chatRepository.addMessage(
            MessageEntity(
                conversationId = conversationId,
                role = "tool",
                content = content,
                toolCallId = toolCallId,
                toolName = toolName,
                status = if (success) "complete" else "error"
            )
        )
    }

    private suspend fun runLoop(
        conversationId: Long,
        onEvent: suspend (AgentEvent) -> Unit
    ) {
        repeat(MAX_ITERATIONS) {
            val settings = settingsRepository.settings.first()
            val apiKey = settingsRepository.apiKey()
            val history = buildApiMessages(conversationId, settings.systemPrompt)
            val contentBuilder = StringBuilder()
            var toolCalls: List<ToolCall> = emptyList()
            var failure: String? = null

            openAiClient.streamChat(
                baseUrl = settings.baseUrl,
                apiKey = apiKey,
                model = settings.model,
                messages = history,
                tools = toolRegistry.specs()
            ).collect { event ->
                when (event) {
                    is ChatStreamEvent.TextDelta -> {
                        contentBuilder.append(event.text)
                        onEvent(AgentEvent.TextDelta(event.text))
                    }
                    is ChatStreamEvent.ToolCallProgress -> {
                        val requiresConfirmation = toolRegistry.get(event.name)?.requiresConfirmation ?: true
                        onEvent(AgentEvent.ToolStarted(event.name, requiresConfirmation, "Preparing tool call"))
                    }
                    is ChatStreamEvent.Completed -> {
                        toolCalls = event.toolCalls
                        if (event.content.isNotEmpty() && contentBuilder.isEmpty()) {
                            contentBuilder.append(event.content)
                            onEvent(AgentEvent.TextDelta(event.content))
                        }
                    }
                    is ChatStreamEvent.Failed -> failure = event.message
                }
            }

            if (failure != null) {
                val partial = contentBuilder.toString()
                if (partial.isNotBlank()) {
                    chatRepository.addMessage(
                        MessageEntity(
                            conversationId = conversationId,
                            role = "assistant",
                            content = partial,
                            status = "complete"
                        )
                    )
                }
                chatRepository.addMessage(
                    MessageEntity(
                        conversationId = conversationId,
                        role = "assistant",
                        content = failure.orEmpty(),
                        status = "error"
                    )
                )
                onEvent(AgentEvent.Error(failure.orEmpty()))
                onEvent(AgentEvent.Done)
                return
            }

            val assistantText = contentBuilder.toString()

            if (toolCalls.isEmpty()) {
                if (assistantText.isNotEmpty()) {
                    chatRepository.addMessage(
                        MessageEntity(
                            conversationId = conversationId,
                            role = "assistant",
                            content = assistantText,
                            status = "complete"
                        )
                    )
                }
                onEvent(AgentEvent.Done)
                return
            }

            chatRepository.addMessage(
                MessageEntity(
                    conversationId = conversationId,
                    role = "assistant",
                    content = assistantText,
                    toolCallsJson = json.encodeToString(toolCallListSerializer, toolCalls),
                    status = "complete"
                )
            )

            var awaitingApproval = false
            for (call in toolCalls) {
                val tool = toolRegistry.get(call.name)
                if (tool == null) {
                    val result = ToolResult.error("Unknown tool: ${call.name}")
                    saveToolResult(conversationId, call.id, call.name, result.content, false)
                    onEvent(AgentEvent.ToolFinished(call.name, false, result.content))
                    continue
                }
                val args = parseArguments(call.arguments)
                if (tool.requiresConfirmation) {
                    val preview = runCatching { tool.preview(args, toolContext) }.getOrElse {
                        "Run ${tool.name} with arguments: ${call.arguments.take(300)}"
                    }
                    val pending = approvalManager.createPendingAction(conversationId, call, tool, preview)
                    onEvent(AgentEvent.ToolStarted(call.name, true, "Awaiting your confirmation"))
                    onEvent(AgentEvent.ApprovalRequired(pending))
                    awaitingApproval = true
                    continue
                }
                onEvent(AgentEvent.ToolStarted(call.name, false))
                val result = try {
                    tool.execute(args, toolContext, conversationId)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ToolResult.error(e.message ?: "Tool execution failed.")
                }
                saveToolResult(conversationId, call.id, call.name, result.content, result.success)
                onEvent(AgentEvent.ToolFinished(call.name, result.success, result.content.take(240)))
            }

            if (awaitingApproval) {
                onEvent(AgentEvent.Done)
                return
            }
        }

        val message = "Stopped after $MAX_ITERATIONS tool steps to avoid a loop. Ask me to continue if needed."
        chatRepository.addMessage(
            MessageEntity(conversationId = conversationId, role = "assistant", content = message, status = "error")
        )
        onEvent(AgentEvent.Error(message))
        onEvent(AgentEvent.Done)
    }

    private suspend fun buildApiMessages(
        conversationId: Long,
        systemPrompt: String
    ): List<ApiMessage> {
        val recent = chatRepository.getRecentMessages(conversationId, CONTEXT_MESSAGE_LIMIT)
        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()
        val system = ApiMessage(
            role = "system",
            content = systemPrompt +
                "\n\nCurrent local date/time: ${now.withNano(0)} (${now.dayOfWeek}), " +
                "timezone: ${zone.id}, epoch_ms: ${System.currentTimeMillis()}. " +
                "Use get_current_time if you need to double-check the time."
        )
        val resolvedToolCallIds = recent
            .asSequence()
            .filter { it.role == "tool" }
            .mapNotNull { it.toolCallId }
            .toSet()
        val includedToolCallIds = mutableSetOf<String>()
        val converted = mutableListOf<ApiMessage>()
        var seenNonTool = false
        for (message in recent) {
            when (message.role) {
                "user" -> {
                    seenNonTool = true
                    converted.add(ApiMessage(role = "user", content = message.content))
                }
                "assistant" -> {
                    if (message.status == "error" || message.status == "cancelled") continue
                    seenNonTool = true
                    val calls = message.toolCallsJson?.let { raw ->
                        runCatching { json.decodeFromString(toolCallListSerializer, raw) }.getOrDefault(emptyList())
                    }.orEmpty()
                    // Only send tool_calls when every call has a tool result; pending approvals
                    // intentionally have no result yet and must not break the chat API contract.
                    val allResolved = calls.isNotEmpty() && calls.all { it.id in resolvedToolCallIds }
                    if (allResolved) {
                        includedToolCallIds.addAll(calls.map { it.id })
                        converted.add(
                            ApiMessage(role = "assistant", content = message.content.ifBlank { null }, toolCalls = calls)
                        )
                    } else if (message.content.isNotBlank()) {
                        converted.add(ApiMessage(role = "assistant", content = message.content))
                    }
                }
                "tool" -> {
                    if (!seenNonTool) continue
                    val callId = message.toolCallId ?: continue
                    if (callId !in includedToolCallIds) continue
                    converted.add(
                        ApiMessage(
                            role = "tool",
                            content = message.content,
                            toolCallId = callId,
                            name = message.toolName
                        )
                    )
                }
            }
        }
        return listOf(system) + converted
    }

    companion object {
        private const val MAX_ITERATIONS = 6
        private const val CONTEXT_MESSAGE_LIMIT = 30
    }
}
