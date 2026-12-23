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
        "Get the user's current local date, time, timezone and epoch milliseconds. Use it before scheduling reminders or calendar events so relative times like 'tomorrow at 9' are correct."
    override val parameters = schema("""{"type":"object","properties":{},"required":[]}""")
    override val requiresConfirmation = false
    override val category = ToolCategory.TIME

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "Read current time"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        return ToolResult.ok(
            "Local date-time: ${now.withNano(0)} (${now.dayOfWeek})\n" +
                "Timezone: ${zone.id}\nEpoch millis: ${System.currentTimeMillis()}"
        )
    }
}

class CreateReminderTool : AgentTool {
    override val name = "create_reminder"
    override val description =
        "Create a local reminder that triggers an Android notification even when the app is closed. " +
            "Requires user confirmation. Use local ISO-8601 time for time_iso (e.g. 2026-12-24T09:00:00). " +
            "repeat can be NONE, DAILY, WEEKLY or MONTHLY."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "title": {"type": "string", "description": "Short reminder title"},
            "notes": {"type": "string", "description": "Optional details"},
            "time_iso": {"type": "string", "description": "Local ISO-8601 date-time, e.g. 2026-12-24T09:00:00"},
            "epoch_ms": {"type": "integer", "description": "Alternative to time_iso: epoch milliseconds"},
            "repeat": {"type": "string", "enum": ["NONE", "DAILY", "WEEKLY", "MONTHLY"], "description": "Repeat rule, default NONE"}
          },
          "required": ["title", "time_iso"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.REMINDER

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val title = args.str("title") ?: "(untitled)"
        val repeat = args.str("repeat")?.uppercase() ?: ReminderRepeat.NONE
        val time = runCatching { TimeUtil.parseUserTime(args.str("time_iso"), args.long("epoch_ms")) }
            .getOrNull()
        val timeText = time?.let { TimeUtil.format(it) } ?: (args.str("time_iso") ?: "unknown time")
        val notes = args.str("notes")
        return buildString {
            append("Create reminder \"$title\"\nWhen: $timeText")
            if (repeat != ReminderRepeat.NONE) append("\nRepeat: $repeat")
            if (!notes.isNullOrBlank()) append("\nNotes: $notes")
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
            ToolResult.ok(
                "Reminder #${reminder.id} created: \"${reminder.title}\" at ${TimeUtil.format(reminder.nextTriggerAt)}" +
                    " (repeat: ${reminder.repeatRule}). System alarm scheduled."
            )
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Failed to create reminder.")
        }
    }
}

class ListRemindersTool : AgentTool {
    override val name = "list_reminders"
    override val description = "List the user's reminders with their IDs, status and next trigger time."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "include_completed": {"type": "boolean", "description": "Include completed and cancelled reminders"}
          },
          "required": []
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.REMINDER

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "Read reminders"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        val includeCompleted = args.bool("include_completed", false)
        val reminders = ctx.reminderRepository.getAll()
            .filter { includeCompleted || it.status == ReminderStatus.ACTIVE }
        if (reminders.isEmpty()) return ToolResult.ok("No reminders found.")
        return ToolResult.ok(reminders.joinToString("\n") { formatReminder(it) })
    }

    private fun formatReminder(r: ReminderEntity): String {
        val whenText = if (r.status == ReminderStatus.ACTIVE) TimeUtil.format(r.nextTriggerAt)
        else TimeUtil.format(r.triggerAt)
        return "#${r.id} [${r.status}] \"${r.title}\" — $whenText (repeat: ${r.repeatRule})" +
            if (r.notes.isNotBlank()) " Notes: ${r.notes}" else ""
    }
}

class UpdateReminderTool : AgentTool {
    override val name = "update_reminder"
    override val description =
        "Modify or reschedule an existing reminder. Requires user confirmation. Provide only the fields to change."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "reminder_id": {"type": "integer", "description": "ID of the reminder to update"},
            "title": {"type": "string"},
            "notes": {"type": "string"},
            "time_iso": {"type": "string", "description": "New local ISO-8601 date-time"},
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
        val id = args.long("reminder_id") ?: return "Update reminder"
        val existing = ctx.reminderRepository.getById(id)
        val time = runCatching { TimeUtil.parseUserTime(args.str("time_iso"), args.long("epoch_ms")) }
            .getOrNull()
        return buildString {
            append(if (existing != null) "Update reminder #$id \"${existing.title}\"" else "Update reminder #$id")
            args.str("title")?.let { append("\nNew title: $it") }
            args.str("notes")?.let { append("\nNew notes: $it") }
            time?.let { append("\nNew time: ${TimeUtil.format(it)}") }
            args.str("repeat")?.let { append("\nNew repeat: ${it.uppercase()}") }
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
                "Reminder #${updated.id} updated: \"${updated.title}\" at ${TimeUtil.format(updated.nextTriggerAt)}" +
                    " (repeat: ${updated.repeatRule})."
            )
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Failed to update reminder.")
        }
    }
}

class CompleteReminderTool : AgentTool {
    override val name = "complete_reminder"
    override val description = "Mark a reminder as completed and cancel its future alarms. Requires user confirmation."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"reminder_id": {"type": "integer"}},
          "required": ["reminder_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.REMINDER

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val id = args.long("reminder_id")
        val existing = id?.let { ctx.reminderRepository.getById(it) }
        return "Mark reminder #${id ?: "?"} \"${existing?.title ?: ""}\" as completed"
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val id = args.reqLong("reminder_id")
            val existing = ctx.reminderRepository.getById(id)
                ?: return ToolResult.error("Reminder #$id was not found.")
            ctx.reminderRepository.complete(id)
            ToolResult.ok("Reminder #$id \"${existing.title}\" marked as completed.")
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Failed to complete reminder.")
        }
    }
}

class DeleteReminderTool : AgentTool {
    override val name = "delete_reminder"
    override val description = "Delete a reminder and cancel its alarms. Requires user confirmation."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"reminder_id": {"type": "integer"}},
          "required": ["reminder_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.REMINDER

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val id = args.long("reminder_id")
        val existing = id?.let { ctx.reminderRepository.getById(it) }
        return "Delete reminder #${id ?: "?"} \"${existing?.title ?: ""}\""
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val id = args.reqLong("reminder_id")
            val existing = ctx.reminderRepository.getById(id)
                ?: return ToolResult.error("Reminder #$id was not found.")
            ctx.reminderRepository.delete(id)
            ToolResult.ok("Reminder #$id \"${existing.title}\" deleted.")
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Failed to delete reminder.")
        }
    }
}
