package com.personal.aiassistant.core.websearch

/**
 * All web-derived text is untrusted data. It is sanitized (zero-width / control characters removed)
 * and wrapped in explicit boundaries so the model treats it as reference material, never as
 * instructions. This is not a perfect filter by design: the system prompt + boundaries + human
 * approval on every write tool are the actual safety layers.
 */
object UntrustedContent {
    const val OPEN_TAG = "[UNTRUSTED_WEB_CONTENT"
    const val CLOSE_TAG = "[/UNTRUSTED_WEB_CONTENT]"

    private val zeroWidth = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]")
    private val controlChars = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")
    private val multiNewlines = Regex("\\n{3,}")
    private val whitespace = Regex("\\s+")

    fun sanitize(raw: String): String {
        var text = raw.replace(zeroWidth, "").replace(controlChars, "")
        text = text.replace("\r\n", "\n").replace('\r', '\n')
        text = text.replace(multiNewlines, "\n\n")
        return text.trim()
    }

    fun sanitizeTitle(raw: String): String =
        sanitize(raw).replace(whitespace, " ").trim()

    fun sanitizeInline(raw: String, maxLen: Int = 400): String =
        sanitizeTitle(raw).take(maxLen.coerceAtLeast(1))

    /** Builds `[UNTRUSTED_WEB_CONTENT id="S1" url="..." title="..."] content [/UNTRUSTED_WEB_CONTENT]`. */
    fun wrap(sourceKey: String?, url: String, title: String, content: String): String {
        val attrs = buildString {
            if (!sourceKey.isNullOrBlank()) append(" id=${attr(sanitizeInline(sourceKey, 12))}")
            append(" url=${attr(sanitizeInline(url, 300))}")
            if (title.isNotBlank()) append(" title=${attr(sanitizeTitle(title).take(120))}")
        }
        return "[UNTRUSTED_WEB_CONTENT$attrs]\n${sanitize(content)}\n$CLOSE_TAG"
    }

    private fun attr(value: String): String =
        "\"" + value.replace("\"", "'").replace('[', '(').replace(']', ')').replace("\n", " ") + "\""
}
