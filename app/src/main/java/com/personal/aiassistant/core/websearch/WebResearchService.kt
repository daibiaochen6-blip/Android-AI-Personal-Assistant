package com.personal.aiassistant.core.websearch

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.MessageDigest

/** Persistence hook for `web_sources`; faked in unit tests. */
interface WebSourceStore {
    suspend fun saveSources(conversationId: Long, sources: List<SessionSource>)
}

data class AggregatedHit(
    val canonicalUrl: String,
    val url: String,
    val title: String,
    val snippet: String,
    val engines: List<String>,
    val sources: List<String>,
    val score: Double,
    val bestRank: Int
)

data class SearchOutcome(
    val queries: List<String>,
    val hits: List<AggregatedHit>,
    /** Aligned with [hits] by index; each carries its stable sourceKey such as "S1". */
    val sources: List<SessionSource>,
    val partialFailures: List<EngineFailure>,
    val engines: List<String>,
    val backendId: String
)

data class FetchItem(
    val url: String,
    val source: SessionSource? = null,
    val error: String? = null,
    val content: String = "",
    val truncated: Boolean = false
) {
    val success: Boolean get() = source != null && error == null
}

data class FetchOutcome(val items: List<FetchItem>)

data class FetchedDocument(
    val source: SessionSource,
    val content: String,
    val truncated: Boolean
)

data class ResearchOutcome(
    val topic: String,
    val sources: List<SessionSource>,
    val pages: List<FetchedDocument>,
    val fetchErrors: List<String>,
    val partialFailures: List<EngineFailure>,
    val rounds: Int,
    val engines: List<String>,
    val backendId: String,
    val totalChars: Int
)

/**
 * Application-layer orchestration for web tools: multi-query fan-out, RRF aggregation, URL dedupe,
 * concurrent fetching with budgets, multi-round research and source registration. It never talks
 * to HTTP directly (that is the backend's job) and never calls an LLM itself.
 */
