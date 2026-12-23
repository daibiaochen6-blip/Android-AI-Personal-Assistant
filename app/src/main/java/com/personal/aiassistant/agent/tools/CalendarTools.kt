package com.personal.aiassistant.agent.tools

import com.personal.aiassistant.data.CalendarPermissionException
import com.personal.aiassistant.data.CalendarRepository
import com.personal.aiassistant.domain.CalendarEvent
import com.personal.aiassistant.domain.ToolResult
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.ZoneId

private fun formatEvent(event: CalendarEvent): String {
    val start = TimeUtil.iso(event.startMillis)
    val end = TimeUtil.iso(event.endMillis)
    return buildString {
        append("#${event.id}“${event.title}” — $start → $end")
        if (event.allDay) append("（全天）")
        if (event.location.isNotBlank()) append(" @ ${event.location}")
        if (event.description.isNotBlank()) append(" | ${event.description.take(120)}")
    }
}

private fun permissionError(e: CalendarPermissionException) = ToolResult.error(e.message.orEmpty())

class ListCalendarEventsTool : AgentTool {
    override val name = "list_calendar_events"
    override val description =
        "读取用户设备日历中今天、明天、本周或指定日期的日程。需要 Android 日历读取权限。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "range": {"type": "string", "enum": ["today", "tomorrow", "week", "date"], "description": "查询范围，默认 today"},
            "date": {"type": "string", "description": "YYYY-MM-DD，range 为 date 时必填"}
          },
          "required": []
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.CALENDAR

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "读取日历日程"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val range = (args.str("range") ?: "today").lowercase()
            val (start, end, label) = when (range) {
                "tomorrow" -> {
                    val d = today.plusDays(1)
                    Triple(
                        CalendarRepository.startOfDayMillis(d),
                        CalendarRepository.endOfDayMillis(d),
                        "明天（$d）"
                    )
                }
                "week" -> Triple(
                    CalendarRepository.startOfDayMillis(today),
                    CalendarRepository.endOfDayMillis(today.plusDays(6)),
                    "未来 7 天（${today} 至 ${today.plusDays(6)}）"
                )
                "date" -> {
                    val d = TimeUtil.parseDate(args.str("date"))
                    Triple(
                        CalendarRepository.startOfDayMillis(d),
                        CalendarRepository.endOfDayMillis(d),
                        d.toString()
                    )
                }
                else -> Triple(
                    CalendarRepository.startOfDayMillis(today),
                    CalendarRepository.endOfDayMillis(today),
                    "今天（$today）"
                )
            }
            val events = ctx.calendarRepository.queryEvents(start, end)
            if (events.isEmpty()) {
                ToolResult.ok("$label：没有日程。")
            } else {
                ToolResult.ok("$label：\n" + events.joinToString("\n") { formatEvent(it) })
            }
        } catch (e: CalendarPermissionException) {
            permissionError(e)
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "读取日历失败。")
        }
    }
}

class CheckCalendarConflictsTool : AgentTool {
    override val name = "check_calendar_conflicts"
    override val description = "检查某个时间段是否与已有日程冲突。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "start_iso": {"type": "string", "description": "本地 ISO-8601 开始时间，如 2026-12-24T14:00:00"},
            "end_iso": {"type": "string", "description": "本地 ISO-8601 结束时间"},
            "exclude_event_id": {"type": "integer", "description": "可选：忽略的日程编号"}
          },
          "required": ["start_iso", "end_iso"]
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.CALENDAR

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "检查日程冲突"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val start = TimeUtil.parseUserTime(args.reqStr("start_iso"), null)
            val end = TimeUtil.parseUserTime(args.reqStr("end_iso"), null)
            if (end <= start) return ToolResult.error("结束时间必须晚于开始时间。")
            val conflicts = ctx.calendarRepository.findConflicts(start, end, args.long("exclude_event_id"))
            if (conflicts.isEmpty()) {
                ToolResult.ok("${TimeUtil.format(start)} 到 ${TimeUtil.format(end)} 之间没有冲突。")
            } else {
                ToolResult.ok(
                    "发现 ${conflicts.size} 个冲突：\n" +
                        conflicts.joinToString("\n") { formatEvent(it) }
                )
            }
        } catch (e: CalendarPermissionException) {
            permissionError(e)
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "检查日程冲突失败。")
        }
    }
}

