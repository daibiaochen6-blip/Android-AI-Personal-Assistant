package com.personal.aiassistant.agent.memory

import com.personal.aiassistant.core.network.ApiMessage
import com.personal.aiassistant.core.network.ChatStreamEvent
import com.personal.aiassistant.core.network.OpenAiClient
import com.personal.aiassistant.data.ChatRepository
import com.personal.aiassistant.data.MemoryRepository
import com.personal.aiassistant.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex

/**
 * Summarizes conversations into a Markdown long-term memory document (stored in Room) and
 * periodically refreshes it. The resulting memory is injected into every chat's system prompt,
 * giving the assistant ChatGPT-style cross-conversation memory without any server.
 */
class MemoryManager(
    private val chatRepository: ChatRepository,
    private val memoryRepository: MemoryRepository,
    private val settingsRepository: SettingsRepository,
    private val openAiClient: OpenAiClient
) {
    private val mutex = Mutex()

    /**
     * Runs a summarization if the conversation has grown enough since the last summary.
     * Returns true when memory was updated. Failures (offline, bad key) are silent and do not
     * touch existing memories.
     */
    suspend fun maybeSummarize(conversationId: Long, force: Boolean = false): Boolean {
        if (!mutex.tryLock()) return false
        try {
            val settings = settingsRepository.settings.first()
            val apiKey = settingsRepository.apiKey()
            if (apiKey.isBlank()) return false

            val allMessages = chatRepository.getAllMessages(conversationId)
            val count = allMessages.size
            val lastCount = settingsRepository.summaryCount(conversationId)
            if (!force && (count < 4 || count - lastCount < 6)) return false

            val transcript = allMessages
                .filter { (it.role == "user" || it.role == "assistant") && it.status == "complete" && it.content.isNotBlank() }
                .takeLast(40)
                .joinToString("\n") { message ->
                    val speaker = if (message.role == "user") "用户" else "助理"
                    "$speaker：${message.content.take(600)}"
                }
            if (transcript.isBlank()) return false

            val existing = memoryRepository.getPromptBlock().ifBlank { "（暂无）" }
            val systemPrompt =
                "你是记忆整理助手。请根据已有长期记忆和新的对话，更新一份简洁的 Markdown 长期记忆。\n" +
                    "规则：\n" +
                    "1. 只保留关于用户且长期有用的信息：称呼、身份、偏好、习惯、重要人物、长期事项、明确要求记住的内容。\n" +
                    "2. 合并重复、修正过时信息，不要编造，不要记录临时闲聊和工具调用细节。\n" +
                    "3. 输出纯 Markdown，使用二级标题（如 ## 用户画像、## 偏好与习惯、## 重要事实与事项），条目简短。\n" +
                    "4. 不要输出任何解释文字或代码块围栏。\n" +
                    "5. 如果没有新增有用信息，返回整理后的已有记忆即可。"
            val userPrompt =
                "用户称呼：${settings.userTitle}\n\n" +
                    "已有长期记忆：\n$existing\n\n" +
                    "新的对话记录：\n$transcript\n\n" +
                    "请输出更新后的完整长期记忆 Markdown。"

            val result = StringBuilder()
            var failure: String? = null
            openAiClient.streamChat(
                baseUrl = settings.baseUrl,
                apiKey = apiKey,
                model = settings.model,
                messages = listOf(
                    ApiMessage(role = "system", content = systemPrompt),
                    ApiMessage(role = "user", content = userPrompt)
                ),
                tools = emptyList()
            ).collect { event ->
                when (event) {
                    is ChatStreamEvent.TextDelta -> result.append(event.text)
                    is ChatStreamEvent.Completed -> {
                        if (result.isEmpty() && event.content.isNotBlank()) result.append(event.content)
                    }
                    is ChatStreamEvent.Failed -> failure = event.message
                    else -> Unit
                }
            }
            if (failure != null) return false

            val markdown = result.toString()
                .trim()
                .lines()
                .filterNot { it.trim().startsWith("```") }
                .joinToString("\n")
                .trim()
            if (markdown.isBlank()) return false

            memoryRepository.upsertConversationSummary(conversationId, markdown)
            settingsRepository.setSummaryCount(conversationId, count)
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        } finally {
            mutex.unlock()
        }
    }
}
