package com.personal.aiassistant.agent.tools

import com.personal.aiassistant.domain.ToolResult
import kotlinx.serialization.json.JsonObject

private const val EMAIL_NOT_CONFIGURED =
    "邮箱尚未连接。当前版本只实现了可插拔的邮箱接口（计划支持 Gmail API / IMAP），" +
        "本机还没有绑定任何邮箱，因此没有读取任何邮件。请告诉用户在“邮箱”页面查看。"

class ListUnreadEmailsTool : AgentTool {
    override val name = "list_unread_emails"
    override val description = "列出已连接邮箱中的未读邮件。邮箱服务商接入前会如实返回未配置错误。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"limit": {"type": "integer", "description": "最多返回的未读邮件数量，默认 10"}},
          "required": []
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.EMAIL

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "读取未读邮件"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        if (!ctx.emailRepository.isConfigured()) return ToolResult.error(EMAIL_NOT_CONFIGURED)
        val limit = (args.long("limit")?.toInt() ?: 10).coerceIn(1, 30)
        val mails = ctx.emailRepository.listUnread(limit)
        if (mails.isEmpty()) return ToolResult.ok("没有未读邮件。")
        return ToolResult.ok(
            mails.joinToString("\n") { m ->
                "#${m.id} 发件人：${m.from} | 主题：${m.subject} | ${TimeUtil.format(m.receivedAt)}\n${m.snippet}"
            }
        )
    }
}

class SearchEmailsTool : AgentTool {
    override val name = "search_emails"
    override val description = "在已连接邮箱中搜索邮件。邮箱服务商接入前会如实返回未配置错误。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "query": {"type": "string", "description": "搜索关键词"},
            "limit": {"type": "integer", "description": "默认 10"}
          },
          "required": ["query"]
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.EMAIL

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "搜索邮件"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        if (!ctx.emailRepository.isConfigured()) return ToolResult.error(EMAIL_NOT_CONFIGURED)
        val query = args.reqStr("query")
        val limit = (args.long("limit")?.toInt() ?: 10).coerceIn(1, 30)
        val mails = ctx.emailRepository.search(query, limit)
        if (mails.isEmpty()) return ToolResult.ok("没有找到与“$query”匹配的邮件。")
        return ToolResult.ok(
            mails.joinToString("\n") { m ->
                "#${m.id} 发件人：${m.from} | 主题：${m.subject} | ${TimeUtil.format(m.receivedAt)}"
            }
        )
    }
}

class SummarizeEmailThreadTool : AgentTool {
    override val name = "summarize_email_thread"
    override val description = "读取邮件会话以便总结。邮箱服务商接入前会如实返回未配置错误。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"thread_id": {"type": "string", "description": "邮件会话 ID"}},
          "required": ["thread_id"]
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.EMAIL

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "读取邮件会话"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        if (!ctx.emailRepository.isConfigured()) return ToolResult.error(EMAIL_NOT_CONFIGURED)
        val threadId = args.reqStr("thread_id")
        val thread = ctx.emailRepository.summarizeThread(threadId)
            ?: return ToolResult.error("未找到邮件会话 $threadId。")
        return ToolResult.ok(
            "会话：${thread.subject}\n" + thread.messages.joinToString("\n---\n") {
                "发件人：${it.from}\n主题：${it.subject}\n${it.snippet}"
            }
        )
    }
}

class CreateEmailReplyDraftTool : AgentTool {
    override val name = "create_email_reply_draft"
    override val description =
        "为邮件生成本地回复草稿，绝不发送邮件。邮箱服务商接入前会如实返回未配置错误。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"message_id": {"type": "string", "description": "要回复的邮件 ID"}},
          "required": ["message_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.EMAIL

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String =
        "为邮件 ${args.str("message_id") ?: "?"} 生成回复草稿（不会发送）"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        if (!ctx.emailRepository.isConfigured()) return ToolResult.error(EMAIL_NOT_CONFIGURED)
        val messageId = args.reqStr("message_id")
        val draft = ctx.emailRepository.createReplyDraft(messageId)
            ?: return ToolResult.error("无法为邮件 $messageId 生成草稿。")
        return ToolResult.ok("已在本地生成草稿（未发送）：\n主题：${draft.subject}\n${draft.body}")
    }
}