class CreateCalendarEventTool : AgentTool {
    override val name = "create_calendar_event"
    override val description =
        "在设备日历中创建日程。需要用户确认。start_iso/end_iso 使用本地 ISO-8601 时间（如 2026-12-24T14:00:00）。默认写入主日历，可通过 calendar_id 指定。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "title": {"type": "string", "description": "日程标题"},
            "start_iso": {"type": "string", "description": "本地 ISO-8601 开始时间"},
            "end_iso": {"type": "string", "description": "本地 ISO-8601 结束时间"},
            "location": {"type": "string", "description": "地点"},
            "description": {"type": "string", "description": "备注"},
            "calendar_id": {"type": "integer", "description": "可选：目标日历 ID"}
          },
          "required": ["title", "start_iso", "end_iso"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.CALENDAR

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val title = args.str("title") ?: "（未命名）"
        val start = runCatching { TimeUtil.parseUserTime(args.str("start_iso"), null) }.getOrNull()
        val end = runCatching { TimeUtil.parseUserTime(args.str("end_iso"), null) }.getOrNull()
        val lines = buildString {
            append("创建日程“$title”\n")
            append("开始：${start?.let { TimeUtil.format(it) } ?: args.str("start_iso") ?: "?"}\n")
            append("结束：${end?.let { TimeUtil.format(it) } ?: args.str("end_iso") ?: "?"}")
            args.str("location")?.let { append("\n地点：$it") }
            args.str("description")?.let { append("\n备注：$it") }
        }
        if (start != null && end != null && end > start && ctx.calendarRepository.hasReadPermission()) {
            val conflicts = runCatching { ctx.calendarRepository.findConflicts(start, end) }
                .getOrDefault(emptyList())
            if (conflicts.isNotEmpty()) {
                return "$lines\n\n⚠ 与 ${conflicts.size} 个已有日程冲突：" +
                    conflicts.joinToString("、") { it.title }
            }
        }
        return lines
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val title = args.reqStr("title")
            val start = TimeUtil.parseUserTime(args.reqStr("start_iso"), null)
            val end = TimeUtil.parseUserTime(args.reqStr("end_iso"), null)
            if (end <= start) return ToolResult.error("结束时间必须晚于开始时间。")
            val conflicts = ctx.calendarRepository.findConflicts(start, end)
            val id = ctx.calendarRepository.createEvent(
                title = title,
                startMillis = start,
                endMillis = end,
                location = args.optStr("location"),
                description = args.optStr("description"),
                calendarId = args.long("calendar_id")
            )
            val conflictNote = if (conflicts.isNotEmpty()) {
                " 注意：与 ${conflicts.size} 个已有日程重叠：${conflicts.joinToString("、") { it.title }}。"
            } else ""
            ToolResult.ok("已创建日程 #$id“$title”，开始时间 ${TimeUtil.format(start)}。$conflictNote")
        } catch (e: CalendarPermissionException) {
            permissionError(e)
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "创建日程失败。")
        }
    }
}

class UpdateCalendarEventTool : AgentTool {
    override val name = "update_calendar_event"
    override val description =
        "修改已有日程的标题、时间、地点或备注。需要用户确认。如果只提供 start_iso，会保留原时长。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "event_id": {"type": "integer", "description": "日程编号"},
            "title": {"type": "string"},
            "start_iso": {"type": "string"},
            "end_iso": {"type": "string"},
            "location": {"type": "string"},
            "description": {"type": "string"}
          },
          "required": ["event_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.CALENDAR

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val id = args.long("event_id") ?: return "修改日程"
        val existing = runCatching { ctx.calendarRepository.getEventById(id) }.getOrNull()
        return buildString {
            append("修改日程 #$id")
            existing?.let { append("“${it.title}”") }
            args.str("title")?.let { append("\n新标题：$it") }
            runCatching { TimeUtil.parseUserTime(args.str("start_iso"), null) }.getOrNull()
                ?.let { append("\n新开始时间：${TimeUtil.format(it)}") }
            runCatching { TimeUtil.parseUserTime(args.str("end_iso"), null) }.getOrNull()
                ?.let { append("\n新结束时间：${TimeUtil.format(it)}") }
            args.str("location")?.let { append("\n新地点：$it") }
            args.str("description")?.let { append("\n新备注：$it") }
        }
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val id = args.reqLong("event_id")
            val existing = ctx.calendarRepository.getEventById(id)
                ?: return ToolResult.error("未找到日程 #$id 或无权访问。")
            val newStart = args.str("start_iso")?.let { TimeUtil.parseUserTime(it, null) }
            val explicitEnd = args.str("end_iso")?.let { TimeUtil.parseUserTime(it, null) }
            val newEnd = explicitEnd ?: newStart?.let { start ->
                start + (existing.endMillis - existing.startMillis).coerceAtLeast(60_000L)
            }
            if (newStart != null && newEnd != null && newEnd <= newStart) {
                return ToolResult.error("日程结束时间必须晚于开始时间。")
            }
            val updated = ctx.calendarRepository.updateEvent(
                eventId = id,
                title = args.str("title"),
                startMillis = newStart,
                endMillis = newEnd,
                location = args.str("location"),
                description = args.str("description")
            )
            if (!updated) ToolResult.error("日程 #$id 没有发生任何修改。")
            else ToolResult.ok("已更新日程 #$id${args.str("title")?.let { " → “$it”" } ?: ""}。")
        } catch (e: CalendarPermissionException) {
            permissionError(e)
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "修改日程失败。")
        }
    }
}

class DeleteCalendarEventTool : AgentTool {
    override val name = "delete_calendar_event"
    override val description = "按编号删除日历日程。需要用户确认。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"event_id": {"type": "integer", "description": "日程编号"}},
          "required": ["event_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.CALENDAR

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val id = args.long("event_id")
        val existing = id?.let { runCatching { ctx.calendarRepository.getEventById(it) }.getOrNull() }
        return "删除日程 #${id ?: "?"}“${existing?.title ?: ""}”"
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val id = args.reqLong("event_id")
            val existing = ctx.calendarRepository.getEventById(id)
                ?: return ToolResult.error("未找到日程 #$id。")
            val deleted = ctx.calendarRepository.deleteEvent(id)
            if (deleted) ToolResult.ok("已删除日程 #$id“${existing.title}”。")
            else ToolResult.error("系统日历没有删除日程 #$id。")
        } catch (e: CalendarPermissionException) {
            permissionError(e)
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "删除日程失败。")
        }
    }
}
