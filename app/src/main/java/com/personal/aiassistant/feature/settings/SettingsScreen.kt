package com.personal.aiassistant.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.domain.ProviderPresets
import com.personal.aiassistant.domain.SearchProvider
import com.personal.aiassistant.domain.WebSearchMode
import com.personal.aiassistant.ui.components.ConfirmDialog
import com.personal.aiassistant.ui.components.InfoLine
import com.personal.aiassistant.ui.components.PrimaryButton
import com.personal.aiassistant.ui.components.ScreenHeader
import com.personal.aiassistant.ui.components.SecondaryButton
import com.personal.aiassistant.ui.components.SectionLabel
import com.personal.aiassistant.ui.components.SuccessLine
import com.personal.aiassistant.ui.components.UiCard
import com.personal.aiassistant.ui.components.UiChip
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun isIgnoringBattery(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private val ENGINE_OPTIONS = listOf(
    "bing" to "必应",
    "baidu" to "百度",
    "sogou" to "搜狗",
    "duckduckgo" to "DuckDuckGo",
    "brave" to "Brave",
    "startpage" to "Startpage",
    "csdn" to "CSDN",
    "juejin" to "掘金",
    "linuxdo" to "Linux.do",
    "hackernews" to "Hacker News",
    "exa" to "Exa",
    "keenable" to "Keenable"
)

private fun canScheduleExact(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        (context.getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() ?: true)

@Composable
fun SettingsScreen(
    onOpenMemory: () -> Unit = {},
    onOpenTools: () -> Unit = {},
    onOpenInbox: () -> Unit = {},
    vm: SettingsViewModel = viewModel()
) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val uiState by vm.uiState.collectAsStateWithLifecycle()

    var notificationsEnabled by remember { mutableStateOf(NotificationHelper.canPostNotifications(context)) }
    var exactAlarmsAllowed by remember { mutableStateOf(canScheduleExact(context)) }
    var batteryUnrestricted by remember { mutableStateOf(isIgnoringBattery(context)) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        notificationsEnabled = NotificationHelper.canPostNotifications(context)
        vm.sendTestNotification()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationsEnabled = NotificationHelper.canPostNotifications(context)
        exactAlarmsAllowed = canScheduleExact(context)
        batteryUnrestricted = isIgnoringBattery(context)
    }

    var selectedPresetId by remember { mutableStateOf("custom") }
    var baseUrl by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var systemPrompt by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var fieldsInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(settings) {
        if (!fieldsInitialized) {
            baseUrl = settings.baseUrl
            model = settings.model
            systemPrompt = settings.systemPrompt
            selectedPresetId = ProviderPresets.findByBaseUrl(settings.baseUrl)?.id ?: "custom"
            fieldsInitialized = true
        }
    }

    var searchProvider by remember { mutableStateOf(SearchProvider.BRAVE) }
    var searchBaseUrl by remember { mutableStateOf("") }
    var searchKeyInput by remember { mutableStateOf("") }
    var webSearchMode by remember { mutableStateOf(WebSearchMode.BUILTIN) }
    var owsBaseUrl by remember { mutableStateOf("") }
    var owsEngines by remember { mutableStateOf(setOf<String>()) }
    var searchInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(settings) {
        if (!searchInitialized) {
            searchProvider = settings.searchProvider
            searchBaseUrl = settings.searchBaseUrl
            webSearchMode = settings.webSearchMode
            owsBaseUrl = settings.openWebSearchBaseUrl
            owsEngines = settings.openWebSearchEngines.toSet()
            searchInitialized = true
        }
    }

    var showClearHistory by remember { mutableStateOf(false) }
    var showClearTasks by remember { mutableStateOf(false) }

    val preset = ProviderPresets.byId(selectedPresetId)
    val suggestedModels = (preset.models + uiState.fetchedModels).distinct()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "header") {
            ScreenHeader(
                title = "我的",
                subtitle = "提醒可靠性、模型与本地数据",
                icon = Icons.Rounded.Person
            )
        }

        uiState.message?.let { message ->
            item(key = "message") {
                UiCard(
                    color = MiuixTheme.colorScheme.tertiaryContainer,
                    contentPadding = 12.dp,
                    onClick = { vm.consumeMessage() }
                ) {
                    Text(
                        text = message,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        // ---------- 提醒可靠性 ----------
        item(key = "reliability_header") { SectionLabel("提醒可靠性（划掉后台也要能收到提醒）") }
        item(key = "reliability_card") {
            UiCard(modifier = Modifier.fillMaxWidth()) {
                InfoLine(
                    label = "通知权限",
                    value = if (notificationsEnabled) "已开启" else "未开启",
                    valueColor = if (notificationsEnabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackgroundVariant
                )
                if (!notificationsEnabled) {
                    SecondaryButton(
                        text = "开启通知权限",
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                InfoLine(
                    label = "精确闹钟",
                    value = if (exactAlarmsAllowed) "已允许" else "未允许",
                    valueColor = if (exactAlarmsAllowed) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackgroundVariant
                )
                if (!exactAlarmsAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SecondaryButton(
                        text = "允许精确闹钟",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                InfoLine(
                    label = "电池优化",
                    value = if (batteryUnrestricted) "无限制" else "可能限制后台",
                    valueColor = if (batteryUnrestricted) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackgroundVariant
                )
                if (!batteryUnrestricted) {
                    SecondaryButton(
                        text = "设为无限制（忽略电池优化）",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }.onFailure {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "后台守护",
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            "常驻保活，划掉最近任务后也尽量准时提醒",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = settings.guardEnabled,
                        onCheckedChange = { vm.setGuardEnabled(it) }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(
                        text = "发送测试通知",
                        onClick = { vm.sendTestNotification() },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        text = "自启动 / 应用详情",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "如果划掉后台后收不到提醒：点“自启动 / 应用详情”，在省电策略里选择“无限制”并允许自启动；" +
                        "在多任务界面把 Pulse 下拉锁定。不同品牌（小米/OPPO/vivo/华为）叫法略有不同。",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }

        // ---------- AI 模型 ----------
        item(key = "api_header") { SectionLabel("AI 模型（自带 Key）") }
        item(key = "api_card") {
            UiCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "选择服务商",
                        style = MiuixTheme.textStyles.title4,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProviderPresets.all.forEach { item ->
                            UiChip(
                                text = item.name,
                                selected = selectedPresetId == item.id,
                                onClick = {
                                    selectedPresetId = item.id
                                    if (item.baseUrl.isNotBlank()) baseUrl = item.baseUrl
                                    if (item.defaultModel.isNotBlank()) model = item.defaultModel
                                }
                            )
                        }
                    }
                    if (preset.hint.isNotBlank()) {
                        Text(
                            preset.hint,
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    TextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = "Base URL",
                        useLabelAsPlaceholder = true,
                        singleLine = true
                    )
                    TextField(
                        value = model,
                        onValueChange = { model = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = "模型名称（必须与服务商完全一致）",
                        useLabelAsPlaceholder = true,
                        singleLine = true
                    )
                    if (suggestedModels.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            suggestedModels.forEach { candidate ->
                                UiChip(
                                    text = candidate,
                                    selected = model.trim() == candidate,
                                    onClick = { model = candidate }
                                )
                            }
                        }
                    }
                    SecondaryButton(
                        text = if (uiState.fetchingModels) "正在获取模型列表…" else "获取模型列表（/models）",
                        onClick = { vm.fetchModels(baseUrl, apiKeyInput) },
                        enabled = !uiState.fetchingModels && baseUrl.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (uiState.modelMessage.isNotBlank()) {
                        SuccessLine(text = uiState.modelMessage, success = uiState.modelSuccess)
                    }
                    TextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = when {
                            settings.hasApiKey -> "API Key（已保存 ${settings.maskedApiKey}，留空不修改）"
                            preset.requiresApiKey -> "API Key（加密保存）"
                            else -> "API Key（本地服务可留空）"
                        },
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    TextField(
                        value = systemPrompt,
                        onValueChange = { systemPrompt = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = "人格 / 系统提示词",
                        minLines = 4,
                        maxLines = 8
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(
                            text = "保存",
                            onClick = {
                                vm.saveApiSettings(baseUrl, model, systemPrompt, apiKeyInput)
                                apiKeyInput = ""
                            },
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryButton(
                            text = if (uiState.testing) "测试中…" else "测试连接",
                            onClick = { vm.testConnection(baseUrl, apiKeyInput) },
                            enabled = !uiState.testing,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    uiState.testSuccess?.let { success ->
                        SuccessLine(text = uiState.testMessage, success = success)
                    }
                    if (settings.hasApiKey) {
                        SecondaryButton(
                            text = "移除已保存的密钥",
                            onClick = { vm.clearApiKey() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        "密钥使用 Android Keystore（AES-GCM）加密，仅保存在本机，不会写入日志。",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }

        // ---------- 记忆 ----------
        item(key = "memory_header") { SectionLabel("记忆与称呼") }
        item(key = "memory_card") {
            UiCard(modifier = Modifier.fillMaxWidth()) {
                InfoLine("你的称呼", settings.userTitle)
                InfoLine("长期记忆", "Markdown，每次聊天自动读取")
                Spacer(Modifier.height(6.dp))
                SecondaryButton(
                    text = "管理记忆与称呼",
                    onClick = onOpenMemory,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // ---------- 联网搜索 ----------
        item(key = "search_header") { SectionLabel("联网搜索（开箱即用）") }
        item(key = "search_card") {
            UiCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "搜索后端",
                        style = MiuixTheme.textStyles.title4,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WebSearchMode.entries.forEach { mode ->
                            UiChip(
                                text = mode.label,
                                selected = webSearchMode == mode,
                                onClick = { webSearchMode = mode }
                            )
                        }
                    }
                    when (webSearchMode) {
                        WebSearchMode.BUILTIN -> Text(
                            "无需 Key、无需电脑，打开就能用：搜索走必应 RSS（必要时自动回退 DuckDuckGo HTML），" +
                                "网页读取用手机直连并提取正文。免费且不经过任何自建服务，但属于公开页面而非官方 API，" +
                                "可能被反爬或限流；必应 RSS 结果按其条款仅适合个人非商业使用。",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        WebSearchMode.DEEPSEEK -> {
                            val deepSeekReady = settings.baseUrl.lowercase().contains("deepseek.com") && settings.hasApiKey
                            Text(
                                if (deepSeekReady) {
                                    "已检测到 DeepSeek 官方接口和 API Key：直接复用“模型服务”里的 Key，无需单独申请。" +
                                        "搜索和网页读取由 DeepSeek 服务端完成（自研搜索引擎，中文效果更好，支持 site:、after: 等语法）。" +
                                        "独立接口按成功请求计费，约 ¥0.005/次（1000 次约 ¥5），失败或搜索无结果不计费。"
                                } else {
                                    "DeepSeek 搜索复用 DeepSeek 官方接口和 Key：请先到“模型服务”把服务商设为 DeepSeek" +
                                        "（Base URL 为 https://api.deepseek.com/v1）并填写 DeepSeek API Key。" +
                                        "如果你用的是其他模型服务商，请选择“内置免 Key”。"
                                },
                                style = MiuixTheme.textStyles.footnote2,
                                color = if (deepSeekReady) {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceSecondary
                                }
                            )
                        }
                        WebSearchMode.AUTO -> Text(
                            "自动回退：如果“模型服务”是 DeepSeek 官方接口并已填 Key，优先用 DeepSeek 搜索（按成功请求约 ¥0.005/次）；" +
                                "否则使用内置免 Key（必应 RSS + 网页直读）；已配置下面的直连 API 时作为最后兜底。",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        WebSearchMode.OPEN_WEBSEARCH -> {
                            TextField(
                                value = owsBaseUrl,
                                onValueChange = { owsBaseUrl = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = "Open-WebSearch 地址（默认 http://127.0.0.1:3210）",
                                useLabelAsPlaceholder = true,
                                singleLine = true
                            )
                            Text(
                                "搜索引擎（可多选；不选则用 Daemon 默认引擎）",
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ENGINE_OPTIONS.forEach { (engineId, label) ->
                                    UiChip(
                                        text = label,
                                        selected = engineId in owsEngines,
                                        onClick = {
                                            owsEngines = if (engineId in owsEngines) {
                                                owsEngines - engineId
                                            } else {
                                                owsEngines + engineId
                                            }
                                        }
                                    )
                                }
                            }
                            Text(
                                "Open-WebSearch 需要你自己在电脑/NAS 或 Termux 运行 Local Daemon，不推荐普通用户使用。" +
                                    "它不需要搜索 API Key，但依赖第三方公开搜索页面，可能遇到验证码、反爬或频率限制，不是无限量官方 API。" +
                                    "Daemon 没有鉴权，请只在可信局域网或 VPN 内使用。Docker 镜像默认启动的是 3000 端口 MCP，" +
                                    "需要把启动命令覆盖为 node build/index.js serve --host 0.0.0.0 --port 3210；" +
                                    "同机 Termux 或 adb reverse 用默认地址即可。",
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        WebSearchMode.DIRECT -> Unit
                    }
                    if (webSearchMode == WebSearchMode.DIRECT || webSearchMode == WebSearchMode.AUTO) {
                        Text(
                            if (webSearchMode == WebSearchMode.AUTO) "备用直连 API（可选，需自己的搜索 Key）" else "直连搜索 API",
                            style = MiuixTheme.textStyles.title4,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchProvider.entries.forEach { provider ->
                                UiChip(
                                    text = provider.label,
                                    selected = searchProvider == provider,
                                    onClick = { searchProvider = provider }
                                )
                            }
                        }
                        if (searchProvider == SearchProvider.CUSTOM) {
                            TextField(
                                value = searchBaseUrl,
                                onValueChange = { searchBaseUrl = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = "自定义搜索 URL（支持 {query} 占位符）",
                                useLabelAsPlaceholder = true,
                                singleLine = true
                            )
                        }
                        TextField(
                            value = searchKeyInput,
                            onValueChange = { searchKeyInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = if (settings.hasSearchApiKey) "搜索 API Key（已保存，留空不修改）" else "搜索 API Key",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation()
                        )
                        Text(
                            "说明：Tavily 注册免费账号每月有 1000 次额度且不需要信用卡，可到 tavily.com 自行注册后填在这里。",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    SecondaryButton(
                        text = if (uiState.webSearchTesting) "正在测试连接…" else "测试当前搜索后端",
                        onClick = { vm.testWebSearch(webSearchMode, owsBaseUrl) },
                        enabled = !uiState.webSearchTesting,
                        modifier = Modifier.fillMaxWidth()
                    )
                    uiState.webSearchTestSuccess?.let { success ->
                        SuccessLine(text = uiState.webSearchTestMessage, success = success)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(
                            text = "保存联网搜索配置",
                            onClick = {
                                vm.saveWebSearchSettings(
                                    mode = webSearchMode,
                                    openWebSearchBaseUrl = owsBaseUrl,
                                    engines = owsEngines.toList().sorted(),
                                    provider = searchProvider,
                                    directBaseUrl = searchBaseUrl,
                                    newSearchApiKey = searchKeyInput
                                )
                                searchKeyInput = ""
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (settings.hasSearchApiKey) {
                            SecondaryButton(
                                text = "移除密钥",
                                onClick = { vm.clearSearchKey() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // ---------- 更多 ----------
        item(key = "more_header") { SectionLabel("更多") }
        item(key = "more_card") {
            UiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 6.dp) {
                MoreRow(title = "工具与后台任务", subtitle = "查看已注册工具和后台运行记录", onClick = onOpenTools)
                MoreRow(title = "邮箱", subtitle = "接口已预留，Gmail / IMAP 尚未接入", onClick = onOpenInbox)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryButton(
                        text = "清空聊天",
                        onClick = { showClearHistory = true },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        text = "清空提醒与关注",
                        onClick = { showClearTasks = true },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "about") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 10.dp)
            ) {
                Text(
                    "Pulse 助理 1.5.0 · 界面基于 Miuix",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onBackgroundVariant
                )
                Text(
                    "开源、本地优先 · 数据保存在本机 · 不依赖开发者服务器",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onBackgroundVariant
                )
            }
        }
    }

    if (showClearHistory) {
        ConfirmDialog(
            title = "清空聊天记录？",
            message = "所有会话、消息和待确认操作都会从本机删除。",
            confirmLabel = "清空聊天",
            destructive = true,
            onConfirm = {
                vm.clearChatHistory()
                showClearHistory = false
            },
            onDismiss = { showClearHistory = false }
        )
    }

    if (showClearTasks) {
        ConfirmDialog(
            title = "清空提醒与关注？",
            message = "所有提醒、关注任务及其闹钟都会取消并删除，同时清空后台任务日志。",
            confirmLabel = "清空",
            destructive = true,
            onConfirm = {
                vm.clearLocalTasks()
                showClearTasks = false
            },
            onDismiss = { showClearTasks = false }
        )
    }
}

@Composable
private fun MoreRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MiuixTheme.textStyles.title3, color = MiuixTheme.colorScheme.onSurface)
            Text(
                subtitle,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(20.dp)
        )
    }
}
