package com.personal.aiassistant.feature.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.core.database.MessageEntity
import com.personal.aiassistant.core.database.PendingActionEntity
import com.personal.aiassistant.core.database.WebSourceEntity
import com.personal.aiassistant.domain.PendingStatus
import com.personal.aiassistant.ui.components.LoadingDots
import com.personal.aiassistant.ui.components.PrimaryButton
import com.personal.aiassistant.ui.components.SecondaryButton
import com.personal.aiassistant.ui.components.UiCard
import com.personal.aiassistant.ui.theme.AppShapes
import com.personal.aiassistant.ui.util.TextSanitizer
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

fun friendlyToolName(name: String): String = when (name) {
    "get_current_time" -> "当前时间"
    "create_reminder" -> "创建提醒"
    "list_reminders" -> "查看提醒"
    "update_reminder" -> "修改提醒"
    "complete_reminder" -> "完成提醒"
    "delete_reminder" -> "删除提醒"
    "list_calendar_events" -> "读取日历"
    "check_calendar_conflicts" -> "检查日程冲突"
    "create_calendar_event" -> "创建日程"
    "update_calendar_event" -> "修改日程"
    "delete_calendar_event" -> "删除日程"
    "web_search" -> "联网搜索"
    "web_fetch" -> "读取网页"
    "web_research" -> "深入研究"
    "create_watch" -> "开启主动关注"
    "list_watches" -> "查看关注任务"
    "cancel_watch" -> "取消关注"
    "list_unread_emails" -> "读取未读邮件"
    "search_emails" -> "搜索邮件"
    "summarize_email_thread" -> "读取邮件会话"
    "create_email_reply_draft" -> "生成邮件草稿"
    else -> name.replace('_', ' ')
}

@Composable
fun ChatRoute(
    conversationId: Long,
    initialPrompt: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMemory: () -> Unit
) {
    ChatConversation(
        conversationId = conversationId,
        initialPrompt = initialPrompt,
        onBack = onBack,
        onOpenSettings = onOpenSettings,
        onOpenMemory = onOpenMemory,
        navBarPadding = true
    )
}

@Composable
fun ChatConversation(
    conversationId: Long,
    initialPrompt: String = "",
    onBack: (() -> Unit)?,
    onOpenSettings: () -> Unit,
    onOpenMemory: () -> Unit,
    onNewChat: (() -> Unit)? = null,
    onOpenHistory: (() -> Unit)? = null,
    navBarPadding: Boolean = true
) {
    val context = LocalContext.current
    val app = context.applicationContext as AssistantApplication
    val vm: ChatViewModel = viewModel(
        key = "chat_$conversationId",
        factory = viewModelFactory {
            initializer { ChatViewModel(app, conversationId) }
        }
    )
    LaunchedEffect(initialPrompt) {
        if (initialPrompt.isNotBlank()) vm.handleInitialPrompt(initialPrompt)
    }
    val messages by vm.messages.collectAsStateWithLifecycle()
    val pending by vm.pendingActions.collectAsStateWithLifecycle()
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val hasApiKey by vm.hasApiKey.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val uiState by vm.uiState.collectAsState()

    ChatScreen(
        title = conversation?.title?.takeIf { it.isNotBlank() } ?: "新对话",
        messages = messages,
        pendingActions = pending.filter { it.status == PendingStatus.PENDING },
        sources = sources,
        uiState = uiState,
        hasApiKey = hasApiKey,
        onSend = vm::sendMessage,
        onStop = vm::stopGeneration,
        onConfirm = vm::confirmAction,
        onReject = vm::rejectAction,
        onBack = onBack,
        onOpenSettings = onOpenSettings,
        onOpenMemory = onOpenMemory,
        onNewChat = onNewChat,
        onOpenHistory = onOpenHistory,
        onOpenUrl = { url -> openExternalUrl(context, url) },
        navBarPadding = navBarPadding
    )
}

