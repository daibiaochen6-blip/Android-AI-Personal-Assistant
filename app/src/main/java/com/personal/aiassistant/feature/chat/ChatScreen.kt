package com.personal.aiassistant.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.core.database.MessageEntity
import com.personal.aiassistant.core.database.PendingActionEntity
import com.personal.aiassistant.domain.PendingStatus
import com.personal.aiassistant.ui.components.AnimatedDots
import com.personal.aiassistant.ui.components.ExpressiveCard
import com.personal.aiassistant.ui.theme.AppShapes

private fun friendlyToolName(name: String): String = when (name) {
    "get_current_time" -> "Current time"
    "create_reminder" -> "Create reminder"
    "list_reminders" -> "List reminders"
    "update_reminder" -> "Update reminder"
    "complete_reminder" -> "Complete reminder"
    "delete_reminder" -> "Delete reminder"
    "list_calendar_events" -> "Read calendar"
    "check_calendar_conflicts" -> "Check conflicts"
    "create_calendar_event" -> "Create calendar event"
    "update_calendar_event" -> "Update calendar event"
    "delete_calendar_event" -> "Delete calendar event"
    "web_search" -> "Web search"
    "list_unread_emails" -> "Unread emails"
    "search_emails" -> "Search emails"
    "summarize_email_thread" -> "Read email thread"
    "create_email_reply_draft" -> "Email reply draft"
    else -> name.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoute(
    conversationId: Long,
    initialPrompt: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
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
    val uiState by vm.uiState.collectAsState()

    ChatScreen(
        title = conversation?.title ?: "Assistant",
        messages = messages,
        pendingActions = pending.filter { it.status == PendingStatus.PENDING },
        uiState = uiState,
        hasApiKey = hasApiKey,
        onSend = vm::sendMessage,
        onStop = vm::stopGeneration,
        onConfirm = vm::confirmAction,
        onReject = vm::rejectAction,
        onBack = onBack,
        onOpenSettings = onOpenSettings
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(
    title: String,
    messages: List<MessageEntity>,
    pendingActions: List<PendingActionEntity>,
    uiState: ChatUiState,
    hasApiKey: Boolean?,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onConfirm: (Long) -> Unit,
    onReject: (Long) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    val extraItems = pendingActions.size + (if (uiState.isGenerating) 1 else 0) + 1
    LaunchedEffect(messages.size, pendingActions.size, uiState.isGenerating, uiState.streamingText.length) {
        val target = messages.size + extraItems
        if (target > 0) {
            runCatching { listState.animateScrollToItem(target) }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (uiState.isGenerating) "Working…" else "Local chat · tools enabled",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Build, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            ChatInputBar(
                input = input,
                onInputChange = { input = it },
                isGenerating = uiState.isGenerating,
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasApiKey == false) {
                    item(key = "api_key_banner") {
                        ExpressiveCard(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text("Bring your own API key", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Add an OpenAI-compatible Base URL, model and API key in Settings to start chatting.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Spacer(Modifier.height(10.dp))
                                FilledTonalButton(onClick = onOpenSettings, shape = AppShapes.pill) {
                                    Text("Open Settings")
                                }
                            }
                        }
                    }
                }

                if (messages.isEmpty() && !uiState.isGenerating) {
                    item(key = "empty") {
                        ChatEmptyHint()
                    }
                }

                items(messages, key = { it.id }) { message ->
                    MessageItem(message)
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
                            if (uiState.activities.isNotEmpty()) {
                                uiState.activities.forEach { activity ->
                                    LiveActivityRow(activity)
                                }
                            }
                            LiveAssistantBubble(uiState.streamingText)
                        }
                    }
                }

                uiState.error?.let { error ->
                    item(key = "error_banner") {
                        Surface(
                            shape = AppShapes.cardSmall,
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Text(error, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatEmptyHint() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp, bottom = 24.dp, start = 12.dp, end = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "How can I help?",
            style = MaterialTheme.typography.headlineMedium
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "I can set reminders, check and edit your calendar, and search the web. " +
                "Anything that changes your data asks for confirmation first.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun MessageItem(message: MessageEntity) {
    when (message.role) {
        "user" -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Surface(
                    shape = AppShapes.bubbleUser,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.fillMaxWidth(0.86f)
                ) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
        "assistant" -> {
            if (message.toolCallsJson != null && message.content.isBlank()) return
            if (message.content.isBlank()) return
            val isError = message.status == "error"
            val isCancelled = message.status == "cancelled"
            val container = if (isError) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh
            val content = if (isError) MaterialTheme.colorScheme.onErrorContainer
            else MaterialTheme.colorScheme.onSurface
            Row(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = AppShapes.bubbleAssistant,
                    color = container,
                    contentColor = content,
                    modifier = Modifier.fillMaxWidth(0.92f)
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        if (isError) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Request failed", style = MaterialTheme.typography.labelLarge)
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyLarge,
                            fontStyle = if (isCancelled) FontStyle.Italic else FontStyle.Normal
                        )
                        if (isCancelled) {
                            Text(
                                "Stopped by you",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
        "tool" -> ToolResultRow(message)
    }
}

@Composable
private fun ToolResultRow(message: MessageEntity) {
    val success = message.status == "complete"
    val container = if (success) MaterialTheme.colorScheme.secondaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val contentColor = if (success) MaterialTheme.colorScheme.onSecondaryContainer
    else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = AppShapes.chip,
        color = container,
        contentColor = contentColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = if (success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = friendlyToolName(message.toolName.orEmpty()),
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LiveActivityRow(activity: ToolActivity) {
    val label = when (activity.status) {
        "running" -> "Running"
        "awaiting" -> "Awaiting confirmation"
        "finished" -> if (activity.success == true) "Done" else "Failed"
        else -> activity.status
    }
    Surface(
        shape = AppShapes.pill,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (activity.status == "running") {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = if (activity.status == "finished" && activity.success == false)
                        Icons.Rounded.ErrorOutline else Icons.Rounded.Build,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${friendlyToolName(activity.name)} · $label",
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun LiveAssistantBubble(text: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = AppShapes.bubbleAssistant,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(0.92f)
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (text.isNotEmpty()) {
                    Text(text = text, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(8.dp))
                }
                AnimatedDots()
            }
        }
    }
}

@Composable
private fun ApprovalCard(
    action: PendingActionEntity,
    enabled: Boolean,
    onConfirm: () -> Unit,
    onReject: () -> Unit
) {
    ExpressiveCard(
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = AppShapes.card,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Confirm: ${friendlyToolName(action.toolName)}",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = action.preview,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Nothing has changed yet. The action runs only after you confirm.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.75f)
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onConfirm,
                    enabled = enabled,
                    shape = AppShapes.pill,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Confirm")
                }
                OutlinedButton(
                    onClick = onReject,
                    enabled = enabled,
                    shape = AppShapes.pill,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Decline")
                }
            }
        }
    }
}

@Composable
private fun ChatInputBar(
    input: String,
    onInputChange: (String) -> Unit,
    isGenerating: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = AppShapes.sheet,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message your assistant…") },
                shape = AppShapes.field,
                maxLines = 4,
                enabled = !isGenerating,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                textStyle = MaterialTheme.typography.bodyLarge
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = { if (isGenerating) onStop() else onSend() },
                enabled = isGenerating || input.isNotBlank(),
                shape = CircleShape,
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    imageVector = if (isGenerating) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                    contentDescription = if (isGenerating) "Stop generating" else "Send"
                )
            }
        }
    }
}
