package com.personal.aiassistant.core.websearch

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * App-side SSRF guard: only public http(s) URLs may be fetched.
 * The daemon performs its own DNS/redirect validation; this is the last line of defence in case
 * the backend is ever replaced or misconfigured.
 */
object PublicUrlGuard {
    sealed interface Result {
        data class Allowed(val url: String, val host: String) : Result
        data class Rejected(val reason: String) : Result
    }

    fun check(raw: String): Result {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return Result.Rejected("URL 为空")
        val parsed = trimmed.toHttpUrlOrNull()
            ?: return Result.Rejected("不是有效的网址：${trimmed.take(80)}")
        val scheme = parsed.scheme.lowercase()
        if (scheme != "http" && scheme != "https") {
            return Result.Rejected("只允许读取 http/https 网页，已拒绝 ${parsed.scheme} 链接")
        }
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            return Result.Rejected("不允许带用户名或密码的网址")
        }
        val host = parsed.host.lowercase().trimEnd('.').removePrefix("[").removeSuffix("]")
        if (host.isEmpty()) return Result.Rejected("网址缺少主机名")
        if (host.contains(':')) {
            if (isBlockedIpv6(host)) return Result.Rejected("不允许读取内网或保留地址：$host")
            return Result.Allowed(parsed.toString(), host)
        }
        if (isBlockedHostname(host)) return Result.Rejected("不允许读取本机或内网地址：$host")
        if (isBlockedIpv4(host)) return Result.Rejected("不允许读取内网或保留地址：$host")
        return Result.Allowed(parsed.toString(), host)
    }

    fun isAllowed(raw: String): Boolean = check(raw) is Result.Allowed

    private fun isBlockedHostname(host: String): Boolean =
        host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host == "metadata.google.internal" ||
            host == "0.0.0.0"

    private fun isBlockedIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val nums = parts.map { it.toIntOrNull() ?: return false }
        if (nums.any { it !in 0..255 }) return false
        val a = nums[0]
        val b = nums[1]
        val c = nums[2]
        return when {
            a == 0 || a == 10 || a == 127 -> true
            a == 100 && b in 64..127 -> true
            a == 169 && b == 254 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            a == 192 && b == 0 && (c == 0 || c == 2) -> true
            a == 198 && (b == 18 || b == 19) -> true
            a == 198 && b == 51 && c == 100 -> true
            a == 203 && b == 0 && c == 113 -> true
            a >= 224 -> true
            else -> false
        }
    }

    private fun isBlockedIpv6(host: String): Boolean {
        val inner = host.lowercase()
        if (inner == "::" || inner == "::1" || inner == "0:0:0:0:0:0:0:1") return true
        // IPv4-mapped / IPv4-compatible addresses are conservatively blocked.
        if (inner.startsWith("::ffff:")) return true
        val firstHextet = inner.substringBefore(':').toIntOrNull(16) ?: return true
        // fc00::/7 unique local, fe80::/10 link local, ff00::/8 multicast
        return (firstHextet and 0xfe00) == 0xfc00 ||
            (firstHextet and 0xffc0) == 0xfe80 ||
            (firstHextet and 0xff00) == 0xff00
    }
}
