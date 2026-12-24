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
    var searchInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(settings) {
        if (!searchInitialized) {
            searchProvider = settings.searchProvider
            searchBaseUrl = settings.searchBaseUrl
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
        item(key = "search_header") { SectionLabel("联网搜索（可选）") }
        item(key = "search_card") {
            UiCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(
                            text = "保存搜索配置",
                            onClick = {
                                vm.saveSearchSettings(searchProvider, searchBaseUrl, searchKeyInput)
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
                    "Pulse 助理 1.3.0 · 界面基于 Miuix",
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
