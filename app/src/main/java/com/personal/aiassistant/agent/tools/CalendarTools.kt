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
        append("#${event.id} \"${event.title}\" — $start → $end")
        if (event.allDay) append(" (all day)")
        if (event.location.isNotBlank()) append(" @ ${event.location}")
        if (event.description.isNotBlank()) append(" | ${event.description.take(120)}")
    }
}

private fun permissionError(e: CalendarPermissionException) = ToolResult.error(e.message.orEmpty())

class ListCalendarEventsTool : AgentTool {
    override val name = "list_calendar_events"
    override val description =
        "Read the user's device calendar events for today, tomorrow, this week, or a specific date. " +
            "Requires Android calendar read permission."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "range": {"type": "string", "enum": ["today", "tomorrow", "week", "date"], "description": "Which range to query (default today)"},
            "date": {"type": "string", "description": "YYYY-MM-DD, required when range is date"}
          },
          "required": []
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.CALENDAR

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "Read calendar events"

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
                        "Tomorrow (${d})"
                    )
                }
                "week" -> Triple(
                    CalendarRepository.startOfDayMillis(today),
                    CalendarRepository.endOfDayMillis(today.plusDays(6)),
                    "Next 7 days (${today} to ${today.plusDays(6)})"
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
                    "Today (${today})"
                )
            }
            val events = ctx.calendarRepository.queryEvents(start, end)
            if (events.isEmpty()) {
                ToolResult.ok("$label: no events.")
            } else {
                ToolResult.ok("$label:\n" + events.joinToString("\n") { formatEvent(it) })
            }
        } catch (e: CalendarPermissionException) {
            permissionError(e)
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Failed to read calendar events.")
        }
    }
}

class CheckCalendarConflictsTool : AgentTool {
    override val name = "check_calendar_conflicts"
    override val description = "Check whether a proposed time range overlaps any existing calendar events."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "start_iso": {"type": "string", "description": "Local ISO-8601 start, e.g. 2026-12-24T14:00:00"},
            "end_iso": {"type": "string", "description": "Local ISO-8601 end"},
            "exclude_event_id": {"type": "integer", "description": "Optional event ID to ignore"}
          },
          "required": ["start_iso", "end_iso"]
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.CALENDAR

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "Check calendar conflicts"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val start = TimeUtil.parseUserTime(args.reqStr("start_iso"), null)
            val end = TimeUtil.parseUserTime(args.reqStr("end_iso"), null)
            if (end <= start) return ToolResult.error("end_iso must be after start_iso.")
            val conflicts = ctx.calendarRepository.findConflicts(start, end, args.long("exclude_event_id"))
            if (conflicts.isEmpty()) {
                ToolResult.ok("No conflicts between ${TimeUtil.format(start)} and ${TimeUtil.format(end)}.")
            } else {
                ToolResult.ok(
                    "Found ${conflicts.size} conflict(s):\n" +
                        conflicts.joinToString("\n") { formatEvent(it) }
                )
            }
        } catch (e: CalendarPermissionException) {
            permissionError(e)
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Failed to check conflicts.")
        }
    }
}

class CreateCalendarEventTool : AgentTool {
    override val name = "create_calendar_event"
    override val description =
        "Create an event in the device calendar. Requires user confirmation. Use local ISO-8601 " +
            "start_iso/end_iso such as 2026-12-24T14:00:00. The event is written to the primary writable calendar unless calendar_id is given."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "title": {"type": "string"},
            "start_iso": {"type": "string", "description": "Local ISO-8601 start date-time"},
            "end_iso": {"type": "string", "description": "Local ISO-8601 end date-time"},
            "location": {"type": "string"},
            "description": {"type": "string"},
            "calendar_id": {"type": "integer", "description": "Optional target calendar ID"}
          },
          "required": ["title", "start_iso", "end_iso"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.CALENDAR

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val title = args.str("title") ?: "(untitled)"
        val start = runCatching { TimeUtil.parseUserTime(args.str("start_iso"), null) }.getOrNull()
        val end = runCatching { TimeUtil.parseUserTime(args.str("end_iso"), null) }.getOrNull()
        val lines = buildString {
            append("Create calendar event \"$title\"\n")
            append("Start: ${start?.let { TimeUtil.format(it) } ?: args.str("start_iso") ?: "?"}\n")
            append("End: ${end?.let { TimeUtil.format(it) } ?: args.str("end_iso") ?: "?"}")
            args.str("location")?.let { append("\nLocation: $it") }
            args.str("description")?.let { append("\nDescription: $it") }
        }
        if (start != null && end != null && end > start && ctx.calendarRepository.hasReadPermission()) {
            val conflicts = runCatching { ctx.calendarRepository.findConflicts(start, end) }
                .getOrDefault(emptyList())
            if (conflicts.isNotEmpty()) {
                return "$lines\n\n⚠ Conflict with ${conflicts.size} existing event(s): " +
                    conflicts.joinToString(", ") { it.title }
            }
        }
        return lines
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val title = args.reqStr("title")
            val start = TimeUtil.parseUserTime(args.reqStr("start_iso"), null)
            val end = TimeUtil.parseUserTime(args.reqStr("end_iso"), null)
            if (end <= start) return ToolResult.error("end_iso must be after start_iso.")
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
                " Note: overlaps ${conflicts.size} existing event(s): ${conflicts.joinToString(", ") { it.title }}."
            } else ""
            ToolResult.ok("Calendar event #$id \"$title\" created for ${TimeUtil.format(start)}.$conflictNote")
        } catch (e: CalendarPermissionException) {
            permissionError(e)
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Failed to create calendar event.")
        }
    }
}