@Composable
private fun ChatScreen(
    title: String,
    messages: List<MessageEntity>,
    pendingActions: List<PendingActionEntity>,
    sources: List<WebSourceEntity>,
    uiState: ChatUiState,
    hasApiKey: Boolean?,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onConfirm: (Long) -> Unit,
    onReject: (Long) -> Unit,
    onBack: (() -> Unit)?,
    onOpenSettings: () -> Unit,
    onOpenMemory: () -> Unit,
    onNewChat: (() -> Unit)?,
    onOpenHistory: (() -> Unit)?,
    onOpenUrl: (String) -> Unit,
    navBarPadding: Boolean
) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val sourcesByMessage = remember(sources) { sources.groupBy { it.messageId } }
    val pendingSources = remember(sources) { sources.filter { it.messageId == null } }

    val extraItems = pendingActions.size + (if (uiState.isGenerating) 1 else 0) + 2
    LaunchedEffect(messages.size, pendingActions.size, uiState.isGenerating, uiState.streamingText.length) {
        val target = messages.size + extraItems
        if (target > 0) {
            runCatching { listState.animateScrollToItem(target) }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MiuixTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SmallTopAppBar(
                title = title,
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "返回",
                                tint = MiuixTheme.colorScheme.onBackground
                            )
                        }
                    }
                },
                actions = {
                    if (onNewChat != null) {
                        IconButton(onClick = onNewChat) {
                            Icon(
                                Icons.Rounded.AddComment,
                                contentDescription = "新对话",
                                tint = MiuixTheme.colorScheme.onBackground
                            )
                        }
                    }
                    if (onOpenHistory != null) {
                        IconButton(onClick = onOpenHistory) {
                            Icon(
                                Icons.Rounded.History,
                                contentDescription = "历史对话",
                                tint = MiuixTheme.colorScheme.onBackground
                            )
                        }
                    }
                    IconButton(onClick = onOpenMemory) {
                        Icon(
                            Icons.Rounded.Psychology,
                            contentDescription = "记忆",
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                }
            )
        },
        bottomBar = {
            ChatInputBar(
                input = input,
                onInputChange = { input = it },
                isGenerating = uiState.isGenerating,
                navBarPadding = navBarPadding,
                onSend = {
                    val text = input.trim()
                    if (text.isNotEmpty()) {
                        input = ""
                        onSend(text)
                    }
                },
                onStop = onStop
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (hasApiKey == false) {
                item(key = "api_key_banner") {
                    UiCard(
                        color = MiuixTheme.colorScheme.tertiaryContainer,
                        onClick = onOpenSettings
                    ) {
                        Text(
                            "还没配置 API Key",
                            style = MiuixTheme.textStyles.title3,
                            color = MiuixTheme.colorScheme.onTertiaryContainer
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "点这里去“我的”里选服务商、填密钥，马上就能聊。",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            if (messages.isEmpty() && !uiState.isGenerating) {
                item(key = "empty") {
                    ChatEmptyHint(onSend = onSend)
                }
            }

            items(messages, key = { it.id }) { message ->
                MessageItem(
                    message = message,
                    messageSources = sourcesByMessage[message.id].orEmpty(),
                    onOpenSettings = onOpenSettings,
                    onOpenUrl = onOpenUrl
                )
            }

            items(pendingActions, key = { "pending_${it.id}" }) { action ->
                ApprovalCard(
                    action = action,
                    enabled = !uiState.isGenerating,
                    onConfirm = { onConfirm(action.id) },
                    onReject = { onReject(action.id) }
                )
            }

            if (uiState.isGenerating) {
                item(key = "live") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        uiState.activities.forEach { activity ->
                            LiveActivityRow(activity)
                        }
                        Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                            if (uiState.streamingText.isNotEmpty()) {
                                AssistantMessageText(
                                    raw = uiState.streamingText,
                                    sources = pendingSources,
                                    color = MiuixTheme.colorScheme.onBackground,
                                    onOpenUrl = onOpenUrl
                                )
                                if (pendingSources.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    SourceChips(sources = pendingSources, onOpenUrl = onOpenUrl)
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            LoadingDots()
                        }
                    }
                }
            }

            uiState.error?.let { error ->
                item(key = "error_banner") {
                    UiCard(color = MiuixTheme.colorScheme.secondaryContainer) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                error,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatEmptyHint(onSend: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 36.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "有什么可以帮你？",
            style = MiuixTheme.textStyles.headline2,
            color = MiuixTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "直接说就行，写提醒、查日程、关注活动都可以。\n改动数据前我会先问你。",
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onBackgroundVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "明天早上 9 点提醒我开周会",
                "今天有什么日程？",
                "帮我关注周六下午 2 点的 AI 大会，到点提醒我"
            ).forEach { prompt ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MiuixTheme.colorScheme.surface)
                        .clickable { onSend(prompt) }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = prompt,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageItem(
    message: MessageEntity,
    messageSources: List<WebSourceEntity>,
    onOpenSettings: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    when (message.role) {
        "user" -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .clip(AppShapes.bubbleUser)
                        .background(MiuixTheme.colorScheme.primary)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = message.content,
                        style = MiuixTheme.textStyles.main,
                        color = MiuixTheme.colorScheme.onPrimary
                    )
                }
            }
        }
        "assistant" -> {
            if (message.toolCallsJson != null && message.content.isBlank()) return
            if (message.content.isBlank()) return
            val isError = message.status == "error"
            val isCancelled = message.status == "cancelled"
            Column(modifier = Modifier.fillMaxWidth()) {
                if (isError) {
                    UiCard(color = MiuixTheme.colorScheme.secondaryContainer, contentPadding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "没能完成请求",
                                style = MiuixTheme.textStyles.title4,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = TextSanitizer.forDisplay(message.content),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "去“我的”检查服务商和模型名",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenSettings)
                                .padding(vertical = 6.dp, horizontal = 2.dp)
                        )
                    }
                } else {
                    AssistantMessageText(
                        raw = message.content,
                        sources = messageSources,
                        color = MiuixTheme.colorScheme.onBackground,
                        italic = isCancelled,
                        onOpenUrl = onOpenUrl,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    )
                    if (isCancelled) {
                        Text(
                            "已停止生成",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onBackgroundVariant,
                            modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                        )
                    }
                }
                if (messageSources.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    SourceChips(sources = messageSources, onOpenUrl = onOpenUrl)
                }
            }
        }
        "tool" -> ToolResultRow(message)
    }
}

/** Renders assistant text with [S#] citations highlighted and tappable (opens the original page). */
@Composable
private fun AssistantMessageText(
    raw: String,
    sources: List<WebSourceEntity>,
    color: Color,
    italic: Boolean = false,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val display = remember(raw) { TextSanitizer.forDisplay(raw) }
    val sourceByKey = remember(sources) { sources.associateBy { it.sourceKey } }
    val linkColor = MiuixTheme.colorScheme.primary
    val annotated = remember(display, sourceByKey, linkColor) {
        buildCitationAnnotated(display, sourceByKey, linkColor)
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val baseStyle = MiuixTheme.textStyles.main
    BasicText(
        text = annotated,
        modifier = modifier.pointerInput(annotated) {
            detectTapGestures { position ->
                val result = layout ?: return@detectTapGestures
                val offset = result.getOffsetForPosition(position)
                val url = annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                    .firstOrNull()?.item
                if (!url.isNullOrBlank()) onOpenUrl(url)
            }
        },
        style = baseStyle.copy(
            color = color,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal
        ),
        onTextLayout = { layout = it }
    )
}

private fun buildCitationAnnotated(
    display: String,
    sourceByKey: Map<String, WebSourceEntity>,
    linkColor: Color
): AnnotatedString = buildAnnotatedString {
    val regex = Regex("\\[S(\\d+)]")
    var last = 0
    for (match in regex.findAll(display)) {
        if (match.range.first > last) append(display.substring(last, match.range.first))
        val key = "S${match.groupValues[1]}"
        val source = sourceByKey[key]
        if (source != null && isHttpUrl(source.url)) {
            pushStringAnnotation(tag = "URL", annotation = source.url)
            withStyle(SpanStyle(color = linkColor, fontWeight = FontWeight.Medium)) {
                append(match.value)
            }
            pop()
        } else {
            append(match.value)
        }
        last = match.range.last + 1
    }
    if (last < display.length) append(display.substring(last))
}

@Composable
private fun SourceChips(sources: List<WebSourceEntity>, onOpenUrl: (String) -> Unit) {
    if (sources.isEmpty()) return
    val shown = sources.take(8)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        shown.forEach { source ->
            val host = hostOf(source.url)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MiuixTheme.colorScheme.surface)
                    .clickable { onOpenUrl(source.url) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "[${source.sourceKey}]",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.primary
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = source.title.ifBlank { host.ifBlank { "来源" } },
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = host.ifBlank { "打开" },
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1
                )
            }
        }
        if (sources.size > shown.size) {
            Text(
                text = "还有 ${sources.size - shown.size} 个来源",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onBackgroundVariant
            )
        }
    }
}

