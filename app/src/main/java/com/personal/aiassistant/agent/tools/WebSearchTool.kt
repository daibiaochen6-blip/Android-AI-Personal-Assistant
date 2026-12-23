package com.personal.aiassistant.agent.tools

import com.personal.aiassistant.domain.ToolResult
import kotlinx.serialization.json.JsonObject

class WebSearchTool : AgentTool {
    override val name = "web_search"
    override val description =
        "Search the web with the user's configured search provider (Brave, Tavily, Serper or custom). " +
            "Returns titles, snippets and source URLs. Always cite the source URLs in your answer."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "query": {"type": "string", "description": "Search query"},
            "count": {"type": "integer", "description": "Number of results, 1-8 (default 5)"}
          },
          "required": ["query"]
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.SEARCH

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "Search the web"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val query = args.reqStr("query")
            val count = (args.long("count")?.toInt() ?: 5).coerceIn(1, 8)
            val results = ctx.searchClient.search(query, count)
            if (results.isEmpty()) {
                ToolResult.ok("No search results for \"$query\".")
            } else {
                ToolResult.ok(
                    buildString {
                        append("Search results for \"$query\":\n")
                        results.forEachIndexed { index, r ->
                            append("${index + 1}. ${r.title}\n   ${r.url}\n")
                            if (r.snippet.isNotBlank()) append("   ${r.snippet.take(400)}\n")
                            append("   Source: ${r.source}\n")
                        }
                    }.trim()
                )
            }
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Web search failed.")
        }
    }
}
