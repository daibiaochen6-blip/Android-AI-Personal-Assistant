package com.personal.aiassistant.core.network

import com.personal.aiassistant.data.SettingsRepository
import com.personal.aiassistant.domain.SearchProvider
import com.personal.aiassistant.domain.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Calls the user's own search provider (Brave, Tavily, Serper or a custom JSON endpoint).
 * Every result keeps its original source URL.
 */
class SearchClient(
    private val httpClient: OkHttpClient,
    private val settingsRepository: SettingsRepository
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun search(query: String, count: Int = 5): List<SearchResult> = withContext(Dispatchers.IO) {
        val settings = settingsRepository.settings.first()
        val apiKey = settingsRepository.searchApiKey()
        val limit = count.coerceIn(1, 10)
        when (settings.searchProvider) {
            SearchProvider.BRAVE -> searchBrave(query, limit, apiKey)
            SearchProvider.TAVILY -> searchTavily(query, limit, apiKey)
            SearchProvider.SERPER -> searchSerper(query, limit, apiKey)
            SearchProvider.CUSTOM -> searchCustom(query, limit, apiKey, settings.searchBaseUrl)
        }
    }

    private fun searchBrave(query: String, count: Int, key: String): List<SearchResult> {
        if (key.isBlank()) throw IllegalStateException("Brave Search API key is not configured. Add it in Settings.")
        val url = "https://api.search.brave.com/res/v1/web/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("count", count.toString())
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("X-Subscription-Token", key)
            .get()
            .build()
        val root = executeJson(request)
        val results = root.obj("web")?.array("results") ?: emptyList()
        return results.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            mapResult(
                title = obj.str("title"),
                url = obj.str("url"),
                snippet = obj.str("description"),
                source = "Brave"
            )
        }.filterNotNull().take(count)
    }

    private fun searchTavily(query: String, count: Int, key: String): List<SearchResult> {
        if (key.isBlank()) throw IllegalStateException("Tavily API key is not configured. Add it in Settings.")
        val payload = buildJsonObject {
            put("api_key", key)
            put("query", query)
            put("max_results", count)
            put("search_depth", "basic")
        }
        val request = Request.Builder()
            .url("https://api.tavily.com/search")
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $key")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val root = executeJson(request)
        val results = root.array("results") ?: emptyList()
        return results.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            mapResult(
                title = obj.str("title"),
                url = obj.str("url"),
                snippet = obj.str("content"),
                source = "Tavily"
            )
        }.filterNotNull().take(count)
    }

    private fun searchSerper(query: String, count: Int, key: String): List<SearchResult> {
        if (key.isBlank()) throw IllegalStateException("Serper API key is not configured. Add it in Settings.")
        val payload = buildJsonObject {
            put("q", query)
            put("num", count)
        }
        val request = Request.Builder()
            .url("https://google.serper.dev/search")
            .header("X-API-KEY", key)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val root = executeJson(request)
        val results = root.array("organic") ?: emptyList()
        return results.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            mapResult(
                title = obj.str("title"),
                url = obj.str("link"),
                snippet = obj.str("snippet"),
                source = "Serper"
            )
        }.filterNotNull().take(count)
    }

    private fun searchCustom(
        query: String,
        count: Int,
        key: String,
        baseUrl: String
    ): List<SearchResult> {
        if (baseUrl.isBlank()) throw IllegalStateException("Custom search URL is not configured. Add it in Settings.")
        val template = if (baseUrl.contains("{query}")) {
            baseUrl.replace("{query}", java.net.URLEncoder.encode(query, "UTF-8"))
        } else {
            val builder = baseUrl.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("count", count.toString())
            builder.build().toString()
        }
        val builder = Request.Builder().url(template).header("Accept", "application/json")
        if (key.isNotBlank()) builder.header("Authorization", "Bearer $key")
        val root = executeJson(builder.get().build())
        val results = root.array("results")
            ?: root.obj("web")?.array("results")
            ?: root.array("items")
            ?: root.array("organic")
            ?: root.array("data")
            ?: emptyList()
        return results.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            mapResult(
                title = obj.str("title") ?: obj.str("name"),
                url = obj.str("url") ?: obj.str("link") ?: obj.str("href"),
                snippet = obj.str("snippet") ?: obj.str("description") ?: obj.str("content"),
                source = "Custom"
            )
        }.filterNotNull().take(count)
    }

    private fun mapResult(title: String?, url: String?, snippet: String?, source: String): SearchResult? {
        if (url.isNullOrBlank()) return null
        return SearchResult(
            title = title?.ifBlank { url } ?: url,
            url = url,
            snippet = snippet.orEmpty(),
            source = source
        )
    }

    private fun executeJson(request: Request): JsonObject {
        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Search provider error (HTTP ${response.code}): ${body.take(240)}")
            }
            return json.parseToJsonElement(body).jsonObject
        }
    }

    private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
