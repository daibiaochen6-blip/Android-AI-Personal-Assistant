package com.personal.aiassistant.feature.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.personal.aiassistant.ui.components.ExpressiveCard
import com.personal.aiassistant.ui.components.InfoRow
import com.personal.aiassistant.ui.components.SectionHeader
import com.personal.aiassistant.ui.components.StatusPill
import com.personal.aiassistant.ui.theme.AppShapes

@Composable
fun SettingsScreen(onOpenMemory: () -> Unit = {}, vm: SettingsViewModel = viewModel()) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var notificationsEnabled by remember { mutableStateOf(NotificationHelper.canPostNotifications(context)) }
    var exactAlarmsAllowed by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                (context.getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() ?: true)
        )
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { notificationsEnabled = NotificationHelper.canPostNotifications(context) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationsEnabled = NotificationHelper.canPostNotifications(context)
        exactAlarmsAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (context.getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() ?: true)
    }

    LaunchedEffect(uiState.message) {
        val message = uiState.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            vm.consumeMessage()
        }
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

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("设置", style = MaterialTheme.typography.displayMedium)
                        Text(
                            "本地优先 · 自带密钥 · 加密存储",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = AppShapes.chip,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(14.dp)
                                .size(24.dp)
                        )
                    }
                }
            }

            item(key = "api_header") { SectionHeader("AI 服务商（OpenAI 兼容协议）") }
            item(key = "api_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("选择服务商与模型", style = MaterialTheme.typography.titleMedium)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ProviderPresets.all.forEach { item ->
                                FilterChip(
                                    selected = selectedPresetId == item.id,
                                    onClick = {
                                        selectedPresetId = item.id
                                        if (item.baseUrl.isNotBlank()) baseUrl = item.baseUrl
                                        if (item.defaultModel.isNotBlank()) model = item.defaultModel
                                    },
                                    label = { Text(item.name) },
                                    shape = AppShapes.pill
                                )
                            }
                        }
                        if (preset.hint.isNotBlank()) {
                            Text(
                                preset.hint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("Base URL") },
                            supportingText = { Text("一般以 /v1 结尾，例如 https://api.deepseek.com/v1") },
                            singleLine = true,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = model,
                            onValueChange = { model = it },
                            label = { Text("模型名称") },
                            supportingText = { Text("必须与服务商支持的名称完全一致（区分大小写、不要有多余空格）") },
                            singleLine = true,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (suggestedModels.isNotEmpty()) {
                            Text(
                                text = if (uiState.fetchedModels.isNotEmpty()) "可选模型（含接口返回的列表）" else "常见模型（点击选用，也可手动输入）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                suggestedModels.forEach { candidate ->
                                    FilterChip(
                                        selected = model.trim() == candidate,
                                        onClick = { model = candidate },
                                        label = { Text(candidate) },
                                        shape = AppShapes.pill
                                    )
                                }
                            }
                            if (uiState.fetchedModels.isEmpty() && model.trim().isNotBlank() && preset.models.isNotEmpty() && model.trim() !in preset.models) {
                                Text(
                                    "当前模型名不在常见列表中，若对话报 HTTP 400，请点击下方“获取模型列表”选择服务端真正支持的模型。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = { vm.fetchModels(baseUrl, apiKeyInput) },
                            enabled = !uiState.fetchingModels && baseUrl.isNotBlank(),
                            shape = AppShapes.pill,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (uiState.fetchingModels) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (uiState.fetchingModels) "正在获取模型列表…" else "获取模型列表（/models）")
                        }
                        if (uiState.modelMessage.isNotBlank()) {
                            Surface(
                                shape = AppShapes.chip,
                                color = if (uiState.modelSuccess) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.errorContainer,
                                contentColor = if (uiState.modelSuccess) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (uiState.modelSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(uiState.modelMessage, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            label = { Text("API Key") },
                            placeholder = {
                                Text(
                                    when {
                                        settings.hasApiKey -> "已保存 ${settings.maskedApiKey}，留空表示不修改"
                                        preset.requiresApiKey -> "sk-…（将加密保存）"
                                        else -> "本地服务可留空"
                                    }
                                )
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = systemPrompt,
                            onValueChange = { systemPrompt = it },
                            label = { Text("系统提示词") },
                            minLines = 3,
                            maxLines = 6,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    vm.saveApiSettings(baseUrl, model, systemPrompt, apiKeyInput)
                                    apiKeyInput = ""
                                },
                                shape = AppShapes.pill,
                                modifier = Modifier.weight(1f)
                            ) { Text("保存") }
                            FilledTonalButton(
                                onClick = { vm.testConnection(baseUrl, apiKeyInput) },
                                enabled = !uiState.testing,
                                shape = AppShapes.pill,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (uiState.testing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(if (uiState.testing) "测试中…" else "测试连接")
                            }
                        }
                        uiState.testSuccess?.let { success ->
                            Surface(
                                shape = AppShapes.chip,
                                color = if (success) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.errorContainer,
                                contentColor = if (success) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(uiState.testMessage, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        if (settings.hasApiKey) {
                            TextButton(onClick = { vm.clearApiKey() }, shape = AppShapes.pill) {
                                Text("移除已保存的密钥", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "密钥使用 Android Keystore（AES-GCM）加密，仅保存在本机，不会写入日志。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "search_header") { SectionHeader("联网搜索服务") }
            item(key = "search_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("使用你自己的搜索 API", style = MaterialTheme.typography.titleMedium)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchProvider.entries.forEach { provider ->
                                FilterChip(
                                    selected = searchProvider == provider,
                                    onClick = { searchProvider = provider },
                                    label = { Text(provider.label) },
                                    shape = AppShapes.pill
                                )
                            }
                        }
                        if (searchProvider == SearchProvider.CUSTOM) {
                            OutlinedTextField(
                                value = searchBaseUrl,
                                onValueChange = { searchBaseUrl = it },
                                label = { Text("自定义搜索接口 URL") },
                                supportingText = { Text("支持 {query} 占位符；否则自动追加 ?q= 参数") },
                                singleLine = true,
                                shape = AppShapes.field,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedTextField(
                            value = searchKeyInput,
                            onValueChange = { searchKeyInput = it },
                            label = { Text("搜索 API Key") },
                            placeholder = {
                                Text(
                                    if (settings.hasSearchApiKey) "已保存，留空表示不修改"
                                    else "将加密保存"
                                )
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    vm.saveSearchSettings(searchProvider, searchBaseUrl, searchKeyInput)
                                    searchKeyInput = ""
                                },
                                shape = AppShapes.pill,
                                modifier = Modifier.weight(1f)
                            ) { Text("保存搜索配置") }
                            if (settings.hasSearchApiKey) {
                                OutlinedButton(
                                    onClick = { vm.clearSearchKey() },
                                    shape = AppShapes.pill,
                                    modifier = Modifier.weight(1f)
                                ) { Text("移除密钥") }
                            }
                        }
                    }
                }
            }

            item(key = "proactive_header") { SectionHeader("通知与后台运行") }
            item(key = "proactive_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                active = notificationsEnabled,
                                activeText = "通知已开启",
                                inactiveText = "通知被屏蔽"
                            )
                            StatusPill(
                                active = exactAlarmsAllowed,
                                activeText = "精确闹钟可用",
                                inactiveText = "精确闹钟未开启"
                            )
                        }
                        if (!notificationsEnabled) {
                            FilledTonalButton(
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
                                shape = AppShapes.pill
                            ) {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("开启通知权限")
                            }
                        }
                        if (!exactAlarmsAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            FilledTonalButton(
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
                                shape = AppShapes.pill
                            ) {
                                Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("允许精确闹钟")
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            },
                            shape = AppShapes.pill
                        ) {
                            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("电池优化设置")
                        }
                        Text(
                            "提醒使用 AlarmManager（有权限时精确触发，否则降级为非精确），开机后自动恢复。" +
                                "提醒补漏、日历与邮箱的周期检查由 WorkManager 执行，支持失败重试并记录结果。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "memory_header") { SectionHeader("记忆与称呼") }
            item(key = "memory_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(Modifier.padding(18.dp)) {
                        InfoRow("用户称呼", settings.userTitle)
                        InfoRow("长期记忆", "Markdown 文档，聊天时自动读取")
                        InfoRow("记忆更新", "对话后自动总结（需配置 API）")
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = onOpenMemory,
                            shape = AppShapes.pill,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("管理记忆与称呼")
                        }
                    }
                }
            }

            item(key = "data_header") { SectionHeader("本地数据") }
            item(key = "data_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(Modifier.padding(18.dp)) {
                        InfoRow("聊天记录", "保存在本机 Room 数据库")
                        InfoRow("提醒任务", "本机存储 + AlarmManager")
                        InfoRow("日历", "系统日历 Provider")
                        InfoRow("后端服务器", "无需开发者服务器")
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { showClearHistory = true },
                                shape = AppShapes.pill,
                                modifier = Modifier.weight(1f)
                            ) { Text("清空聊天") }
                            OutlinedButton(
                                onClick = { showClearTasks = true },
                                shape = AppShapes.pill,
                                modifier = Modifier.weight(1f)
                            ) { Text("清空任务") }
                        }
                    }
                }
            }

            item(key = "about_header") { SectionHeader("关于") }
            item(key = "about_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(Modifier.padding(18.dp)) {
                        Text("Pulse 助理 1.1.0", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "开源、本地优先的 Android AI 个人助理。原生 Kotlin + Jetpack Compose（Material 3 Expressive）。" +
                                "邮箱模块在当前版本仅提供接口，尚未接入 Gmail / IMAP。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "github.com/daibiaochen6-blip/Android-AI-Personal-Assistant",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(12.dp)
        )
    }

    if (showClearHistory) {
        ConfirmDialog(
            title = "清空聊天记录？",
            message = "所有会话、消息以及待确认操作都会从本机删除。",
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
            title = "清空本地任务？",
            message = "所有提醒及其闹钟都会被取消并删除，同时清空后台任务日志。",
            confirmLabel = "清空任务",
            destructive = true,
            onConfirm = {
                vm.clearLocalTasks()
                showClearTasks = false
            },
            onDismiss = { showClearTasks = false }
        )
    }
}
