package com.personal.aiassistant.feature.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.data.AppSettings
import com.personal.aiassistant.domain.SearchProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val testing: Boolean = false,
    val testSuccess: Boolean? = null,
    val testMessage: String = "",
    val fetchingModels: Boolean = false,
    val fetchedModels: List<String> = emptyList(),
    val modelMessage: String = "",
    val modelSuccess: Boolean = false,
    val message: String? = null
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AssistantApplication).container
    private val settingsRepository = container.settingsRepository

    val settings = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState = _uiState.asStateFlow()

    fun saveApiSettings(baseUrl: String, model: String, systemPrompt: String, newApiKey: String?) {
        viewModelScope.launch {
            settingsRepository.updateApiSettings(
                baseUrl = baseUrl,
                model = model,
                systemPrompt = systemPrompt,
                newApiKey = newApiKey?.takeIf { it.isNotBlank() }
            )
            _uiState.update {
                it.copy(
                    message = if (newApiKey.isNullOrBlank()) "已保存 AI 配置。"
                    else "已保存 AI 配置，API Key 已使用 Android Keystore 加密存储。"
                )
            }
        }
    }

    fun testConnection(baseUrl: String, newApiKey: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(testing = true, testSuccess = null, testMessage = "") }
            val key = if (!newApiKey.isNullOrBlank()) newApiKey.trim() else settingsRepository.apiKey()
            val result = container.openAiClient.testConnection(baseUrl, key)
            _uiState.update {
                it.copy(testing = false, testSuccess = result.success, testMessage = result.message)
            }
        }
    }

    fun fetchModels(baseUrl: String, newApiKey: String?) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    fetchingModels = true,
                    fetchedModels = emptyList(),
                    modelMessage = "",
                    modelSuccess = false
                )
            }
            val key = if (!newApiKey.isNullOrBlank()) newApiKey.trim() else settingsRepository.apiKey()
            val result = container.openAiClient.fetchModels(baseUrl, key)
            _uiState.update {
                it.copy(
                    fetchingModels = false,
                    fetchedModels = result.models,
                    modelMessage = result.message,
                    modelSuccess = result.success
                )
            }
        }
    }

    fun clearApiKey() {
        viewModelScope.launch {
            settingsRepository.clearApiKey()
            _uiState.update {
                it.copy(message = "已从本机移除 API Key。", testSuccess = null, testMessage = "")
            }
        }
    }

    fun saveSearchSettings(provider: SearchProvider, baseUrl: String, newApiKey: String?) {
        viewModelScope.launch {
            settingsRepository.updateSearchSettings(
                provider = provider,
                baseUrl = baseUrl,
                newApiKey = newApiKey?.takeIf { it.isNotBlank() }
            )
            _uiState.update { it.copy(message = "已保存联网搜索配置。") }
        }
    }

    fun clearSearchKey() {
        viewModelScope.launch {
            val current = settings.value
            settingsRepository.updateSearchSettings(current.searchProvider, current.searchBaseUrl, "")
            _uiState.update { it.copy(message = "已移除搜索 API Key。") }
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            container.chatRepository.clearChatHistory()
            _uiState.update { it.copy(message = "已清空聊天记录和待确认操作。") }
        }
    }

    fun clearLocalTasks() {
        viewModelScope.launch {
            container.reminderRepository.deleteAll()
            container.database.workerRunDao().deleteAll()
            _uiState.update { it.copy(message = "已清除全部提醒、闹钟和后台任务日志。") }
        }
    }

    fun completeOnboarding(userTitle: String) {
        viewModelScope.launch {
            settingsRepository.completeOnboarding(userTitle)
        }
    }

    fun updateUserTitle(userTitle: String) {
        viewModelScope.launch {
            settingsRepository.updateUserTitle(userTitle)
            _uiState.update { it.copy(message = "称呼已更新为“${userTitle.trim().ifEmpty { "朋友" }}”。") }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
