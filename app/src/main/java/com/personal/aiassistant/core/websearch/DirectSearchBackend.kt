package com.personal.aiassistant.core.websearch

import com.personal.aiassistant.core.network.SearchClient
import com.personal.aiassistant.data.SettingsRepository
import com.personal.aiassistant.domain.SearchProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Fallback backend that keeps using the user's own Brave / Tavily / Serper / custom endpoint
 * through the existing [SearchClient]. It only supports search, not page fetching.
 */
class DirectSearchBackend(
    private val searchClient: SearchClient,
    private val settingsRepository: SettingsRepository
) : WebSearchBackend {
    override val id: String = "direct-api"

    override suspend fun health(baseUrlOverride: String?): BackendHealth {
        val settings = settingsRepository.settings.first()
        val configured = when (settings.searchProvider) {
            SearchProvider.CUSTOM -> settings.searchBaseUrl.isNotBlank()
            else -> settings.hasSearchApiKey
        }
        return BackendHealth(
            reachable = configured,
            message = if (configured) {
                "直连搜索 API 已配置（${settings.searchProvider.label}）。"
            } else {
                "直连搜索 API 尚未配置：请选择服务商并填写 API Key。"
            }
        )
    }

    override suspend fun search(request: WebSearchRequest): BackendSearchResponse {
        val hits = mutableListOf<RawHit>()
        val failures = mutableListOf<EngineFailure>()
        val engines = LinkedHashSet<String>()
        val queries = request.queries.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        for (query in queries) {
            try {
                val results = searchClient.search(query, request.limitPerQuery.coerceIn(1, 10))
                results.forEachIndexed { index, result ->
                    engines.add(result.source)
                    hits.add(
                        RawHit(
                            title = result.title,
                            url = result.url,
                            snippet = result.snippet,
                            source = result.source,
                            engine = result.source,
                            rank = index + 1
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failures.add(EngineFailure("直连 API", e.message ?: "搜索失败"))
            }
        }
        if (hits.isEmpty() && failures.isNotEmpty()) {
            throw BackendException(BackendErrorKind.UNREACHABLE, failures.first().message, retryable = false)
        }
        return BackendSearchResponse(
            hits = hits,
            partialFailures = failures,
            effectiveEngines = engines.toList(),
            backendId = id
        )
    }

    override suspend fun fetch(request: WebFetchRequest): BackendFetchResponse {
        throw BackendException(
            BackendErrorKind.UNSUPPORTED,
            "直连搜索 API 不支持读取网页正文，请把搜索模式切换为 Open-WebSearch 或自动回退。"
        )
    }
}
