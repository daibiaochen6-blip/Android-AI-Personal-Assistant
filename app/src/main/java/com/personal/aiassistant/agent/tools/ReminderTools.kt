package com.personal.aiassistant.agent.tools

import com.personal.aiassistant.core.database.ReminderEntity
import com.personal.aiassistant.domain.ReminderRepeat
import com.personal.aiassistant.domain.ReminderStatus
import com.personal.aiassistant.domain.ToolResult
import kotlinx.serialization.json.JsonObject
import java.time.LocalDateTime
import java.time.ZoneId

class GetCurrentTimeTool : AgentTool {
    override val name = "get_current_time"
    override val description =
        "获取用户当前的本地日期、时间、时区和毫秒时间戳。在创建提醒或日程前调用，确保“明天上午9点”这类相对时间准确。"
    override val parameters = schema("""{"type":"object","properties":{},"required":[]}""")
    override val requiresConfirmation = false
    override val category = ToolCategory.TIME

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "读取当前时间"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        return ToolResult.ok(
            "本地日期时间：${now.withNano(0)}（${now.dayOfWeek}）\n" +
                "时区：${zone.id}\n毫秒时间戳：${System.currentTimeMillis()}"
        )
    }
}

class CreateReminderTool : AgentTool {
    override val name = "create_reminder"
    override val description =
        "创建一个本机提醒，即使应用未打开也会触发系统通知。需要用户确认。time_iso 使用本地 ISO-8601 时间（如 2026-12-24T09:00:00）；repeat 可选 NONE、DAILY、WEEKLY、MONTHLY。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "title": {"type": "string", "description": "提醒标题"},
            "notes": {"type": "string", "description": "可选备注"},
            "time_iso": {"type": "string", "description": "本地 ISO-8601 日期时间，例如 2026-12-24T09:00:00"},
            "epoch_ms": {"type": "integer", "description": "可选：毫秒时间戳，替代 time_iso"},
            "repeat": {"type": "string", "enum": ["NONE", "DAILY", "WEEKLY", "MONTHLY"], "description": "重复规则，默认 NONE"}
          },
          "required": ["title", "time_iso"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.REMINDER

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val title = args.str("title") ?: "（未命名）"
        val repeat = args.str("repeat")?.uppercase() ?: ReminderRepeat.NONE
        val time = runCatching { TimeUtil.parseUserTime(args.str("time_iso"), args.long("epoch_ms")) }
            .getOrNull()
        val timeText = time?.let { TimeUtil.format(it) } ?: (args.str("time_iso") ?: "未知时间")
        val notes = args.str("notes")
        return buildString {
            append("创建提醒“$title”\n时间：$timeText")
            if (repeat != ReminderRepeat.NONE) append("\n重复：$repeat")
            if (!notes.isNullOrBlank()) append("\n备注：$notes")
        }
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val title = args.reqStr("title")
            val time = TimeUtil.parseUserTime(args.str("time_iso"), args.long("epoch_ms"))
            val repeat = args.str("repeat")?.uppercase() ?: ReminderRepeat.NONE
            val reminder = ctx.reminderRepository.create(
                title = title,
                notes = args.optStr("notes"),
                triggerAt = time,
                repeatRule = repeat,
                source = "ai",
                conversationId = conversationId
            )
            val repeatText = if (reminder.repeatRule == ReminderRepeat.NONE) "" else "，之后${when (reminder.repeatRule) {
                ReminderRepeat.DAILY -> "每天"
                ReminderRepeat.WEEKLY -> "每周"
                ReminderRepeat.MONTHLY -> "每月"
                else -> "按规则"
            }}重复"
            ToolResult.ok("好，${TimeUtil.format(reminder.nextTriggerAt)} 我会提醒你“${reminder.title}”$repeatText。")
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "创建提醒失败。")
        }
    }
}

