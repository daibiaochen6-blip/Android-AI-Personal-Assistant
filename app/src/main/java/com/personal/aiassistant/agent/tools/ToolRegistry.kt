package com.personal.aiassistant.agent.tools

import android.content.Context
import com.personal.aiassistant.core.network.ToolSpec
import com.personal.aiassistant.core.websearch.WebResearchService
import com.personal.aiassistant.data.CalendarRepository
import com.personal.aiassistant.data.ReminderRepository
import com.personal.aiassistant.data.SettingsRepository
import com.personal.aiassistant.data.WatchRepository
import com.personal.aiassistant.data.email.EmailRepository
import com.personal.aiassistant.domain.ToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Dependencies available to tools at execution time. */
data class ToolContext(
    val appContext: Context,
    val reminderRepository: ReminderRepository,
    val watchRepository: WatchRepository,
    val calendarRepository: CalendarRepository,
    val webResearchService: WebResearchService,
    val emailRepository: EmailRepository,
    val settingsRepository: SettingsRepository
)

enum class ToolCategory(val label: String) {
    REMINDER("提醒"),
    CALENDAR("日历"),
    SEARCH("联网"),
    EMAIL("邮箱"),
    TIME("时间"),
    WATCH("主动关注")
}

interface AgentTool {
    val name: String
    val description: String
    val parameters: JsonObject
    val requiresConfirmation: Boolean
    val category: ToolCategory

    /** Human-readable preview shown in the confirmation card before a write executes. */
    suspend fun preview(args: JsonObject, ctx: ToolContext): String

    /** Executes the tool. Must never report success unless it actually succeeded. */
    suspend fun execute(args: JsonObject, ctx: ToolContext, conversationId: Long?): ToolResult
}

/** Extension point for future third-party/plugin tools. */
interface ToolPlugin {
    val pluginId: String
    val displayName: String
    val version: String
    fun register(registry: ToolRegistry)
}

class ToolRegistry {
    private val tools = LinkedHashMap<String, AgentTool>()
    private val plugins = mutableListOf<ToolPlugin>()

    fun register(tool: AgentTool) {
        tools[tool.name] = tool
    }

    fun registerPlugin(plugin: ToolPlugin) {
        plugins.add(plugin)
        plugin.register(this)
    }

    fun all(): List<AgentTool> = tools.values.toList()

    fun get(name: String): AgentTool? = tools[name]

    fun specs(): List<ToolSpec> = tools.values.map {
        ToolSpec(name = it.name, description = it.description, parameters = it.parameters)
    }

    fun plugins(): List<ToolPlugin> = plugins.toList()
}

private val argsJson = Json { ignoreUnknownKeys = true; isLenient = true }

fun parseArguments(raw: String): JsonObject =
    runCatching { argsJson.parseToJsonElement(raw.ifBlank { "{}" }).jsonObject }
        .getOrElse { JsonObject(emptyMap()) }

fun schema(raw: String): JsonObject =
    runCatching { argsJson.parseToJsonElement(raw).jsonObject }
        .getOrElse { JsonObject(emptyMap()) }
