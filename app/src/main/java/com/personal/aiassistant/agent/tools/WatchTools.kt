package com.personal.aiassistant.agent.tools

import com.personal.aiassistant.core.database.WatchEntity
import com.personal.aiassistant.domain.ToolResult
import com.personal.aiassistant.domain.WatchStatus
import kotlinx.serialization.json.JsonObject

class CreateWatchTool : AgentTool {
    override val name = "create_watch"
    override val description =
        "开始长期关注某个活动/事件/话题（主动关注任务）。应用会在后台自行等待，到 event_iso 时间即使未打开应用也会主动发通知并介绍活动内容；" +
            "也可以设置 check_interval_minutes 让应用定期联网检查是否有新消息。需要用户确认。event_iso 使用本地 ISO-8601 时间（如 2026-12-24T14:00:00）。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "topic": {"type": "string", "description": "关注主题，例如“周六的 AI 开发者大会”"},
            "event_iso": {"type": "string", "description": "活动开始时间，本地 ISO-8601，例如 2026-12-27T14:00:00"},
            "location": {"type": "string", "description": "活动地点（可选）"},
            "details": {"type": "string", "description": "已知的活动内容、亮点、日程安排等（可选）"},
            "url": {"type": "string", "description": "活动链接（可选）"},
            "instruction": {"type": "string", "description": "到点提醒时希望强调什么（可选）"},
            "check_interval_minutes": {"type": "integer", "description": "定时联网巡检间隔（分钟，15-1440，可选；0 表示不巡检）"}
          },
          "required": ["topic"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.WATCH

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val topic = args.str("topic") ?: "（未命名）"
        val eventAt = runCatching { TimeUtil.parseUserTime(args.str("event_iso"), null) }.getOrNull()
        val interval = args.long("check_interval_minutes")?.toInt() ?: 0
        return buildString {
            append("开始主动关注「$topic」")
            if (eventAt != null) append("\n到点提醒：${TimeUtil.format(eventAt)}")
            val location = args.str("location")
            if (!location.isNullOrBlank()) append("\n地点：$location")
            val details = args.str("details")
            if (!details.isNullOrBlank()) append("\n已知内容：${details.take(120)}")
            if (interval > 0) append("\n每 $interval 分钟联网检查一次更新")
            append("\n应用会在后台自动唤醒并通知你，不需要打开应用；期间会显示一条实况提醒。")
        }
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val topic = args.reqStr("topic")
            val hasEvent = args.str("event_iso") != null
            val eventAt = if (hasEvent) TimeUtil.parseUserTime(args.str("event_iso"), null) else null
            val interval = (args.long("check_interval_minutes")?.toInt() ?: 0).coerceIn(0, 24 * 60)
            val watch = ctx.watchRepository.create(
                topic = topic,
                details = args.optStr("details"),
                eventAt = eventAt,
                location = args.optStr("location"),
                url = args.optStr("url"),
                instruction = args.optStr("instruction"),
                checkIntervalMinutes = if (interval in 1 until 15 && !hasEvent) 15 else interval,
                conversationId = conversationId
            )
            val eventText = watch.eventAt?.let { "，会在 ${TimeUtil.format(it)} 主动提醒你" } ?: ""
            ToolResult.ok("已开始关注「${watch.topic}」$eventText。后台会自动唤醒提醒，不用打开应用。")
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "创建关注任务失败。")
        }
    }
}

class ListWatchesTool : AgentTool {
    override val name = "list_watches"
    override val description = "查看用户当前的主动关注任务（关注的活動/话题、触发时间、检查间隔和状态）。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {
            "include_finished": {"type": "boolean", "description": "是否包含已完成和已取消的关注"}
          },
          "required": []
        }
        """
    )
    override val requiresConfirmation = false
    override val category = ToolCategory.WATCH

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String = "查看主动关注任务"

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        val includeFinished = args.bool("include_finished", false)
        val watches = ctx.watchRepository.getAll()
            .filter { includeFinished || it.status == WatchStatus.ACTIVE }
        if (watches.isEmpty()) return ToolResult.ok("目前没有主动关注任务。")
        return ToolResult.ok(watches.joinToString("\n") { formatWatch(it) })
    }

    private fun formatWatch(w: WatchEntity): String {
        val eventText = w.eventAt?.let { TimeUtil.format(it) } ?: "无固定时间"
        val intervalText = if (w.checkIntervalMinutes > 0) "，每 ${w.checkIntervalMinutes} 分钟巡检" else ""
        val locationText = if (w.location.isNotBlank()) "，地点：${w.location}" else ""
        return "#${w.id} [${w.status}]「${w.topic}」— $eventText$intervalText$locationText"
    }
}

class CancelWatchTool : AgentTool {
    override val name = "cancel_watch"
    override val description = "取消一个主动关注任务，不再到点提醒或巡检。需要用户确认。"
    override val parameters = schema(
        """
        {
          "type": "object",
          "properties": {"watch_id": {"type": "integer", "description": "关注任务编号"}},
          "required": ["watch_id"]
        }
        """
    )
    override val requiresConfirmation = true
    override val category = ToolCategory.WATCH

    override suspend fun preview(args: JsonObject, ctx: ToolContext): String {
        val id = args.long("watch_id")
        val watch = id?.let { ctx.watchRepository.getById(it) }
        return "取消关注 #${id ?: "?"}「${watch?.topic ?: ""}」，不再主动提醒。"
    }

    override suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult {
        return try {
            val id = args.reqLong("watch_id")
            val watch = ctx.watchRepository.getById(id)
                ?: return ToolResult.error("未找到关注任务 #$id。")
            ctx.watchRepository.cancel(id)
            ToolResult.ok("已取消关注「${watch.topic}」。")
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "取消关注失败。")
        }
    }
}