class ListRemindersTool : AgentTool {
    override val name = "list_reminders"
    override val description = "列出用户的提醒，包含编号、状态和下次触发时间。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "include_completed": {"type": "boolean", "description": "是否包含已完成和已取消的提醒"}
          },
          "required": []
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.REMINDER

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "读取提醒列表"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        val includeCompleted = args.bool("include_completed", false)
        val reminders = ctx.reminderRepository.getAll()
            .filter { includeCompleted || it.status == ReminderStatus.ACTIVE }
        if (reminders.isEmpty()) return ToolResult.ok("暂无提醒。")
        return ToolResult.ok(reminders.joinToString("\n") { formatReminder(it) })
    }

    private fun formatReminder(r: ReminderEntity): String {
        val whenText = if (r.status == ReminderStatus.ACTIVE) TimeUtil.format(r.nextTriggerAt)
        else TimeUtil.format(r.triggerAt)
        return "#${r.id} [${r.status}] “${r.title}” — $whenText（重复：${r.repeatRule}）" +
            if (r.notes.isNotBlank()) " 备注：${r.notes}" else ""
    }
}

class UpdateReminderTool : AgentTool {
    override val name = "update_reminder"
    override val description =
        "修改或重新安排已有提醒。需要用户确认。只需提供要修改的字段。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "reminder_id": {"type": "integer", "description": "要修改的提醒编号"},
            "title": {"type": "string"},
            "notes": {"type": "string"},
            "time_iso": {"type": "string", "description": "新的本地 ISO-8601 时间"},
            "epoch_ms": {"type": "integer"},
            "repeat": {"type": "string", "enum": ["NONE", "DAILY", "WEEKLY", "MONTHLY"]}
          },
          "required": ["reminder_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.REMINDER

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val id = args.long("reminder_id") ?: return "修改提醒"
        val existing = ctx.reminderRepository.getById(id)
        val time = runCatching { TimeUtil.parseUserTime(args.str("time_iso"), args.long("epoch_ms")) }
            .getOrNull()
        return buildString {
            append(if (existing != null) "修改提醒 #$id“${existing.title}”" else "修改提醒 #$id")
            args.str("title")?.let { append("\n新标题：$it") }
            args.str("notes")?.let { append("\n新备注：$it") }
            time?.let { append("\n新时间：${TimeUtil.format(it)}") }
            args.str("repeat")?.let { append("\n新重复规则：${it.uppercase()}") }
        }
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val id = args.reqLong("reminder_id")
            val hasTime = args.str("time_iso") != null || args.long("epoch_ms") != null
            val time = if (hasTime) TimeUtil.parseUserTime(args.str("time_iso"), args.long("epoch_ms")) else null
            val updated = ctx.reminderRepository.update(
                id = id,
                title = args.str("title"),
                notes = args.str("notes"),
                triggerAt = time,
                repeatRule = args.str("repeat")?.uppercase()
            )
            ToolResult.ok(
                "已更新提醒 #${updated.id}：“${updated.title}”，时间 ${TimeUtil.format(updated.nextTriggerAt)}" +
                    "（重复：${updated.repeatRule}）。"
            )
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "修改提醒失败。")
        }
    }
}

class CompleteReminderTool : AgentTool {
    override val name = "complete_reminder"
    override val description = "把提醒标记为已完成并取消后续闹钟。需要用户确认。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"reminder_id": {"type": "integer", "description": "提醒编号"}},
          "required": ["reminder_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.REMINDER

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val id = args.long("reminder_id")
        val existing = id?.let { ctx.reminderRepository.getById(it) }
        return "将提醒 #${id ?: "?"}“${existing?.title ?: ""}”标记为已完成"
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val id = args.reqLong("reminder_id")
            val existing = ctx.reminderRepository.getById(id)
                ?: return ToolResult.error("未找到提醒 #$id。")
            ctx.reminderRepository.complete(id)
            ToolResult.ok("提醒 #$id“${existing.title}”已标记为完成。")
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "完成提醒失败。")
        }
    }
}

class DeleteReminderTool : AgentTool {
    override val name = "delete_reminder"
    override val description = "删除提醒并取消它的闹钟。需要用户确认。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"reminder_id": {"type": "integer", "description": "提醒编号"}},
          "required": ["reminder_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.REMINDER

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val id = args.long("reminder_id")
        val existing = id?.let { ctx.reminderRepository.getById(it) }
        return "删除提醒 #${id ?: "?"}“${existing?.title ?: ""}”"
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val id = args.reqLong("reminder_id")
            val existing = ctx.reminderRepository.getById(id)
                ?: return ToolResult.error("未找到提醒 #$id。")
            ctx.reminderRepository.delete(id)
            ToolResult.ok("提醒 #$id“${existing.title}”已删除。")
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "删除提醒失败。")
        }
    }
}