class UpdateCalendarEventTool : AgentTool {
    override val name = "update_calendar_event"
    override val description =
        "Update an existing calendar event (title, time, location, description). Requires user confirmation. " +
            "If only start_iso is given, the original duration is preserved."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "event_id": {"type": "integer"},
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
        val id = args.long("event_id") ?: return "Update calendar event"
        val existing = runCatching { ctx.calendarRepository.getEventById(id) }.getOrNull()
        return buildString {
            append("Update calendar event #$id")
            existing?.let { append(" \"${it.title}\"") }
            args.str("title")?.let { append("\nNew title: $it") }
            runCatching { TimeUtil.parseUserTime(args.str("start_iso"), null) }.getOrNull()
                ?.let { append("\nNew start: ${TimeUtil.format(it)}") }
            runCatching { TimeUtil.parseUserTime(args.str("end_iso"), null) }.getOrNull()
                ?.let { append("\nNew end: ${TimeUtil.format(it)}") }
            args.str("location")?.let { append("\nNew location: $it") }
            args.str("description")?.let { append("\nNew description: $it") }
        }
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val id = args.reqLong("event_id")
            val existing = ctx.calendarRepository.getEventById(id)
                ?: return ToolResult.error("Calendar event #$id was not found or is not accessible.")
            val newStart = args.str("start_iso")?.let { TimeUtil.parseUserTime(it, null) }
            val explicitEnd = args.str("end_iso")?.let { TimeUtil.parseUserTime(it, null) }
            val newEnd = explicitEnd ?: newStart?.let { start ->
                start + (existing.endMillis - existing.startMillis).coerceAtLeast(60_000L)
            }
            if (newStart != null && newEnd != null && newEnd <= newStart) {
                return ToolResult.error("Event end time must be after the start time.")
            }
            val updated = ctx.calendarRepository.updateEvent(
                eventId = id,
                title = args.str("title"),
                startMillis = newStart,
                endMillis = newEnd,
                location = args.str("location"),
                description = args.str("description")
            )
            if (!updated) ToolResult.error("No changes were applied to event #$id.")
            else ToolResult.ok("Calendar event #$id updated${args.str("title")?.let { " → \"$it\"" } ?: ""}.")
        } catch (e: CalendarPermissionException) {
            permissionError(e)
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Failed to update calendar event.")
        }
    }
}

class DeleteCalendarEventTool : AgentTool {
    override val name = "delete_calendar_event"
    override val description = "Delete a calendar event by ID. Requires user confirmation."
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"event_id": {"type": "integer"}},
          "required": ["event_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.CALENDAR

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val id = args.long("event_id")
        val existing = id?.let { runCatching { ctx.calendarRepository.getEventById(it) }.getOrNull() }
        return "Delete calendar event #${id ?: "?"} \"${existing?.title ?: ""}\""
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val id = args.reqLong("event_id")
            val existing = ctx.calendarRepository.getEventById(id)
                ?: return ToolResult.error("Calendar event #$id was not found.")
            val deleted = ctx.calendarRepository.deleteEvent(id)
            if (deleted) ToolResult.ok("Calendar event #$id \"${existing.title}\" deleted.")
            else ToolResult.error("Calendar provider did not delete event #$id.")
        } catch (e: CalendarPermissionException) {
            permissionError(e)
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Failed to delete calendar event.")
        }
    }
}
