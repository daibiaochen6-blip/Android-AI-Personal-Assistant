package com.personal.aiassistant.agent.tools

import com.personal.aiassistant.domain.ToolResult
import kotlinx.serialization.json.JsonObject

private const val EMAIL_NOT_CONFIGURED =
    "Email is not connected yet. The inbox supports pluggable providers (Gmail API / IMAP are planned); " +
        "no mailbox is linked in this build, so no emails were read. Tell the user to check the Inbox tab."

class ListUnreadEmailsTool : AgentTool {
    override val name = "list_unread_emails"
    override val description = "List unread emails from the user's connected mailbox. Returns a not-configured error until an email provider is added."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"limit": {"type": "integer", "description": "Maximum number of unread emails (default 10)"}},
          "required": []
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.EMAIL

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "Read unread emails"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        if (!ctx.emailRepository.isConfigured()) return ToolResult.error(EMAIL_NOT_CONFIGURED)
        val limit = (args.long("limit")?.toInt() ?: 10).coerceIn(1, 30)
        val mails = ctx.emailRepository.listUnread(limit)
        if (mails.isEmpty()) return ToolResult.ok("No unread emails.")
        return ToolResult.ok(
            mails.joinToString("\n") { m ->
                "#${m.id} From: ${m.from} | Subject: ${m.subject} | ${TimeUtil.format(m.receivedAt)}\n${m.snippet}"
            }
        )
    }
}

class SearchEmailsTool : AgentTool {
    override val name = "search_emails"
    override val description = "Search emails in the user's connected mailbox. Returns a not-configured error until an email provider is added."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "query": {"type": "string"},
            "limit": {"type": "integer", "description": "Default 10"}
          },
          "required": ["query"]
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.EMAIL

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "Search emails"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        if (!ctx.emailRepository.isConfigured()) return ToolResult.error(EMAIL_NOT_CONFIGURED)
        val query = args.reqStr("query")
        val limit = (args.long("limit")?.toInt() ?: 10).coerceIn(1, 30)
        val mails = ctx.emailRepository.search(query, limit)
        if (mails.isEmpty()) return ToolResult.ok("No emails matched \"$query\".")
        return ToolResult.ok(
            mails.joinToString("\n") { m ->
                "#${m.id} From: ${m.from} | Subject: ${m.subject} | ${TimeUtil.format(m.receivedAt)}"
            }
        )
    }
}

class SummarizeEmailThreadTool : AgentTool {
    override val name = "summarize_email_thread"
    override val description = "Fetch an email thread so it can be summarized. Returns a not-configured error until an email provider is added."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"thread_id": {"type": "string"}},
          "required": ["thread_id"]
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.EMAIL

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "Read email thread"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        if (!ctx.emailRepository.isConfigured()) return ToolResult.error(EMAIL_NOT_CONFIGURED)
        val threadId = args.reqStr("thread_id")
        val thread = ctx.emailRepository.summarizeThread(threadId)
            ?: return ToolResult.error("Email thread $threadId was not found.")
        return ToolResult.ok(
            "Thread: ${thread.subject}\n" + thread.messages.joinToString("\n---\n") {
                "From: ${it.from}\nSubject: ${it.subject}\n${it.snippet}"
            }
        )
    }
}

class CreateEmailReplyDraftTool : AgentTool {
    override val name = "create_email_reply_draft"
    override val description =
        "Create a local reply draft for an email. Never sends email. Returns a not-configured error until an email provider is added."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"message_id": {"type": "string"}},
          "required": ["message_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.EMAIL

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String =
        "Create a reply draft (never sent) for email ${args.str("message_id") ?: "?"}"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        if (!ctx.emailRepository.isConfigured()) return ToolResult.error(EMAIL_NOT_CONFIGURED)
        val messageId = args.reqStr("message_id")
        val draft = ctx.emailRepository.createReplyDraft(messageId)
            ?: return ToolResult.error("Could not create a draft for message $messageId.")
        return ToolResult.ok("Draft created locally (not sent):\nSubject: ${draft.subject}\n${draft.body}")
    }
}
