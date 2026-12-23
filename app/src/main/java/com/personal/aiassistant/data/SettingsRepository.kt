package com.personal.aiassistant.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.personal.aiassistant.core.security.CryptoManager
import com.personal.aiassistant.domain.SearchProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "assistant_settings")

data class AppSettings(
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val hasApiKey: Boolean = false,
    val maskedApiKey: String = "",
    val searchProvider: SearchProvider = SearchProvider.BRAVE,
    val searchBaseUrl: String = "",
    val hasSearchApiKey: Boolean = false
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_MODEL = "gpt-4o-mini"
        const val DEFAULT_SYSTEM_PROMPT =
            "你是一个乐于助人、简洁的个人助理，运行在用户的 Android 手机上。" +
                "当工具能帮助完成用户的请求时，请主动调用工具。" +
                "任何修改外部数据的工具都需要用户明确确认，应用会通过确认卡片收集确认。" +
                "在工具结果确认成功之前，不要声称操作已完成。请使用用户使用的语言回复。"
    }
}

class SettingsRepository(
    private val context: Context,
    private val crypto: CryptoManager
) {
    private object Keys {
        val BASE_URL = stringPreferencesKey("api_base_url")
        val MODEL = stringPreferencesKey("api_model")
        val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
        val API_KEY_ENC = stringPreferencesKey("api_key_encrypted")
        val SEARCH_PROVIDER = stringPreferencesKey("search_provider")
        val SEARCH_BASE_URL = stringPreferencesKey("search_base_url")
        val SEARCH_KEY_ENC = stringPreferencesKey("search_api_key_encrypted")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val encryptedKey = prefs[Keys.API_KEY_ENC].orEmpty()
        val searchKey = prefs[Keys.SEARCH_KEY_ENC].orEmpty()
        val provider = prefs[Keys.SEARCH_PROVIDER]
            ?.let { runCatching { SearchProvider.valueOf(it) }.getOrNull() }
            ?: SearchProvider.BRAVE
        AppSettings(
            baseUrl = prefs[Keys.BASE_URL] ?: AppSettings.DEFAULT_BASE_URL,
            model = prefs[Keys.MODEL] ?: AppSettings.DEFAULT_MODEL,
            systemPrompt = prefs[Keys.SYSTEM_PROMPT] ?: AppSettings.DEFAULT_SYSTEM_PROMPT,
            hasApiKey = encryptedKey.isNotEmpty(),
            maskedApiKey = mask(crypto.decrypt(encryptedKey)),
            searchProvider = provider,
            searchBaseUrl = prefs[Keys.SEARCH_BASE_URL].orEmpty(),
            hasSearchApiKey = searchKey.isNotEmpty()
        )
    }

    private fun mask(secret: String): String {
        if (secret.isEmpty()) return ""
        return if (secret.length <= 8) "••••••" else {
            secret.take(4) + "••••••" + secret.takeLast(4)
        }
    }

    suspend fun apiKey(): String =
        crypto.decrypt(context.settingsDataStore.data.first()[Keys.API_KEY_ENC].orEmpty())

    suspend fun searchApiKey(): String =
        crypto.decrypt(context.settingsDataStore.data.first()[Keys.SEARCH_KEY_ENC].orEmpty())

    suspend fun updateApiSettings(
        baseUrl: String,
        model: String,
        systemPrompt: String,
        newApiKey: String?
    ) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.BASE_URL] = baseUrl.trim().trimEnd('/').ifEmpty { AppSettings.DEFAULT_BASE_URL }
            prefs[Keys.MODEL] = model.trim().ifEmpty { AppSettings.DEFAULT_MODEL }
            prefs[Keys.SYSTEM_PROMPT] = systemPrompt.trim().ifEmpty { AppSettings.DEFAULT_SYSTEM_PROMPT }
            if (newApiKey != null) {
                prefs[Keys.API_KEY_ENC] = crypto.encrypt(newApiKey.trim())
            }
        }
    }

    suspend fun clearApiKey() {
        context.settingsDataStore.edit { it[Keys.API_KEY_ENC] = "" }
    }

    suspend fun updateSearchSettings(
        provider: SearchProvider,
        baseUrl: String,
        newApiKey: String?
    ) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SEARCH_PROVIDER] = provider.name
            prefs[Keys.SEARCH_BASE_URL] = baseUrl.trim()
            if (newApiKey != null) {
                prefs[Keys.SEARCH_KEY_ENC] = crypto.encrypt(newApiKey.trim())
            }
        }
    }
}
