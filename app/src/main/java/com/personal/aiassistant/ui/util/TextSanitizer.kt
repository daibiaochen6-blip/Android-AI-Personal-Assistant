package com.personal.aiassistant.ui.util

/**
 * Keeps chat replies friendly and clean: models sometimes ignore the "no Markdown" instruction,
 * so we strip headings, bold markers, code fences and bullet symbols for display.
 * The stored message is untouched; only the rendered text is simplified.
 */
object TextSanitizer {
    private val fenceRegex = Regex("```[a-zA-Z0-9_+-]*")

    fun forDisplay(raw: String): String {
        if (raw.isEmpty()) return raw
        var text = raw.replace(fenceRegex, "").replace("`", "")
        val lines = text.split("\n").map { line ->
            val trimmed = line.trimStart()
            when {
                trimmed.startsWith("#") -> trimmed.trimStart('#').trimStart()
                trimmed.startsWith("- ") -> "· " + trimmed.removePrefix("- ")
                trimmed.startsWith("* ") -> "· " + trimmed.removePrefix("* ")
                else -> line
            }
        }
        text = lines.joinToString("\n")
        text = text.replace("**", "").replace("__", "")
        // Remove leftover single asterisks used for emphasis, but keep simple math multiplication.
        text = text.replace(Regex("(?<!\\d)\\*(?!\\d)"), "")
        return text.trim()
    }
}
