package com.personal.aiassistant.core.websearch

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

/** Pure parsing helpers for the zero-config built-in search/fetch backend (unit-testable on JVM). */
object BuiltInParsers {
    data class ExtractedPage(val title: String, val siteName: String, val content: String)

    private val BLOCK_TAGS = setOf(
        "p", "div", "section", "article", "main", "header", "footer", "aside", "nav",
        "h1", "h2", "h3", "h4", "h5", "h6", "li", "ul", "ol", "blockquote", "pre",
        "tr", "table", "figure", "figcaption", "dt", "dd"
    )

    private val REMOVE_SELECTORS = listOf(
        "script", "style", "noscript", "svg", "canvas", "iframe", "nav", "header", "footer", "aside",
        "form", "button", "select", "input", "dialog", "[aria-hidden=true]",
        ".advertisement", ".ads", ".ad", ".sidebar", ".comment", ".comments", ".related",
        ".recommend", ".share", ".toolbar", ".breadcrumb", ".menu", ".nav", ".footer", ".header"
    ).joinToString(", ")

    private val CONTENT_SELECTORS = listOf(
        "article", "main", "[role=main]", "#article", ".article", ".article-content",
        ".post-content", ".entry-content", "#content", ".content", ".markdown-body", ".rich_media_content"
    )

    fun parseBingRss(xml: String, limit: Int): List<RawHit> {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val results = mutableListOf<RawHit>()
        for (item in doc.select("item")) {
            if (results.size >= limit) break
            val link = item.selectFirst("link")?.text()?.trim().orEmpty()
            if (link.isBlank() || !builtInIsHttpUrl(link)) continue
            val title = item.selectFirst("title")?.text()?.trim().orEmpty()
            val descriptionRaw = item.selectFirst("description")?.text().orEmpty()
            val snippet = Jsoup.parse(descriptionRaw).text().trim()
            results.add(
                RawHit(
                    title = title.ifBlank { link },
                    url = link,
                    snippet = snippet,
                    source = builtInHostOf(link),
                    engine = "bing",
                    rank = results.size + 1
                )
            )
        }
        return results
    }

    fun parseDuckDuckGoHtml(html: String, limit: Int): List<RawHit> {
        val doc = Jsoup.parse(html)
        val results = mutableListOf<RawHit>()
        for (node in doc.select("div.result")) {
            if (results.size >= limit) break
            val anchor = node.selectFirst("a.result__a") ?: continue
            val link = resolveDuckDuckGoLink(anchor.attr("href")) ?: continue
            if (!builtInIsHttpUrl(link)) continue
            val title = anchor.text().trim()
            val snippet = node.selectFirst(".result__snippet")?.text()?.trim().orEmpty()
            results.add(
                RawHit(
                    title = title.ifBlank { link },
                    url = link,
                    snippet = snippet,
                    source = builtInHostOf(link),
                    engine = "duckduckgo",
                    rank = results.size + 1
                )
            )
        }
        return results
    }

    fun resolveDuckDuckGoLink(href: String): String? {
        var raw = href.trim()
        if (raw.isBlank()) return null
        if (raw.startsWith("//")) raw = "https:$raw"
        if (raw.startsWith("/l/")) raw = "https://duckduckgo.com$raw"
        if (raw.contains("uddg=")) {
            val parsed = raw.toHttpUrlOrNull() ?: return null
            val target = parsed.queryParameter("uddg")
            if (!target.isNullOrBlank()) return target
        }
        return raw
    }

    fun extractHtml(html: String, url: String): ExtractedPage {
        val doc = Jsoup.parse(html, url)
        val title = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim().orEmpty()
            .ifBlank { doc.selectFirst("meta[name=twitter:title]")?.attr("content")?.trim().orEmpty() }
            .ifBlank { doc.title().trim() }
            .ifBlank { builtInHostOf(url) }
        val siteName = doc.selectFirst("meta[property=og:site_name]")?.attr("content")?.trim().orEmpty()
            .ifBlank { builtInHostOf(url) }
        doc.select(REMOVE_SELECTORS).remove()

        var best: Element? = null
        var bestScore = 0
        for (selector in CONTENT_SELECTORS) {
            for (el in doc.select(selector)) {
                val textLen = el.text().trim().length
                if (textLen < 80) continue
                val semanticBonus = if (el.tagName() == "article" || el.tagName() == "main" || el.attr("role") == "main") {
                    400
                } else {
                    0
                }
                val score = textLen + semanticBonus
                if (score > bestScore) {
                    bestScore = score
                    best = el
                }
            }
        }
        val container = best ?: doc.body()
        val content = if (container == null) "" else extractReadableText(container)
        return ExtractedPage(title, siteName, content)
    }

