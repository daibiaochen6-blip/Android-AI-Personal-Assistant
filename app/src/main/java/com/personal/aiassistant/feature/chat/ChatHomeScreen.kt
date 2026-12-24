package com.personal.aiassistant.feature.chat

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.ui.components.AnimatedDots
import com.personal.aiassistant.ui.components.EmptyState
import com.personal.aiassistant.ui.components.IconBubble
import com.personal.aiassistant.ui.theme.AppShapes
import com.personal.aiassistant.ui.util.Formatters
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatHomeViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AssistantApplication).container

    val conversations = container.chatRepository.observeConversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun ensureConversation() {
        viewModelScope.launch {
            if (container.chatRepository.observeConversations().first().isEmpty()) {
                container.chatRepository.createConversation()
            }
        }
    }

    fun createConversation(onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            onCreated(container.chatRepository.createConversation())
        }
    }

    fun deleteConversation(id: Long) {
        viewModelScope.launch {
            container.chatRepository.deleteConversation(id)
        }
    }
}

/**
 * Default landing tab: goes straight into the chat experience. Reuses the most recent
 * conversation (or creates one), with new-chat and history actions in the top bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatHomeScreen(
    onOpenSettings: () -> Unit,
    onOpenMemory: () -> Unit,
    homeVm: ChatHomeViewModel = viewModel()
) {
    val conversations by homeVm.conversations.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf(0L) }
    var showHistory by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(conversations) {
        if (conversations.isEmpty()) {
            homeVm.ensureConversation()
        } else if (selectedId <= 0L || conversations.none { it.id == selectedId }) {
            selectedId = conversations.first().id
        }
    }

    val activeId = selectedId.takeIf { it > 0L }
    if (activeId == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AnimatedDots()
        }
    } else {
        ChatConversation(
            conversationId = activeId,
            initialPrompt = "",
            onBack = null,
            onOpenSettings = onOpenSettings,
            onOpenMemory = onOpenMemory,
            onNewChat = {
                homeVm.createConversation { newId -> selectedId = newId }
            },
            onOpenHistory = { showHistory = true },
            navBarPadding = false
        )
    }

    if (showHistory) {
        ModalBottomSheet(
            onDismissRequest = { showHistory = false },
            sheetState = sheetState,
            shape = AppShapes.sheet,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding()
            ) {
                Text("历史对话", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(10.dp))
                if (conversations.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.ChatBubbleOutline,
                        title = "还没有对话",
                        body = "发送第一条消息后，会话会自动保存在本机。"
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(conversations, key = { it.id }) { conversation ->
                            val active = conversation.id == activeId
                            Surface(
                                shape = AppShapes.cardSmall,
                                color = if (active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedId = conversation.id
                                        showHistory = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconBubble(
                                        icon = Icons.Rounded.ChatBubbleOutline,
                                        size = 38,
                                        tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.primary,
                                        container = if (active) MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                                        else MaterialTheme.colorScheme.primaryContainer
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            conversation.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            Formatters.relativeTime(conversation.updatedAt),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { homeVm.deleteConversation(conversation.id) }) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "删除对话",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