class WebResearchService(
    private val router: WebSearchRouter,
    private val sessionCache: SearchSessionCache,
    private val sourceStore: WebSourceStore? = null,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    suspend fun search(
        queries: List<String>,
        engines: List<String>? = null,
        count: Int = 5,
        recency: String? = null,
        conversationId: Long? = null,
        progress: WebProgress = { _, _ -> }
    ): SearchOutcome {
        val cleaned = queries.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_QUERIES)
        require(cleaned.isNotEmpty()) { "搜索关键词不能为空。" }
        val limit = count.coerceIn(1, 10)
        val engineFilter = normalizeEngines(engines)
        val effectiveQueries = applyRecency(cleaned, recency)
        progress("searching", "正在搜索：${effectiveQueries.joinToString("；").take(60)}")
        val response = router.search(WebSearchRequest(effectiveQueries, engineFilter, limit))
        val aggregated = aggregate(response.hits)
        val takeCount = (limit * effectiveQueries.size).coerceIn(3, 15)
        val top = aggregated.take(takeCount)
        val sources = register(conversationId, top.map { it.toDraft(response.backendId) })
        val engineLabel = response.effectiveEngines.ifEmpty { engineFilter.orEmpty() }
        val summary = buildString {
            append("已从 ${response.hits.size} 条原始结果聚合去重为 ${top.size} 条")
            if (engineLabel.isNotEmpty()) append("（${engineLabel.joinToString(" / ")}）")
        }
        progress("searching", summary)
        return SearchOutcome(
            queries = effectiveQueries,
            hits = top,
            sources = sources,
            partialFailures = response.partialFailures,
            engines = engineLabel,
            backendId = response.backendId
        )
    }

    suspend fun fetch(
        urls: List<String>,
        maxChars: Int = DEFAULT_FETCH_CHARS,
        includeLinks: Boolean = false,
        conversationId: Long? = null,
        progress: WebProgress = { _, _ -> }
    ): FetchOutcome {
        val unique = urls.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_FETCH_URLS)
        require(unique.isNotEmpty()) { "请提供要读取的网页链接。" }
        val limitChars = maxChars.coerceIn(1000, 12000)
        progress("fetching", "准备读取 ${unique.size} 个网页")
        val items = coroutineScope {
            val semaphore = Semaphore(FETCH_CONCURRENCY)
            val total = unique.size
            unique.mapIndexed { index, url ->
                async {
                    semaphore.withPermit {
                        progress("fetching", "正在读取（${index + 1}/$total）：${hostOf(url)}")
                        val guard = PublicUrlGuard.check(url)
                        if (guard is PublicUrlGuard.Result.Rejected) {
                            FetchItem(url = url, error = guard.reason)
                        } else {
                            fetchOne(url, limitChars, includeLinks, conversationId, progress)
                        }
                    }
                }
            }.awaitAll()
        }
        val ok = items.count { it.success }
        progress("fetching", "网页读取完成：成功 $ok 个，失败 ${items.size - ok} 个")
        return FetchOutcome(items)
    }

    suspend fun research(
        topic: String,
        extraQueries: List<String> = emptyList(),
        engines: List<String>? = null,
        maxRounds: Int = 2,
        maxPages: Int = 4,
        recency: String? = null,
        conversationId: Long? = null,
        progress: WebProgress = { _, _ -> }
    ): ResearchOutcome {
        val cleanTopic = topic.trim()
        require(cleanTopic.isNotEmpty()) { "研究主题不能为空。" }
        val roundsAllowed = maxRounds.coerceIn(1, 3)
        val pageLimit = maxPages.coerceIn(1, 6)
        val engineFilter = normalizeEngines(engines)
        val baseQueries = (listOf(cleanTopic) + extraQueries.map { it.trim() }.filter { it.isNotEmpty() })
            .distinct()
            .take(MAX_QUERIES)

        val allHits = LinkedHashMap<String, AggregatedHit>()
        val allSources = LinkedHashMap<String, SessionSource>()
        val pages = mutableListOf<FetchedDocument>()
        val fetchErrors = mutableListOf<String>()
        val failures = mutableListOf<EngineFailure>()
        val attempted = LinkedHashSet<String>()
        var remainingPages = pageLimit
        var totalChars = 0
        var roundsRun = 0
        var enginesUsed: List<String> = engineFilter.orEmpty()
        var backendId = ""

        for (round in 1..roundsAllowed) {
            val queries = if (round == 1) baseQueries else followUpQueries(cleanTopic, round)
            if (queries.isEmpty()) break
            currentCoroutineContext().ensureActive()
            progress("researching", "第 $round/$roundsAllowed 轮搜索：${queries.joinToString("；").take(50)}")
            val outcome = try {
                val effective = applyRecency(queries, recency)
                val response = router.search(WebSearchRequest(effective, engineFilter, RESEARCH_SEARCH_LIMIT))
                val hits = aggregate(response.hits)
                val selected = hits.take(MAX_ROUND_HITS)
                val registered = register(conversationId, selected.map { it.toDraft(response.backendId) })
                SearchOutcome(
                    queries = effective,
                    hits = selected,
                    sources = registered,
                    partialFailures = response.partialFailures,
                    engines = response.effectiveEngines,
                    backendId = response.backendId
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackendException) {
                if (round == 1 && allHits.isEmpty()) {
                    throw BackendException(e.kind, "搜索失败：${e.message}", e.retryable, e.httpCode, e.errorCode)
                }
                failures.add(EngineFailure("搜索", e.message ?: "搜索失败"))
                null
            }
            if (outcome == null) break
            roundsRun = round
            if (outcome.backendId.isNotBlank()) backendId = outcome.backendId
            if (outcome.engines.isNotEmpty()) enginesUsed = outcome.engines
            failures.addAll(outcome.partialFailures)
            outcome.hits.forEach { hit -> if (hit.canonicalUrl !in allHits) allHits[hit.canonicalUrl] = hit }
            outcome.sources.forEach { src ->
                allSources[src.sourceKey] = mergeSource(allSources[src.sourceKey], src)
            }

            if (remainingPages <= 0) continue
            val roundsLeft = roundsAllowed - round + 1
            val perRound = maxOf(1, remainingPages / roundsLeft)
            val candidates = outcome.hits
                .filter { it.canonicalUrl !in attempted && PublicUrlGuard.isAllowed(it.url) }
                .take(minOf(perRound, remainingPages))
            if (candidates.isEmpty()) continue
            val budgetLeft = RESEARCH_TOTAL_CHARS - totalChars
            if (budgetLeft < 600) continue
            val perPageChars = minOf(
                RESEARCH_PER_PAGE_CHARS.toLong(),
                budgetLeft.toLong(),
                maxOf(600L, budgetLeft.toLong() / maxOf(1, candidates.size))
            ).toInt()
            progress("researching", "第 $round 轮读取 ${candidates.size} 个网页")
            val batch = candidates.map { it.canonicalUrl to it.url }
            batch.forEach { attempted.add(it.first) }
            remainingPages -= batch.size
            val items = coroutineScope {
                val semaphore = Semaphore(FETCH_CONCURRENCY)
                batch.map { (_, url) ->
                    async {
                        semaphore.withPermit {
                            fetchOne(url, perPageChars, includeLinks = false, conversationId = conversationId, progress = progress)
                        }
                    }
                }.awaitAll()
            }
            items.forEach { item ->
                val source = item.source
                if (item.success && source != null) {
                    pages.add(FetchedDocument(source = source, content = item.content, truncated = item.truncated))
                    totalChars += item.content.length
                    allSources[source.sourceKey] = mergeSource(allSources[source.sourceKey], source)
                } else {
                    fetchErrors.add("${hostOf(item.url)}：${item.error ?: "读取失败"}")
                }
            }
        }

        return ResearchOutcome(
            topic = cleanTopic,
            sources = allSources.values.toList(),
            pages = pages,
            fetchErrors = fetchErrors,
            partialFailures = failures.distinctBy { it.engine to it.message },
            rounds = roundsRun,
            engines = enginesUsed,
            backendId = backendId,
            totalChars = totalChars
        )
    }

    /** Reciprocal Rank Fusion across engines/queries plus canonical URL and title dedupe. */
    fun aggregate(hits: List<RawHit>): List<AggregatedHit> {
        if (hits.isEmpty()) return emptyList()
        class Acc(
            val canonicalUrl: String,
            var url: String,
            var title: String,
            var snippet: String,
            val engines: LinkedHashSet<String>,
            val sources: LinkedHashSet<String>,
            var score: Double,
            var bestRank: Int
        )

        val byCanonical = LinkedHashMap<String, Acc>()
        for (hit in hits) {
            val canonical = WebUrlCanonicalizer.canonicalize(hit.url) ?: continue
            val weight = ENGINE_WEIGHTS[hit.engine.lowercase()] ?: DEFAULT_ENGINE_WEIGHT
            val rrf = weight / (RRF_K + hit.rank.coerceAtLeast(1))
            val existing = byCanonical[canonical]
            if (existing == null) {
                byCanonical[canonical] = Acc(
                    canonicalUrl = canonical,
                    url = hit.url.trim(),
                    title = hit.title,
                    snippet = hit.snippet,
                    engines = linkedSetOf(hit.engine.ifBlank { hit.source }),
                    sources = linkedSetOf(hit.source),
                    score = rrf,
                    bestRank = hit.rank
                )
            } else {
                existing.score += rrf
                if (hit.rank < existing.bestRank) {
                    existing.bestRank = hit.rank
                    existing.url = hit.url.trim()
                }
                if (hit.title.length > existing.title.length) existing.title = hit.title
                if (hit.snippet.length > existing.snippet.length) existing.snippet = hit.snippet
                if (hit.engine.isNotBlank()) existing.engines.add(hit.engine)
                if (hit.source.isNotBlank()) existing.sources.add(hit.source)
            }
        }

        val base = byCanonical.values.map {
            AggregatedHit(
                canonicalUrl = it.canonicalUrl,
                url = it.url,
                title = it.title,
                snippet = it.snippet,
                engines = it.engines.toList(),
                sources = it.sources.toList(),
                score = it.score,
                bestRank = it.bestRank
            )
        }.sortedWith(compareByDescending<AggregatedHit> { it.score }.thenBy { it.bestRank })

        val merged = mutableListOf<AggregatedHit>()
        for (hit in base) {
            val dupIndex = merged.indexOfFirst { existing ->
                existing.canonicalUrl != hit.canonicalUrl &&
                    WebUrlCanonicalizer.similarity(existing.title, hit.title) >= NEAR_DUP_THRESHOLD
            }
            if (dupIndex < 0) {
                merged.add(hit)
                continue
            }
            val existing = merged[dupIndex]
            val keepHitAsPrimary = hit.score > existing.score
            merged[dupIndex] = AggregatedHit(
                canonicalUrl = if (keepHitAsPrimary) hit.canonicalUrl else existing.canonicalUrl,
                url = if (keepHitAsPrimary) hit.url else existing.url,
                title = if (hit.title.length > existing.title.length) hit.title else existing.title,
                snippet = if (hit.snippet.length > existing.snippet.length) hit.snippet else existing.snippet,
                engines = (existing.engines + hit.engines).distinct(),
                sources = (existing.sources + hit.sources).distinct(),
                score = existing.score + hit.score * 0.5,
                bestRank = minOf(existing.bestRank, hit.bestRank)
            )
        }
        return merged.sortedWith(compareByDescending<AggregatedHit> { it.score }.thenBy { it.bestRank })
    }

    private suspend fun fetchOne(
        url: String,
        maxChars: Int,
        includeLinks: Boolean,
        conversationId: Long?,
        progress: WebProgress
    ): FetchItem {
        val cleanUrl = url.trim()
        val canonical = WebUrlCanonicalizer.canonicalize(cleanUrl) ?: cleanUrl
        val cached = sessionCache.find(conversationId ?: 0L, canonical)
        if (cached != null && cached.fetchedAt != null && cached.contentExcerpt.isNotBlank()) {
            val available = cached.contentExcerpt
            if (available.length >= maxChars || !cached.truncated) {
                progress("fetching", "已复用缓存：${hostOf(cached.url)}")
                return FetchItem(
                    url = cached.url,
                    source = cached,
                    content = available.take(maxChars),
                    truncated = cached.truncated
                )
            }
        }
        return try {
            val response = router.fetch(
                WebFetchRequest(
                    url = cleanUrl,
                    maxChars = maxChars,
                    renderMode = "auto",
                    readability = true,
                    includeLinks = includeLinks
                )
            )
            val fullClean = UntrustedContent.sanitize(response.content)
            val content = fullClean.take(maxChars)
            if (content.isBlank()) {
                return FetchItem(
                    url = cleanUrl,
                    error = "网页没有提取到可读正文（可能需要登录、被反爬拦截或不是文本页面）"
                )
            }
            val truncated = response.truncated || content.length < fullClean.length
            val finalUrl = response.finalUrl.ifBlank { response.url.ifBlank { cleanUrl } }
            val finalCanonical = WebUrlCanonicalizer.canonicalize(finalUrl) ?: canonical
            val draft = SessionSource(
                sourceKey = "",
                url = finalUrl,
                canonicalUrl = finalCanonical,
                title = UntrustedContent.sanitizeTitle(response.title.ifBlank { hostOf(finalUrl) }).take(200),
                siteName = UntrustedContent.sanitizeTitle(response.siteName.ifBlank { hostOf(finalUrl) }).take(100),
                snippet = UntrustedContent.sanitize(response.excerpt).take(300),
                engine = response.retrievalMethod.ifBlank { "fetch" },
                backend = response.backendId,
                fetchedAt = now(),
                contentExcerpt = content,
                contentHash = sha256(content),
                truncated = truncated
            )
            val registered = register(conversationId, listOf(draft)).firstOrNull() ?: draft
            progress("fetching", "已读取：${hostOf(finalUrl)}（${content.length} 字${if (truncated) "，已截断" else ""}）")
            FetchItem(url = finalUrl, source = registered, content = content, truncated = truncated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendException) {
            FetchItem(url = cleanUrl, error = e.message ?: "读取失败")
        } catch (e: Exception) {
            FetchItem(url = cleanUrl, error = e.message ?: "读取失败")
        }
    }

    private suspend fun register(conversationId: Long?, drafts: List<SessionSource>): List<SessionSource> {
        if (drafts.isEmpty()) return emptyList()
        val registered = sessionCache.register(conversationId ?: 0L, drafts)
        if (conversationId != null && conversationId > 0) {
            sourceStore?.saveSources(conversationId, registered)
        }
        return registered
    }

    private fun AggregatedHit.toDraft(backend: String): SessionSource = SessionSource(
        sourceKey = "",
        url = url,
        canonicalUrl = canonicalUrl,
        title = UntrustedContent.sanitizeTitle(title).take(200),
        siteName = UntrustedContent.sanitizeTitle(sources.firstOrNull() ?: hostOf(url)).take(100),
        snippet = UntrustedContent.sanitize(snippet).take(300),
        engine = engines.joinToString(","),
        backend = backend
    )

    private fun mergeSource(existing: SessionSource?, incoming: SessionSource): SessionSource {
        if (existing == null) return incoming
        return existing.copy(
            url = incoming.url.ifBlank { existing.url },
            title = incoming.title.ifBlank { existing.title },
            siteName = incoming.siteName.ifBlank { existing.siteName },
            snippet = incoming.snippet.ifBlank { existing.snippet },
            engine = incoming.engine.ifBlank { existing.engine },
            backend = incoming.backend.ifBlank { existing.backend },
            fetchedAt = incoming.fetchedAt ?: existing.fetchedAt,
            contentExcerpt = incoming.contentExcerpt.ifBlank { existing.contentExcerpt },
            contentHash = incoming.contentHash.ifBlank { existing.contentHash },
            truncated = incoming.truncated || existing.truncated
        )
    }

    private fun normalizeEngines(engines: List<String>?): List<String>? =
        engines?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.distinct()?.takeIf { it.isNotEmpty() }

    private fun applyRecency(queries: List<String>, recency: String?): List<String> {
        val suffix = when (recency?.trim()?.lowercase()) {
            "day", "d", "today" -> " 今天"
            "week", "w" -> " 本周"
            "month", "m" -> " 本月"
            else -> null
        } ?: return queries
        return queries.map { query ->
            val word = suffix.trim()
            if (query.contains(word)) query else (query + suffix).trim()
        }
    }

    private fun followUpQueries(topic: String, round: Int): List<String> {
        val raw = when (round) {
            2 -> listOf("$topic 官网", "$topic GitHub")
            3 -> listOf("$topic 最新", "$topic 使用方法")
            else -> emptyList()
        }
        return raw.map { it.trim().take(80) }.filter { it.isNotEmpty() }.distinct().take(2)
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val MAX_QUERIES = 4
        const val MAX_FETCH_URLS = 4
        const val FETCH_CONCURRENCY = 3
        const val DEFAULT_FETCH_CHARS = 6000
        const val RESEARCH_TOTAL_CHARS = 12_000
        const val RESEARCH_PER_PAGE_CHARS = 2_500
        const val RESEARCH_SEARCH_LIMIT = 6
        const val MAX_ROUND_HITS = 12
        private const val RRF_K = 60.0
        private const val NEAR_DUP_THRESHOLD = 0.82
        private const val DEFAULT_ENGINE_WEIGHT = 0.8
        private val ENGINE_WEIGHTS = mapOf(
            "bing" to 1.0,
            "baidu" to 1.0,
            "google" to 1.0,
            "sogou" to 0.9,
            "brave" to 0.9,
            "startpage" to 0.85,
            "duckduckgo" to 0.85,
            "exa" to 0.8,
            "csdn" to 0.75,
            "juejin" to 0.75,
            "hackernews" to 0.75,
            "linuxdo" to 0.7,
            "keenable" to 0.7
        )
    }
}

private fun hostOf(url: String): String =
    url.trim().toHttpUrlOrNull()?.host?.removePrefix("www.") ?: url.trim().take(40)