@Composable
private fun ToolResultRow(message: MessageEntity) {
    val success = message.status == "complete"
    val preview = remember(message.content) { cleanToolText(message.content).take(160) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = if (success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (success) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackgroundVariant,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = friendlyToolName(message.toolName.orEmpty()),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onBackgroundVariant
            )
            Text(
                text = preview,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LiveActivityRow(activity: ToolActivity) {
    val label = when (activity.status) {
        "running" -> "处理中"
        "awaiting" -> "等你确认"
        "finished" -> if (activity.success == true) "完成" else "失败"
        else -> activity.status
    }
    val detail = remember(activity.detail) { cleanToolText(activity.detail).take(140) }
    Row(verticalAlignment = Alignment.Top) {
        if (activity.status == "running") {
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(13.dp),
                size = 13.dp,
                strokeWidth = 1.5.dp
            )
        } else {
            Icon(
                imageVector = if (activity.status == "finished" && activity.success == false)
                    Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onBackgroundVariant,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(14.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "${friendlyToolName(activity.name)} · $label",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onBackgroundVariant
            )
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

private fun cleanToolText(raw: String): String =
    raw.replace(Regex("\\[/?UNTRUSTED_WEB_CONTENT[^\\]]*]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

private fun hostOf(url: String): String =
    runCatching { Uri.parse(url).host }.getOrNull()?.removePrefix("www.").orEmpty()

private fun isHttpUrl(url: String): Boolean {
    val trimmed = url.trim()
    return trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
}

private fun openExternalUrl(context: Context, url: String) {
    val trimmed = url.trim()
    if (!isHttpUrl(trimmed)) return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)))
    }
}

@Composable
private fun ApprovalCard(
    action: PendingActionEntity,
    enabled: Boolean,
    onConfirm: () -> Unit,
    onReject: () -> Unit
) {
    val deleteLike = action.toolName.startsWith("delete") || action.toolName == "cancel_watch"
    val confirmLabel = if (deleteLike) "确认删除" else "定好了"
    UiCard(
        modifier = Modifier.fillMaxWidth(),
        color = MiuixTheme.colorScheme.tertiaryContainer,
        cornerRadius = 20.dp
    ) {
        Text(
            text = if (deleteLike) "确定要${friendlyToolName(action.toolName)}吗？" else "要我现在${friendlyToolName(action.toolName)}吗？",
            style = MiuixTheme.textStyles.title3,
            color = MiuixTheme.colorScheme.onTertiaryContainer
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = action.preview,
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onTertiaryContainer
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "点“$confirmLabel”我才会动手，现在什么都没改。",
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.75f)
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(
                text = "算了",
                onClick = onReject,
                enabled = enabled,
                modifier = Modifier.weight(1f)
            )
            PrimaryButton(
                text = confirmLabel,
                onClick = onConfirm,
                enabled = enabled,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ChatInputBar(
    input: String,
    onInputChange: (String) -> Unit,
    isGenerating: Boolean,
    navBarPadding: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    Surface(color = MiuixTheme.colorScheme.background) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (navBarPadding) Modifier.navigationBarsPadding() else Modifier)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            TextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                label = "发消息…",
                useLabelAsPlaceholder = true,
                enabled = !isGenerating,
                backgroundColor = MiuixTheme.colorScheme.secondaryContainer,
                cornerRadius = 22.dp,
                maxLines = 4,
                textStyle = MiuixTheme.textStyles.main,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(onSend = { onSend() })
            )
            Spacer(Modifier.width(8.dp))
            val canSend = isGenerating || input.isNotBlank()
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        if (canSend) MiuixTheme.colorScheme.primary
                        else MiuixTheme.colorScheme.secondaryContainer
                    )
                    .clickable(enabled = canSend) { if (isGenerating) onStop() else onSend() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isGenerating) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                    contentDescription = if (isGenerating) "停止生成" else "发送",
                    tint = if (canSend) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurfaceSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
