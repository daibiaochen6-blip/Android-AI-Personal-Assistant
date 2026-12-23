package com.personal.aiassistant.domain

/**
 * Presets for major LLM providers that expose an OpenAI-compatible Chat Completions API.
 * Selecting a preset only fills the Base URL and suggested model names; all fields stay editable
 * and the real model list can be fetched from the provider's /models endpoint.
 */
data class LlmProviderPreset(
    val id: String,
    val name: String,
    val baseUrl: String,
    val defaultModel: String,
    val models: List<String>,
    val requiresApiKey: Boolean = true,
    val hint: String = ""
)

object ProviderPresets {
    val all: List<LlmProviderPreset> = listOf(
        LlmProviderPreset(
            id = "openai",
            name = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o-mini",
            models = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "gpt-4.1", "o4-mini"),
            hint = "OpenAI 官方接口（OpenAI 兼容协议）"
        ),
        LlmProviderPreset(
            id = "deepseek",
            name = "DeepSeek",
            baseUrl = "https://api.deepseek.com/v1",
            defaultModel = "deepseek-flash",
            models = listOf("deepseek-flash", "deepseek-v4-pro", "deepseek-chat", "deepseek-reasoner"),
            hint = "模型名必须与服务商返回的完全一致，可点击“获取模型列表”自动识别"
        ),
        LlmProviderPreset(
            id = "qwen",
            name = "通义千问 / 百炼",
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            defaultModel = "qwen-plus",
            models = listOf("qwen-plus", "qwen-max", "qwen-turbo", "qwen-long", "qwen3-max"),
            hint = "阿里云百炼 OpenAI 兼容模式"
        ),
        LlmProviderPreset(
            id = "zhipu",
            name = "智谱 GLM",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            defaultModel = "glm-4-flash",
            models = listOf("glm-4-flash", "glm-4-plus", "glm-4-air", "glm-4-long", "glm-4.5"),
            hint = "智谱开放平台 OpenAI 兼容接口"
        ),
        LlmProviderPreset(
            id = "moonshot",
            name = "Kimi / Moonshot",
            baseUrl = "https://api.moonshot.cn/v1",
            defaultModel = "moonshot-v1-8k",
            models = listOf("moonshot-v1-8k", "moonshot-v1-32k", "moonshot-v1-128k", "kimi-k2-0711-preview"),
            hint = "月之暗面 Kimi 开放平台"
        ),
        LlmProviderPreset(
            id = "siliconflow",
            name = "硅基流动",
            baseUrl = "https://api.siliconflow.cn/v1",
            defaultModel = "deepseek-ai/DeepSeek-V3",
            models = listOf(
                "deepseek-ai/DeepSeek-V3",
                "deepseek-ai/DeepSeek-R1",
                "Qwen/Qwen2.5-72B-Instruct",
                "THUDM/glm-4-9b-chat"
            ),
            hint = "SiliconFlow 聚合推理平台"
        ),
        LlmProviderPreset(
            id = "ark",
            name = "火山方舟 / 豆包",
            baseUrl = "https://ark.cn-beijing.volces.com/api/v3",
            defaultModel = "doubao-seed-1-6-250615",
            models = listOf("doubao-seed-1-6-250615", "doubao-1-5-pro-32k-250115"),
            hint = "火山方舟通常使用接入点 ID（ep-...）或模型名，请以控制台为准"
        ),
        LlmProviderPreset(
            id = "minimax",
            name = "MiniMax",
            baseUrl = "https://api.minimax.chat/v1",
            defaultModel = "MiniMax-Text-01",
            models = listOf("MiniMax-Text-01", "abab6.5s-chat"),
            hint = "MiniMax 开放平台 OpenAI 兼容接口"
        ),
        LlmProviderPreset(
            id = "openrouter",
            name = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            defaultModel = "openai/gpt-4o-mini",
            models = listOf(
                "openai/gpt-4o-mini",
                "anthropic/claude-3.5-sonnet",
                "google/gemini-2.5-flash",
                "deepseek/deepseek-chat"
            ),
            hint = "一个 Key 调用 OpenAI / Anthropic / Google 等多家模型"
        ),
        LlmProviderPreset(
            id = "ollama",
            name = "Ollama（本地）",
            baseUrl = "http://10.0.2.2:11434/v1",
            defaultModel = "llama3.2",
            models = listOf("llama3.2", "qwen2.5", "deepseek-r1"),
            requiresApiKey = false,
            hint = "本地 Ollama：真机请改成电脑局域网 IP；模拟器访问宿主机用 10.0.2.2"
        ),
        LlmProviderPreset(
            id = "custom",
            name = "自定义",
            baseUrl = "",
            defaultModel = "",
            models = emptyList(),
            requiresApiKey = false,
            hint = "任意 OpenAI 兼容接口，手动填写 Base URL 与模型名"
        )
    )

    fun byId(id: String): LlmProviderPreset =
        all.firstOrNull { it.id == id } ?: all.last()

    fun findByBaseUrl(baseUrl: String): LlmProviderPreset? {
        val normalized = baseUrl.trim().trimEnd('/')
        if (normalized.isEmpty()) return null
        return all.firstOrNull { it.baseUrl.isNotBlank() && it.baseUrl.trimEnd('/').equals(normalized, ignoreCase = true) }
    }
}
