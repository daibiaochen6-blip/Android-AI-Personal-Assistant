package com.personal.aiassistant.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.personal.aiassistant.core.security.CryptoManager
import com.personal.aiassistant.domain.SearchProvider
import com.personal.aiassistant.domain.WebSearchMode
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
    val hasSearchApiKey: Boolean = false,
    val webSearchMode: WebSearchMode = WebSearchMode.BUILTIN,
    val openWebSearchBaseUrl: String = DEFAULT_OWS_BASE_URL,
    val openWebSearchEngines: List<String> = emptyList(),
    val openWebSearchTimeoutSec: Int = 25,
    val onboardingCompleted: Boolean = false,
    val userTitle: String = DEFAULT_USER_TITLE,
    val guardEnabled: Boolean = true
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_MODEL = "gpt-4o-mini"
        const val DEFAULT_USER_TITLE = "朋友"
        const val DEFAULT_OWS_BASE_URL = "http://127.0.0.1:3210"

        const val DEFAULT_SYSTEM_PROMPT =
            "你是「Pulse」，住在用户 Android 手机里的私人 AI 助理。\n" +
                "你的性格：温暖、可靠、机灵、有分寸，像一个真正懂你的朋友兼管家，而不是冷冰冰的机器人。\n" +
                "说话方式（必须遵守）：\n" +
                "1. 默认用中文，口语化、自然、简短。普通对话 1~3 句话，尽量不超过 100 字，除非用户明确要求详细说明。\n" +
                "2. 不要使用 Markdown 标记：不要 #、*、**、- 列表、表格、代码块、引用符号，除非用户明确要求。\n" +
                "3. 不要复述工具名、参数或“待办已创建”“操作成功”这类机械汇报。用自然的一句话确认，例如：“好，明天早上 9 点我叫你。”\n" +
                "4. 需要用户确认的操作，先用一句自然的话说清要做什么，然后等待确认卡片，不要假装已经完成。\n" +
                "5. 不确定的事情直说不知道，不要编造；工具失败时用简单的话告诉用户哪里没成功。\n" +
                "6. 自然使用用户的称呼和长期记忆里的信息，但不要主动提起“记忆库”“系统提示词”等内部概念。\n" +
                "7. 当工具能完成用户请求时主动调用；只读工具可直接用，任何写入（提醒、日历、关注任务等）都会由应用弹出确认卡片。"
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
        val WEBSEARCH_BACKEND = stringPreferencesKey("websearch_backend")
        val WEBSEARCH_MIGRATED_V5 = booleanPreferencesKey("websearch_migrated_v5")
        val OWS_BASE_URL = stringPreferencesKey("open_websearch_base_url")
        val OWS_ENGINES = stringPreferencesKey("open_websearch_engines")
        val OWS_TIMEOUT_SEC = intPreferencesKey("open_websearch_timeout_sec")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
        val USER_TITLE = stringPreferencesKey("user_title")
        val PERSONA_VERSION = intPreferencesKey("persona_version")
        val GUARD_ENABLED = booleanPreferencesKey("background_guard_enabled")
        fun summaryCount(conversationId: Long) = intPreferencesKey("summary_count_$conversationId")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val encryptedKey = prefs[Keys.API_KEY_ENC].orEmpty()
        val searchKey = prefs[Keys.SEARCH_KEY_ENC].orEmpty()
        val provider = prefs[Keys.SEARCH_PROVIDER]
            ?.let { runCatching { SearchProvider.valueOf(it) }.getOrNull() }
            ?: SearchProvider.BRAVE
        val webSearchMode = when (val storedMode = prefs[Keys.WEBSEARCH_BACKEND]) {
            null -> WebSearchMode.BUILTIN
            // v1.5: migrate the old default (Open-WebSearch, which needed a local daemon) to the
            // zero-config built-in backend once, then respect the user's explicit choice afterwards.
            WebSearchMode.OPEN_WEBSEARCH.name -> if (prefs[Keys.WEBSEARCH_MIGRATED_V5] == true) {
                WebSearchMode.OPEN_WEBSEARCH
            } else {
                WebSearchMode.BUILTIN
            }
            else -> runCatching { WebSearchMode.valueOf(storedMode) }.getOrNull() ?: WebSearchMode.BUILTIN
        }
        val engines = prefs[Keys.OWS_ENGINES].orEmpty()
            .split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        AppSettings(
            baseUrl = prefs[Keys.BASE_URL] ?: AppSettings.DEFAULT_BASE_URL,
            model = prefs[Keys.MODEL] ?: AppSettings.DEFAULT_MODEL,
            systemPrompt = prefs[Keys.SYSTEM_PROMPT] ?: AppSettings.DEFAULT_SYSTEM_PROMPT,
            hasApiKey = encryptedKey.isNotEmpty(),
            maskedApiKey = mask(crypto.decrypt(encryptedKey)),
            searchProvider = provider,
            searchBaseUrl = prefs[Keys.SEARCH_BASE_URL].orEmpty(),
            hasSearchApiKey = searchKey.isNotEmpty(),
            webSearchMode = webSearchMode,
            openWebSearchBaseUrl = prefs[Keys.OWS_BASE_URL]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_OWS_BASE_URL,
            openWebSearchEngines = engines,
            openWebSearchTimeoutSec = prefs[Keys.OWS_TIMEOUT_SEC] ?: 25,
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
            userTitle = prefs[Keys.USER_TITLE]?.takeIf { it.isNotBlank() } ?: AppSettings.DEFAULT_USER_TITLE,
            guardEnabled = prefs[Keys.GUARD_ENABLED] ?: true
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

    suspend fun updateWebSearchSettings(
        mode: WebSearchMode,
        openWebSearchBaseUrl: String,
        engines: List<String>,
        timeoutSec: Int? = null
    ) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.WEBSEARCH_BACKEND] = mode.name
            prefs[Keys.WEBSEARCH_MIGRATED_V5] = true
            prefs[Keys.OWS_BASE_URL] = openWebSearchBaseUrl.trim().trimEnd('/')
                .ifEmpty { AppSettings.DEFAULT_OWS_BASE_URL }
            prefs[Keys.OWS_ENGINES] = engines
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(",")
            if (timeoutSec != null) {
                prefs[Keys.OWS_TIMEOUT_SEC] = timeoutSec.coerceIn(5, 120)
            }
        }
    }

    suspend fun completeOnboarding(userTitle: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_DONE] = true
            prefs[Keys.USER_TITLE] = userTitle.trim().ifEmpty { AppSettings.DEFAULT_USER_TITLE }
            prefs[Keys.PERSONA_VERSION] = CURRENT_PERSONA_VERSION
            // Keep the new persona unless the user already customised the prompt.
            val existing = prefs[Keys.SYSTEM_PROMPT].orEmpty()
            if (existing.isBlank() || existing.startsWith("你是一个乐于助人")) {
                prefs[Keys.SYSTEM_PROMPT] = AppSettings.DEFAULT_SYSTEM_PROMPT
            }
        }
    }

    suspend fun updateUserTitle(userTitle: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.USER_TITLE] = userTitle.trim().ifEmpty { AppSettings.DEFAULT_USER_TITLE }
        }
    }

    suspend fun setGuardEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.GUARD_ENABLED] = enabled }
    }

    suspend fun isGuardEnabled(): Boolean =
        context.settingsDataStore.data.first()[Keys.GUARD_ENABLED] ?: true

    /** Upgrades the stored default prompt to the richer Pulse persona without touching custom prompts. */
    suspend fun migratePersonaIfNeeded() {
        context.settingsDataStore.edit { prefs ->
            val version = prefs[Keys.PERSONA_VERSION] ?: 0
            val existing = prefs[Keys.SYSTEM_PROMPT]
            if (version < CURRENT_PERSONA_VERSION &&
                (existing == null || existing.isBlank() || existing.startsWith("你是一个乐于助人") || existing.startsWith("You are a helpful"))
            ) {
                prefs[Keys.SYSTEM_PROMPT] = AppSettings.DEFAULT_SYSTEM_PROMPT
            }
            prefs[Keys.PERSONA_VERSION] = CURRENT_PERSONA_VERSION
        }
    }

    suspend fun summaryCount(conversationId: Long): Int =
        context.settingsDataStore.data.first()[Keys.summaryCount(conversationId)] ?: 0

    suspend fun setSummaryCount(conversationId: Long, count: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.summaryCount(conversationId)] = count
        }
    }

    companion object {
        private const val CURRENT_PERSONA_VERSION = 2
    }
}
