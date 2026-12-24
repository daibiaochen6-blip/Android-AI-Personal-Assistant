package com.personal.aiassistant.feature.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.data.AppSettings
import com.personal.aiassistant.domain.LlmProviderPreset
import com.personal.aiassistant.domain.ProviderPresets
import com.personal.aiassistant.feature.settings.SettingsViewModel
import com.personal.aiassistant.ui.components.IconBadge
import com.personal.aiassistant.ui.components.PrimaryButton
import com.personal.aiassistant.ui.components.SecondaryButton
import com.personal.aiassistant.ui.components.SuccessLine
import com.personal.aiassistant.ui.components.UiCard
import com.personal.aiassistant.ui.components.UiChip
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) { index ->
                        Box(
                            modifier = Modifier
                                .width(if (index == step) 26.dp else 8.dp)
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (index <= step) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.secondaryContainer
                                )
                        )
                    }
                }
                Text(
                    text = "${step + 1} / 3",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onBackgroundVariant
                )
            }
            Spacer(Modifier.height(24.dp))

            when (step) {
                0 -> WelcomeStep(onStart = { step = 1 })
                1 -> ModelStep(
                    selectedPresetId = selectedPresetId,
                    onSelectPreset = { item: LlmProviderPreset ->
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
                    onSkip = {
                        formError = null
                        step = 2
                    },
                    onBack = { step = 0 },
                    onNext = {
                        when {
                            baseUrl.isBlank() -> formError = "请填写 Base URL。"
                            model.isBlank() -> formError = "请填写或选择模型名称。"
                            preset.requiresApiKey && apiKeyInput.isBlank() && !settings.hasApiKey ->
                                formError = "请填写 API Key（本地服务或无密钥代理可先选对应预设）。"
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

@Composable
private fun WelcomeStep(onStart: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(18.dp))
        IconBadge(
            icon = Icons.Rounded.AutoAwesome,
            size = 88.dp,
            tint = MiuixTheme.colorScheme.onPrimary,
            container = MiuixTheme.colorScheme.primary
        )
        Spacer(Modifier.height(20.dp))
        Text("你好，我是 Pulse", style = MiuixTheme.textStyles.headline1, color = MiuixTheme.colorScheme.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(
            text = "住在你手机里的私人 AI 助理。\n用你自己的模型 Key：聊天、记提醒、管日程、主动关注你在意的事。",
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onBackgroundVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))
        UiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
            listOf(
                "会记住你" to "聊天自动整理成 Markdown 长期记忆",
                "到点主动提醒" to "不用打开应用，到点自动唤醒通知",
                "主动关注" to "关注一个活动，到点提醒并介绍内容",
                "隐私优先" to "数据留在本机，API Key 用 Keystore 加密"
            ).forEach { (title, subtitle) ->
                Row(
                    modifier = Modifier.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(title, style = MiuixTheme.textStyles.title4, color = MiuixTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        subtitle,
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        PrimaryButton(
            text = "开始设置",
            onClick = onStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "约 1 分钟：配置模型 → 告诉我怎么称呼你",
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onBackgroundVariant
        )
    }
}

@Composable
private fun ModelStep(
    selectedPresetId: String,
    onSelectPreset: (LlmProviderPreset) -> Unit,
    preset: LlmProviderPreset,
    baseUrl: String,
    onBaseUrlChange: (String) -> Unit,
    model: String,
    onModelChange: (String) -> Unit,
    apiKeyInput: String,
    onApiKeyChange: (String) -> Unit,
    suggestedModels: List<String>,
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
    onSkip: () -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("选择你的 AI 模型", style = MiuixTheme.textStyles.headline1, color = MiuixTheme.colorScheme.onBackground)
        Text(
            "支持所有 OpenAI 兼容接口，模型名必须与服务商支持的名称完全一致。配置会自动保存，之后也能在“我的”里随时修改。",
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onBackgroundVariant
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
                    onClick = { onSelectPreset(item) }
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
            onValueChange = onBaseUrlChange,
            modifier = Modifier.fillMaxWidth(),
            label = "Base URL",
            useLabelAsPlaceholder = true,
            singleLine = true
        )
        TextField(
            value = model,
            onValueChange = onModelChange,
            modifier = Modifier.fillMaxWidth(),
            label = "模型名称",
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
                        onClick = { onModelChange(candidate) }
                    )
                }
            }
        }
        SecondaryButton(
            text = if (fetchingModels) "正在获取模型列表…" else "获取模型列表（/models）",
            onClick = onFetchModels,
            enabled = !fetchingModels && baseUrl.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        )
        if (fetchedMessage.isNotBlank()) {
            SuccessLine(text = fetchedMessage, success = fetchedSuccess)
        }
        TextField(
            value = apiKeyInput,
            onValueChange = onApiKeyChange,
            modifier = Modifier.fillMaxWidth(),
            label = when {
                hasSavedKey -> "API Key（已保存，留空不修改）"
                preset.requiresApiKey -> "API Key（将加密保存）"
                else -> "API Key（本地服务可留空）"
            },
            useLabelAsPlaceholder = true,
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        SecondaryButton(
            text = if (testing) "测试中…" else "测试连接",
            onClick = onTest,
            enabled = !testing && baseUrl.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        )
        testSuccess?.let { success ->
            SuccessLine(text = testMessage, success = success)
        }
        error?.let {
            Text(it, style = MiuixTheme.textStyles.footnote1, color = androidx.compose.ui.graphics.Color(0xFFE5484D))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(text = "上一步", onClick = onBack, modifier = Modifier.weight(1f))
            PrimaryButton(text = "下一步", onClick = onNext, modifier = Modifier.weight(1f))
        }
        SecondaryButton(
            text = "先跳过，稍后在“我的”里配置",
            onClick = onSkip,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "密钥只保存在本机，不会上传到任何开发者服务器。",
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onBackgroundVariant
        )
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("怎么称呼你？", style = MiuixTheme.textStyles.headline1, color = MiuixTheme.colorScheme.onBackground)
        Text(
            "我会把这个称呼记进长期记忆里，之后聊天和主动提醒都会这样叫你。",
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onBackgroundVariant
        )
        TextField(
            value = userTitle,
            onValueChange = onUserTitleChange,
            modifier = Modifier.fillMaxWidth(),
            label = "你的称呼",
            useLabelAsPlaceholder = true,
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("朋友", "老板", "同学", "亲爱的").forEach { suggestion ->
                UiChip(
                    text = suggestion,
                    selected = userTitle == suggestion,
                    onClick = { onUserTitleChange(suggestion) }
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        Text("让提醒准时送达", style = MiuixTheme.textStyles.title2, color = MiuixTheme.colorScheme.onBackground)
        UiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
            SecondaryButton(
                text = if (notificationsEnabled) "通知权限已开启" else "开启通知权限（提醒必需）",
                onClick = onEnableNotifications,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            if (!exactAlarmsAllowed) {
                SecondaryButton(
                    text = "允许精确闹钟（让提醒不延迟）",
                    onClick = onAllowExactAlarms,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    "精确闹钟可用，到点会准时叫醒你。",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "之后在“我的”里可以开启后台守护、忽略电池优化；如果划掉后台收不到提醒，再按里面的提示允许自启动。",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(text = "上一步", onClick = onBack, modifier = Modifier.weight(1f))
            PrimaryButton(text = "开始使用", onClick = onFinish, modifier = Modifier.weight(1f))
        }
    }
}
