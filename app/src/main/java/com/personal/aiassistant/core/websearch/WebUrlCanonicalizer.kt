package com.personal.aiassistant.core.websearch

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLEncoder

/**
 * URL canonicalization and title near-duplicate helpers used for multi-engine aggregation.
 * Original URLs are always preserved separately for display/opening; only the canonical form is
 * used as a dedupe key.
 */
object WebUrlCanonicalizer {
    private val TRACKING_PARAMS = setOf(
        "fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "twclid", "igshid",
        "spm", "spm_id_from", "vd_source", "ref", "ref_src", "ref_url", "referrer",
        "share_source", "share_medium", "share_plat", "share_session_id", "share_tag", "share_token",
        "mc_cid", "mc_eid", "mkt_tok", "trk", "trkcampaign", "sc_cid", "_hsenc", "_hsmi", "si"
    )

    private val TRACKING_PREFIXES = listOf("utm_")

    fun isTrackingParam(name: String): Boolean {
        val lower = name.lowercase()
        return lower in TRACKING_PARAMS || TRACKING_PREFIXES.any { lower.startsWith(it) }
    }

    fun canonicalize(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val url = trimmed.toHttpUrlOrNull() ?: return null
        val scheme = url.scheme.lowercase()
        if (scheme != "http" && scheme != "https") return null

        var host = url.host.lowercase().trimEnd('.')
        if (host.startsWith("www.")) host = host.removePrefix("www.")
        val segments = url.pathSegments.filter { it.isNotEmpty() }

        // GitHub links collapse to the repository root regardless of sub-page or www/case.
        if (host == "github.com" && segments.size >= 2) {
            val owner = segments[0].lowercase()
            val repo = segments[1].lowercase().removeSuffix(".git")
            if (owner.isNotEmpty() && repo.isNotEmpty()) {
                return "https://github.com/$owner/$repo"
            }
        }

        val builder = StringBuilder()
        builder.append(scheme).append("://").append(host)
        val defaultPort = if (scheme == "https") 443 else 80
        if (url.port != defaultPort) builder.append(':').append(url.port)

        // encodedPath keeps non-ASCII/escaped characters intact; drop trailing slash except root.
        val path = url.encodedPath.trimEnd('/')
        if (path.isNotEmpty()) builder.append(path)

        val kept = url.queryParameterNames
            .filterNot { isTrackingParam(it) }
            .sorted()
            .mapNotNull { name ->
                val values = url.queryParameterValues(name).filterNotNull()
                if (values.isEmpty()) null else name to values
            }
        if (kept.isNotEmpty()) {
            builder.append('?')
            builder.append(
                kept.joinToString("&") { (name, values) ->
                    val encodedName = encode(name)
                    values.joinToString("&") { value -> "$encodedName=${encode(value)}" }
                }
            )
        }
        return builder.toString()
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** Character bigrams for CJK + word tokens for Latin text, used for title similarity. */
    fun titleTokens(title: String): Set<String> {
        val normalized = title.lowercase()
        val tokens = LinkedHashSet<String>()
        val cjk = StringBuilder()
        for (ch in normalized) {
            if (ch.code >= 0x2E80 && ch.isLetterOrDigit()) {
                cjk.append(ch)
            } else if (cjk.isNotEmpty()) {
                addCjkBigrams(cjk.toString(), tokens)
                cjk.clear()
            }
        }
        if (cjk.isNotEmpty()) addCjkBigrams(cjk.toString(), tokens)
        Regex("[a-z0-9]{2,}").findAll(normalized).forEach { tokens.add(it.value) }
        return tokens
    }

    private fun addCjkBigrams(text: String, out: MutableSet<String>) {
        if (text.length < 2) {
            if (text.isNotEmpty()) out.add(text)
            return
        }
        for (i in 0 until text.length - 1) {
            out.add(text.substring(i, i + 2))
        }
    }

    fun similarity(a: String, b: String): Double {
        val setA = titleTokens(a)
        val setB = titleTokens(b)
        if (setA.isEmpty() || setB.isEmpty()) return 0.0
        val inter = setA.count { it in setB }
        val union = setA.size + setB.size - inter
        if (union <= 0) return 0.0
        return inter.toDouble() / union.toDouble()
    }
}
