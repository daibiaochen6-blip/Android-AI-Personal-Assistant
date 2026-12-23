package com.personal.aiassistant.feature.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personal.aiassistant.AssistantApplication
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
    val message: String? = null
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AssistantApplication).container
    private val settingsRepository = container.settingsRepository

    val settings = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.personal.aiassistant.data.AppSettings())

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
                    message = if (newApiKey.isNullOrBlank()) "AI settings saved."
                    else "AI settings saved. API key encrypted with Android Keystore."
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

    fun clearApiKey() {
        viewModelScope.launch {
            settingsRepository.clearApiKey()
            _uiState.update { it.copy(message = "API key removed from this device.", testSuccess = null, testMessage = "") }
        }
    }

    fun saveSearchSettings(provider: SearchProvider, baseUrl: String, newApiKey: String?) {
        viewModelScope.launch {
            settingsRepository.updateSearchSettings(
                provider = provider,
                baseUrl = baseUrl,
                newApiKey = newApiKey?.takeIf { it.isNotBlank() }
            )
            _uiState.update { it.copy(message = "Web search settings saved.") }
        }
    }

    fun clearSearchKey() {
        viewModelScope.launch {
            val current = settings.value
            settingsRepository.updateSearchSettings(current.searchProvider, current.searchBaseUrl, "")
            _uiState.update { it.copy(message = "Search API key removed.") }
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            container.chatRepository.clearChatHistory()
            _uiState.update { it.copy(message = "Chat history and pending actions cleared.") }
        }
    }

    fun clearLocalTasks() {
        viewModelScope.launch {
            container.reminderRepository.deleteAll()
            container.database.workerRunDao().deleteAll()
            _uiState.update { it.copy(message = "All reminders, alarms and worker logs cleared.") }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
