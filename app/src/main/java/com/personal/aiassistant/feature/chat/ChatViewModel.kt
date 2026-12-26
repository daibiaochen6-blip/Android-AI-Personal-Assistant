package com.personal.aiassistant.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.loop.AgentEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ToolActivity(
    val name: String,
    val status: String,
    val detail: String = "",
    val success: Boolean? = null
)

data class ChatUiState(
    val isGenerating: Boolean = false,
    val streamingText: String = "",
    val activities: List<ToolActivity> = emptyList(),
    val error: String? = null
)

class ChatViewModel(
    private val app: AssistantApplication,
    val conversationId: Long
) : ViewModel() {
    private val container = app.container
    private val engine = container.agentEngine

    val messages = container.chatRepository.observeMessages(conversationId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pendingActions = container.database.pendingActionDao()
        .observeForConversation(conversationId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val conversation = container.chatRepository.observeConversation(conversationId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val sources = container.webSourceRepository.observeForConversation(conversationId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hasApiKey = container.settingsRepository.settings
        .map { it.hasApiKey }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var job: Job? = null
    private var promptHandled = false

    fun handleInitialPrompt(prompt: String) {
        if (prompt.isNotBlank() && !promptHandled) {
            promptHandled = true
            sendMessage(prompt)
        }
    }

    fun sendMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _uiState.value.isGenerating) return
        _uiState.value = ChatUiState(isGenerating = true)
        job = viewModelScope.launch {
            try {
                engine.sendUserMessage(conversationId, trimmed) { event -> handleEvent(event) }
                scheduleMemoryUpdate()
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    engine.recordCancelled(conversationId, _uiState.value.streamingText)
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "发生未知错误") }
            } finally {
                _uiState.update { it.copy(isGenerating = false, streamingText = "", activities = emptyList()) }
            }
        }
    }

    fun confirmAction(actionId: Long) {
        if (_uiState.value.isGenerating) return
        _uiState.value = ChatUiState(isGenerating = true)
        job = viewModelScope.launch {
            try {
                engine.confirmAction(conversationId, actionId) { event -> handleEvent(event) }
                scheduleMemoryUpdate()
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    engine.recordCancelled(conversationId, _uiState.value.streamingText)
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "发生未知错误") }
            } finally {
                _uiState.update { it.copy(isGenerating = false, streamingText = "", activities = emptyList()) }
            }
        }
    }

    fun rejectAction(actionId: Long) {
        if (_uiState.value.isGenerating) return
        _uiState.value = ChatUiState(isGenerating = true)
        job = viewModelScope.launch {
            try {
                engine.rejectAction(conversationId, actionId) { event -> handleEvent(event) }
                scheduleMemoryUpdate()
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    engine.recordCancelled(conversationId, _uiState.value.streamingText)
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "发生未知错误") }
            } finally {
                _uiState.update { it.copy(isGenerating = false, streamingText = "", activities = emptyList()) }
            }
        }
    }

    fun stopGeneration() {
        job?.cancel()
    }

    private fun scheduleMemoryUpdate() {
        viewModelScope.launch {
            runCatching { container.memoryManager.maybeSummarize(conversationId) }
        }
    }

    private fun handleEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.TextDelta -> _uiState.update {
                it.copy(streamingText = it.streamingText + event.text, error = null)
            }
            is AgentEvent.ToolStarted -> _uiState.update { state ->
                val others = state.activities.filterNot { it.name == event.name }
                val status = if (event.requiresConfirmation) "awaiting" else "running"
                state.copy(
                    activities = others + ToolActivity(event.name, status, event.detail)
                )
            }
            is AgentEvent.ToolProgress -> _uiState.update { state ->
                val detail = event.detail.ifBlank { event.stage }
                val current = state.activities.firstOrNull { it.name == event.name && it.status == "running" }
                val updated = if (current != null) {
                    current.copy(detail = detail)
                } else {
                    ToolActivity(event.name, "running", detail)
                }
                state.copy(activities = state.activities.filterNot { it.name == event.name } + updated)
            }
            is AgentEvent.ToolFinished -> _uiState.update { state ->
                val others = state.activities.filterNot { it.name == event.name }
                state.copy(
                    activities = others + ToolActivity(
                        name = event.name,
                        status = "finished",
                        detail = event.summary,
                        success = event.success
                    )
                )
            }
            is AgentEvent.ApprovalRequired -> _uiState.update { state ->
                val others = state.activities.filterNot { it.name == event.action.toolName }
                state.copy(
                    activities = others + ToolActivity(
                        name = event.action.toolName,
                        status = "awaiting",
                        detail = "等你确认"
                    )
                )
            }
            is AgentEvent.Error -> Unit
            AgentEvent.Done -> _uiState.update { it.copy(streamingText = "") }
        }
    }
}
