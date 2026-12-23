package com.personal.aiassistant.agent.tools

import com.personal.aiassistant.domain.ToolResult
import kotlinx.serialization.json.JsonObject

class WebSearchTool : AgentTool {
    override val name = "web_search"
    override val description =
        "使用用户配置的搜索服务（Brave、Tavily、Serper 或自定义端点）联网搜索，返回标题、摘要和来源链接。回答时必须注明来源 URL。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "query": {"type": "string", "description": "搜索关键词"},
            "count": {"type": "integer", "description": "结果数量，1-8，默认 5"}
          },
          "required": ["query"]
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.SEARCH

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "联网搜索"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val query = args.reqStr("query")
            val count = (args.long("count")?.toInt() ?: 5).coerceIn(1, 8)
            val results = ctx.searchClient.search(query, count)
            if (results.isEmpty()) {
                ToolResult.ok("没有找到与“$query”相关的结果。")
            } else {
                ToolResult.ok(
                    buildString {
                        append("“$query”的搜索结果：\n")
                        results.forEachIndexed { index, r ->
                            append("${index + 1}. ${r.title}\n   ${r.url}\n")
                            if (r.snippet.isNotBlank()) append("   ${r.snippet.take(400)}\n")
                            append("   来源：${r.source}\n")
                        }
                    }.trim()
                )
            }
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "联网搜索失败。")
        }
    }
}
