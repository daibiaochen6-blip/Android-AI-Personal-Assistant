package com.personal.aiassistant.feature.onboarding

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsActive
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.data.AppSettings
import com.personal.aiassistant.domain.ProviderPresets
import com.personal.aiassistant.feature.settings.SettingsViewModel
import com.personal.aiassistant.ui.components.IconBubble
import com.personal.aiassistant.ui.components.PillBadge
import com.personal.aiassistant.ui.theme.AppShapes

@Composable
fun OnboardingScreen(vm: SettingsViewModel = viewModel()) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val uiState by vm.uiState.collectAsStateWithLifecycle()

    var step by remember { mutableStateOf(0) }
    var selectedPresetId by remember { mutableStateOf("deepseek") }
    var baseUrl by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var initialized by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    var userTitle by remember { mutableStateOf("") }
    var notificationsEnabled by remember { mutableStateOf(NotificationHelper.canPostNotifications(context)) }
    var exactAlarmsAllowed by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                (context.getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() ?: true)
        )
    }

    LaunchedEffect(settings) {
        if (!initialized) {
            baseUrl = settings.baseUrl
            model = settings.model
            selectedPresetId = ProviderPresets.findByBaseUrl(settings.baseUrl)?.id ?: "custom"
            if (settings.userTitle.isNotBlank() && settings.userTitle != AppSettings.DEFAULT_USER_TITLE) {
                userTitle = settings.userTitle
            }
            initialized = true
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { notificationsEnabled = NotificationHelper.canPostNotifications(context) }

    LaunchedEffect(step) {
        if (step == 2) {
            notificationsEnabled = NotificationHelper.canPostNotifications(context)
            exactAlarmsAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                (context.getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() ?: true)
        }
    }

    val preset = ProviderPresets.byId(selectedPresetId)
    val suggestedModels = (preset.models + uiState.fetchedModels).distinct()

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) { index ->
                            Surface(
                                shape = CircleShape,
                                color = if (index <= step) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .width(if (index == step) 28.dp else 10.dp)
                                    .height(10.dp)
                            ) {}
                        }
                    }
                    Text(
                        text = "${step + 1} / 3",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(28.dp))

                when (step) {
                    0 -> WelcomeStep(onStart = { step = 1 })
                    1 -> ModelConfigStep(
                        selectedPresetId = selectedPresetId,
                        onSelectPreset = { item ->
                            selectedPresetId = item.id
                            if (item.baseUrl.isNotBlank()) baseUrl = item.baseUrl
                            if (item.defaultModel.isNotBlank()) model = item.defaultModel
                            formError = null
                        },
                        preset = preset,
                        baseUrl = baseUrl,
                        onBaseUrlChange = { baseUrl = it },
                        model = model,
                        onModelChange = { model = it },
                        apiKeyInput = apiKeyInput,
                        onApiKeyChange = { apiKeyInput = it },
                        suggestedModels = suggestedModels,
                        fetchedModels = uiState.fetchedModels,
                        hasSavedKey = settings.hasApiKey,
                        fetchedMessage = uiState.modelMessage,
                        fetchedSuccess = uiState.modelSuccess,
                        fetchingModels = uiState.fetchingModels,
                        testing = uiState.testing,
                        testSuccess = uiState.testSuccess,
                        testMessage = uiState.testMessage,
                        error = formError,
                        onFetchModels = { vm.fetchModels(baseUrl, apiKeyInput) },
                        onTest = { vm.testConnection(baseUrl, apiKeyInput) },
                        onBack = { step = 0 },
                        onNext = {
                            when {
                                baseUrl.isBlank() -> formError = "请填写 Base URL。"
                                model.isBlank() -> formError = "请填写或选择模型名称。"
                                preset.requiresApiKey && apiKeyInput.isBlank() && !settings.hasApiKey ->
                                    formError = "请填写 API Key（本地服务或无密钥代理可先选择对应预设）。"
                                else -> {
                                    formError = null
                                    vm.saveApiSettings(
                                        baseUrl = baseUrl,
                                        model = model,
                                        systemPrompt = AppSettings.DEFAULT_SYSTEM_PROMPT,
                                        newApiKey = apiKeyInput.takeIf { it.isNotBlank() }
                                    )
                                    step = 2
                                }
                            }
                        }
                    )
                    else -> ProfileStep(
                        userTitle = userTitle,
                        onUserTitleChange = { userTitle = it },
                        notificationsEnabled = notificationsEnabled,
                        exactAlarmsAllowed = exactAlarmsAllowed,
                        onEnableNotifications = {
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
                        onAllowExactAlarms = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                }
                            }
                        },
                        onBack = { step = 1 },
                        onFinish = { vm.completeOnboarding(userTitle.ifBlank { AppSettings.DEFAULT_USER_TITLE }) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep(onStart: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))
        Box(
            modifier = Modifier.size(104.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = AppShapes.hero,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(104.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("你好，我是 Pulse", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(10.dp))
        Text(
            text = "住在你手机里的私人 AI 助理。\n用你自己的大模型 Key，聊天、记提醒、管日程、主动关注你在意的事。",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(26.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FeatureLine("会记住你", "对话自动整理成 Markdown 长期记忆")
            FeatureLine("到点主动提醒", "不用打开应用，到点自动唤醒通知你")
            FeatureLine("主动关注", "关注一个活动，到点提醒并介绍内容")
            FeatureLine("隐私优先", "数据留在本机，API Key 用 Keystore 加密")
        }
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onStart,
            shape = AppShapes.pill,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text("开始设置", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "约 1 分钟完成：配置模型 → 告诉我怎么称呼你",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FeatureLine(title: String, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.width(8.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ModelConfigStep(
    selectedPresetId: String,
    onSelectPreset: (com.personal.aiassistant.domain.LlmProviderPreset) -> Unit,
    preset: com.personal.aiassistant.domain.LlmProviderPreset,
    baseUrl: String,
    onBaseUrlChange: (String) -> Unit,
    model: String,
    onModelChange: (String) -> Unit,
    apiKeyInput: String,
    onApiKeyChange: (String) -> Unit,
    suggestedModels: List<String>,
    fetchedModels: List<String>,
    hasSavedKey: Boolean,
    fetchedMessage: String,
    fetchedSuccess: Boolean,
    fetchingModels: Boolean,
    testing: Boolean,
    testSuccess: Boolean?,
    testMessage: String,
    error: String?,
    onFetchModels: () -> Unit,
    onTest: () -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("选择你的 AI 模型", style = MaterialTheme.typography.displayMedium)
        Text(
            "支持所有 OpenAI 兼容接口。模型名必须与服务商支持的名称完全一致。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))

        Text("服务商", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProviderPresets.all.forEach { item ->
                FilterChip(
                    selected = selectedPresetId == item.id,
                    onClick = { onSelectPreset(item) },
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
            onValueChange = onBaseUrlChange,
            label = { Text("Base URL") },
            singleLine = true,
            shape = AppShapes.field,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = model,
            onValueChange = onModelChange,
            label = { Text("模型名称") },
            singleLine = true,
            shape = AppShapes.field,
            modifier = Modifier.fillMaxWidth()
        )
        if (suggestedModels.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                suggestedModels.forEach { candidate ->
                    FilterChip(
                        selected = model.trim() == candidate,
                        onClick = { onModelChange(candidate) },
                        label = { Text(candidate) },
                        shape = AppShapes.pill
                    )
                }
            }
        }
        FilledTonalButton(
            onClick = onFetchModels,
            enabled = !fetchingModels && baseUrl.isNotBlank(),
            shape = AppShapes.pill,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (fetchingModels) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(if (fetchingModels) "正在获取模型列表…" else "获取模型列表（/models）")
        }
        if (fetchedMessage.isNotBlank()) {
            Surface(
                shape = AppShapes.chip,
                color = if (fetchedSuccess) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.errorContainer,
                contentColor = if (fetchedSuccess) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (fetchedSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(fetchedMessage, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        OutlinedTextField(
            value = apiKeyInput,
            onValueChange = onApiKeyChange,
            label = { Text("API Key") },
            placeholder = {
                Text(
                    when {
                        hasSavedKey -> "已保存密钥，留空表示不修改"
                        preset.requiresApiKey -> "sk-…（将用 Keystore 加密保存）"
                        else -> "本地服务可留空"
                    }
                )
            },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            shape = AppShapes.field,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
                onClick = onTest,
                enabled = !testing && baseUrl.isNotBlank(),
                shape = AppShapes.pill,
                modifier = Modifier.weight(1f)
            ) {
                if (testing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (testing) "测试中…" else "测试连接")
            }
            PillBadge(
                text = "Keystore 加密",
                modifier = Modifier.align(Alignment.CenterVertically)
            )
        }
        testSuccess?.let { success ->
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
                    Text(testMessage, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onBack,
                shape = AppShapes.pill,
                modifier = Modifier.weight(1f)
            ) { Text("上一步") }
            Button(
                onClick = onNext,
                shape = AppShapes.pill,
                modifier = Modifier.weight(1f)
            ) { Text("下一步") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "密钥只保存在本机，不会上传到任何开发者服务器。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ProfileStep(
    userTitle: String,
    onUserTitleChange: (String) -> Unit,
    notificationsEnabled: Boolean,
    exactAlarmsAllowed: Boolean,
    onEnableNotifications: () -> Unit,
    onAllowExactAlarms: () -> Unit,
    onBack: () -> Unit,
    onFinish: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("怎么称呼你？", style = MaterialTheme.typography.displayMedium)
        Text(
            "我会把这个称呼记进长期记忆里，之后聊天和主动提醒都会这样叫你。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = userTitle,
            onValueChange = onUserTitleChange,
            label = { Text("你的称呼") },
            placeholder = { Text("朋友") },
            singleLine = true,
            shape = AppShapes.field,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("朋友", "老板", "同学", "亲爱的").forEach { suggestion ->
                FilterChip(
                    selected = userTitle == suggestion,
                    onClick = { onUserTitleChange(suggestion) },
                    label = { Text(suggestion) },
                    shape = AppShapes.pill
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        Text("让提醒准时送达", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(
            onClick = onEnableNotifications,
            shape = AppShapes.pill,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                if (notificationsEnabled) Icons.Rounded.CheckCircle else Icons.Rounded.NotificationsActive,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(if (notificationsEnabled) "通知权限已开启" else "开启通知权限（提醒必需）")
        }
        if (!exactAlarmsAllowed) {
            OutlinedButton(
                onClick = onAllowExactAlarms,
                shape = AppShapes.pill,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("允许精确闹钟（让提醒不延迟）")
            }
        } else {
            Text(
                "精确闹钟可用，提醒会准时触发。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onBack,
                shape = AppShapes.pill,
                modifier = Modifier.weight(1f)
            ) { Text("上一步") }
            Button(
                onClick = onFinish,
                shape = AppShapes.pill,
                modifier = Modifier.weight(1f)
            ) { Text("开始使用") }
        }
    }
}