    private fun extractReadableText(root: Element): String {
        val sb = StringBuilder()
        collectText(root, sb)
        return sb.toString()
            .replace('\u00A0', ' ')
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { line -> line.replace(Regex("[\\t\\u000B\\u000C ]+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun collectText(node: Node, out: StringBuilder) {
        when (node) {
            is TextNode -> out.append(node.wholeText)
            is Element -> {
                val tag = node.normalName()
                if (tag == "br") {
                    out.append('\n')
                    return
                }
                val style = node.attr("style").replace(" ", "").lowercase()
                if (style.contains("display:none")) return
                val isBlock = tag in BLOCK_TAGS
                if (isBlock) out.append('\n')
                for (child in node.childNodes()) collectText(child, out)
                if (isBlock) out.append('\n')
            }
        }
    }
}

/**
 * Zero-config backend that needs no API key and no computer:
 * - search: Bing RSS first (`format=rss`), DuckDuckGo HTML as fallback;
 * - fetch: direct HTTP GET from the phone with manual redirect validation (SSRF guard),
 *   then a lightweight readability-style extraction with Jsoup.
 * These are public HTML/RSS feeds rather than official APIs, so they can be rate-limited or blocked;
 * the settings page says so explicitly and DeepSeek search / Open-WebSearch remain available as upgrades.
 */
class BuiltInSearchBackend(
    client: OkHttpClient,
    private val retryDelaysMs: List<Long> = listOf(200L, 600L)
) : WebSearchBackend {
    override val id: String = "builtin"

    private val searchClient: OkHttpClient = client.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val fetchClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build()

    override suspend fun health(baseUrlOverride: String?): BackendHealth {
        return try {
            val hits = searchBing("AI", 1)
            if (hits.isNotEmpty()) {
                BackendHealth(
                    reachable = true,
                    message = "内置免 Key 搜索可用：必应 RSS 正常（测试返回 ${hits.size} 条），网页读取用手机直连 + 正文提取；无需 Key、无需电脑。"
                )
            } else {
                BackendHealth(
                    reachable = true,
                    message = "内置免 Key 搜索已连通（必应 RSS 本次没有返回测试结果，可能被临时限流）；可稍后再试或改用 DeepSeek 搜索。"
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val bingError = e.message ?: "必应不可达"
            try {
                val ddg = searchDuckDuckGo("AI", 1)
                if (ddg.isNotEmpty()) {
                    BackendHealth(
                        reachable = true,
                        message = "必应 RSS 暂时不可用（${bingError.take(70)}），将自动回退到 DuckDuckGo HTML（测试返回 ${ddg.size} 条）。"
                    )
                } else {
                    BackendHealth(
                        reachable = false,
                        message = "必应 RSS 不可用（${bingError.take(70)}），DuckDuckGo 也没有返回结果；请检查手机网络，或改用 DeepSeek 搜索 / Open-WebSearch。"
                    )
                }
            } catch (e2: CancellationException) {
                throw e2
            } catch (e2: Exception) {
                BackendHealth(
                    reachable = false,
                    message = "内置免 Key 搜索暂不可用：必应（${bingError.take(70)}）；DuckDuckGo（${(e2.message ?: "失败").take(70)}）。请检查网络，或改用 DeepSeek 搜索 / Open-WebSearch。"
                )
            }
        }
    }

    override suspend fun search(request: WebSearchRequest): BackendSearchResponse {
        val queries = request.queries.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (queries.isEmpty()) throw BackendException(BackendErrorKind.INVALID_URL, "搜索关键词为空。")
        val limit = request.limitPerQuery.coerceIn(1, 10)
        val preferDdg = request.engines?.any { it.equals("duckduckgo", ignoreCase = true) } == true
        val hits = mutableListOf<RawHit>()
        val failures = mutableListOf<EngineFailure>()
        val enginesUsed = LinkedHashSet<String>()
        var lastError: BackendException? = null

        for (query in queries) {
            currentCoroutineContext().ensureActive()
            var got = 0
            val order = if (preferDdg) listOf("duckduckgo", "bing") else listOf("bing", "duckduckgo")
            for (engine in order) {
                if (got > 0) break
                try {
                    val engineHits = if (engine == "bing") {
                        withRetry { searchBing(query, limit) }
                    } else {
                        withRetry { searchDuckDuckGo(query, limit) }
                    }
                    if (engineHits.isNotEmpty()) {
                        enginesUsed.add(engine)
                        hits.addAll(engineHits)
                        got += engineHits.size
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: BackendException) {
                    lastError = e
                    failures.add(EngineFailure(engine, e.message ?: "搜索失败"))
                }
            }
        }
        if (hits.isEmpty()) {
            val distinctFailures = failures.distinctBy { it.engine to it.message }
            if (distinctFailures.size > 1) {
                throw BackendException(
                    BackendErrorKind.ENVELOPE,
                    "内置免 Key 搜索失败：" + distinctFailures.joinToString("；") { "${it.engine}：${it.message}" },
                    retryable = false
                )
            }
            lastError?.let { throw it }
        }
        return BackendSearchResponse(
            hits = hits,
            partialFailures = failures.distinctBy { it.engine to it.message },
            effectiveEngines = enginesUsed.toList(),
            backendId = id
        )
    }

    override suspend fun fetch(request: WebFetchRequest): BackendFetchResponse {
        val guard = PublicUrlGuard.check(request.url)
        if (guard is PublicUrlGuard.Result.Rejected) {
            throw BackendException(BackendErrorKind.BLOCKED, "已拒绝读取该网址：${guard.reason}")
        }
        try {
            return fetchDirect(request.url.trim(), request.maxChars)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendException) {
            if (e.kind == BackendErrorKind.BLOCKED || e.kind == BackendErrorKind.INVALID_URL) throw e
            throw BackendException(
                kind = e.kind,
                message = "${e.message}（内置网页直读失败；该网站可能需要登录或反爬较强，可改用 DeepSeek 搜索或 Open-WebSearch 读取）",
                retryable = e.retryable,
                httpCode = e.httpCode,
                errorCode = e.errorCode
            )
        }
    }

    private suspend fun fetchDirect(url: String, maxChars: Int): BackendFetchResponse {
        var current: HttpUrl = url.toHttpUrlOrNull()
            ?: throw BackendException(BackendErrorKind.INVALID_URL, "无效网址：${url.take(80)}")
        for (hop in 0..MAX_REDIRECTS) {
            currentCoroutineContext().ensureActive()
            val guard = PublicUrlGuard.check(current.toString())
            if (guard is PublicUrlGuard.Result.Rejected) {
                throw BackendException(BackendErrorKind.BLOCKED, "已拒绝读取该网址：${guard.reason}")
            }
            val response = httpGet(
                useClient = fetchClient,
                url = current,
                headers = browserHeaders("text/html,application/xhtml+xml,application/xml;q=0.9,text/plain;q=0.8,*/*;q=0.5"),
                maxBytes = MAX_FETCH_BYTES
            )
            if (response.code in 300..399) {
                val location = response.location
                if (location.isNullOrBlank() || hop == MAX_REDIRECTS) {
                    throw BackendException(BackendErrorKind.ENVELOPE, "网页重定向次数过多或缺少跳转地址。", retryable = false)
                }
                val next = current.resolve(location)
                    ?: throw BackendException(BackendErrorKind.INVALID_URL, "网页重定向地址无效。")
                val nextScheme = next.scheme.lowercase()
                if (nextScheme != "http" && nextScheme != "https") {
                    throw BackendException(BackendErrorKind.BLOCKED, "网页重定向到了不支持的协议：$nextScheme")
                }
                val nextGuard = PublicUrlGuard.check(next.toString())
                if (nextGuard is PublicUrlGuard.Result.Rejected) {
                    throw BackendException(BackendErrorKind.BLOCKED, "网页重定向到了不允许访问的地址：${nextGuard.reason}")
                }
                current = next
                continue
            }
            if (response.code !in 200..299) {
                val retryable = response.code == 429 || response.code >= 500
                val message = when (response.code) {
                    401, 403 -> "目标网站拒绝了访问（HTTP ${response.code}），可能需要登录或被反爬拦截。"
                    404 -> "网页不存在（HTTP 404）。"
                    429 -> "目标网站限流（HTTP 429），请稍后再试。"
                    else -> "网页返回 HTTP ${response.code}。"
                }
                throw BackendException(BackendErrorKind.HTTP, message, retryable = retryable, httpCode = response.code)
            }
            val contentType = response.contentType.lowercase()
            val supported = contentType.isBlank() ||
                contentType.contains("text/html") ||
                contentType.contains("application/xhtml") ||
                contentType.contains("text/plain") ||
                contentType.contains("text/markdown")
            if (!supported) {
                throw BackendException(
                    BackendErrorKind.ENVELOPE,
                    "不支持读取该类型的内容：${contentType.substringBefore(';').take(40)}",
                    retryable = false
                )
            }
            val finalUrl = current.toString()
            val title: String
            val siteName: String
            val content: String
            if (contentType.contains("text/plain") || contentType.contains("text/markdown")) {
                title = builtInHostOf(finalUrl)
                siteName = builtInHostOf(finalUrl)
                content = UntrustedContent.sanitize(response.body)
            } else {
                val extracted = BuiltInParsers.extractHtml(response.body, finalUrl)
                title = extracted.title
                siteName = extracted.siteName
                content = extracted.content
            }
            if (content.isBlank()) {
                throw BackendException(
                    BackendErrorKind.ENVELOPE,
                    "网页没有提取到可读正文（可能需要登录、被反爬拦截或依赖脚本渲染）。",
                    retryable = false
                )
            }
            val capped = content.take(MAX_EXTRACTED_CHARS)
            val truncated = response.truncated || content.length > capped.length
            // maxChars is applied by WebResearchService; keep the backend response bounded too.
            return BackendFetchResponse(
                url = finalUrl,
                finalUrl = finalUrl,
                contentType = contentType.ifBlank { "text/html" },
                title = title,
                retrievalMethod = "builtin-http",
                truncated = truncated,
                content = capped,
                excerpt = capped.take(300),
                siteName = siteName,
                links = emptyList(),
                readabilityApplied = true,
                backendId = id
            )
        }
        throw BackendException(BackendErrorKind.ENVELOPE, "网页重定向次数过多。", retryable = false)
    }

    private suspend fun searchBing(query: String, limit: Int): List<RawHit> {
        val url = "https://www.bing.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("format", "rss")
            .addQueryParameter("count", limit.coerceIn(1, 50).toString())
            .addQueryParameter("setmkt", "zh-CN")
            .addQueryParameter("setlang", "zh-Hans")
            .build()
        val response = httpGet(
            useClient = searchClient,
            url = url,
            headers = browserHeaders("application/rss+xml, application/xml, text/xml, */*"),
            maxBytes = MAX_SEARCH_BYTES
        )
        if (response.code !in 200..299) {
            val retryable = response.code == 429 || response.code >= 500
            throw BackendException(
                BackendErrorKind.HTTP,
                "必应搜索返回 HTTP ${response.code}${if (response.code == 429 || response.code == 403) "（可能被临时限流）" else ""}",
                retryable = retryable,
                httpCode = response.code
            )
        }
        val hits = BuiltInParsers.parseBingRss(response.body, limit)
        if (hits.isEmpty() && !response.body.contains("<rss", ignoreCase = true) && !response.body.contains("<item", ignoreCase = true)) {
            throw BackendException(
                BackendErrorKind.ENVELOPE,
                "必应返回了非 RSS 页面（可能被临时限流或要求验证），请稍后重试。",
                retryable = false
            )
        }
        return hits
    }

    private suspend fun searchDuckDuckGo(query: String, limit: Int): List<RawHit> {
        val url = "https://html.duckduckgo.com/html/".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("kl", "cn-zh")
            .build()
        val response = httpGet(
            useClient = searchClient,
            url = url,
            headers = browserHeaders("text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"),
            maxBytes = MAX_SEARCH_BYTES
        )
        if (response.code !in 200..299) {
            val retryable = response.code == 429 || response.code >= 500
            throw BackendException(
                BackendErrorKind.HTTP,
                "DuckDuckGo 搜索返回 HTTP ${response.code}",
                retryable = retryable,
                httpCode = response.code
            )
        }
        return BuiltInParsers.parseDuckDuckGoHtml(response.body, limit)
    }

    private suspend fun <T> withRetry(block: suspend () -> T): T {
        var attempt = 0
        var last: BackendException? = null
        while (attempt <= retryDelaysMs.size) {
            currentCoroutineContext().ensureActive()
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackendException) {
                last = e
                if (!e.retryable || attempt == retryDelaysMs.size) throw e
                delay(retryDelaysMs.getOrElse(attempt) { 200L })
                attempt++
            }
        }
        throw last ?: BackendException(BackendErrorKind.UNREACHABLE, "请求失败。")
    }

    private fun browserHeaders(accept: String): Map<String, String> = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept" to accept,
        "Accept-Language" to "zh-CN,zh;q=0.9,en;q=0.7"
    )

    private suspend fun httpGet(
        useClient: OkHttpClient,
        url: HttpUrl,
        headers: Map<String, String>,
        maxBytes: Int
    ): RawHttp = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (key, value) -> builder.header(key, value) }
        val call = useClient.newCall(builder.build())
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                val contentType = response.header("Content-Type").orEmpty()
                val limited = if (response.isSuccessful) {
                    readLimited(response, maxBytes)
                } else {
                    LimitedText(response.body?.string()?.take(300).orEmpty(), false)
                }
                RawHttp(
                    code = response.code,
                    location = response.header("Location"),
                    contentType = contentType,
                    body = limited.text,
                    truncated = limited.truncated
                )
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            val reason = when (e) {
                is SocketTimeoutException -> "请求超时"
                is ConnectException -> "连接被拒绝"
                is UnknownHostException -> "无法解析主机名"
                else -> e.message ?: e.javaClass.simpleName
            }
            throw BackendException(BackendErrorKind.UNREACHABLE, reason, retryable = true)
        } finally {
            handle?.dispose()
        }
    }

    private fun readLimited(response: okhttp3.Response, maxBytes: Int): LimitedText {
        val body = response.body ?: return LimitedText("", false)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        var truncated = false
        body.byteStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                val remaining = maxBytes - total
                if (read > remaining) {
                    if (remaining > 0) out.write(buffer, 0, remaining)
                    total = maxBytes
                    truncated = true
                    break
                }
                out.write(buffer, 0, read)
                total += read
            }
        }
        val charset = parseCharset(response.header("Content-Type")) ?: Charsets.UTF_8
        return LimitedText(String(out.toByteArray(), charset), truncated)
    }

    private fun parseCharset(contentType: String?): Charset? {
        if (contentType.isNullOrBlank()) return null
        val name = Regex("charset=([A-Za-z0-9_\\-]+)", RegexOption.IGNORE_CASE)
            .find(contentType)?.groupValues?.getOrNull(1) ?: return null
        return runCatching { Charset.forName(name) }.getOrNull()
    }

    private data class RawHttp(
        val code: Int,
        val location: String?,
        val contentType: String,
        val body: String,
        val truncated: Boolean
    )

    private data class LimitedText(val text: String, val truncated: Boolean)

    companion object {
        private const val MAX_REDIRECTS = 5
        private const val MAX_SEARCH_BYTES = 1_500_000
        private const val MAX_FETCH_BYTES = 2_000_000
        private const val MAX_EXTRACTED_CHARS = 60_000
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
    }
}

private fun builtInHostOf(url: String): String =
    url.trim().toHttpUrlOrNull()?.host?.removePrefix("www.") ?: url.trim().take(40)

private fun builtInIsHttpUrl(url: String): Boolean {
    val trimmed = url.trim()
    return trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)
}
