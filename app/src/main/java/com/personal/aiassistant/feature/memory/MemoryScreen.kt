package com.personal.aiassistant.feature.memory

import android.app.Application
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.core.database.MemoryEntity
import com.personal.aiassistant.ui.components.ConfirmDialog
import com.personal.aiassistant.ui.components.EmptyState
import com.personal.aiassistant.ui.components.ExpressiveCard
import com.personal.aiassistant.ui.components.IconBubble
import com.personal.aiassistant.ui.components.SectionHeader
import com.personal.aiassistant.ui.theme.AppShapes
import com.personal.aiassistant.ui.util.Formatters
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MemoryViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AssistantApplication).container

    val memories = container.memoryRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.personal.aiassistant.data.AppSettings())

    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)

    fun updateTitle(title: String) {
        viewModelScope.launch {
            container.settingsRepository.updateUserTitle(title)
            message = "称呼已保存为“${title.trim().ifEmpty { "朋友" }}”，会记在长期记忆里。"
        }
    }

    fun addNote(title: String, content: String) {
        if (content.isBlank()) {
            message = "记忆内容不能为空。"
            return
        }
        viewModelScope.launch {
            container.memoryRepository.addManual(title, content)
            message = "已添加一条记忆。"
        }
    }

    fun updateNote(id: Long, title: String, content: String) {
        if (content.isBlank()) {
            message = "记忆内容不能为空。"
            return
        }
        viewModelScope.launch {
            container.memoryRepository.update(id, title, content)
            message = "记忆已更新。"
        }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch {
            container.memoryRepository.delete(id)
            message = "已删除这条记忆。"
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            container.memoryRepository.deleteAll()
            message = "已清空长期记忆（用户称呼保留）。"
        }
    }

    fun summarizeLatest() {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                val latest = container.chatRepository.observeConversations().first().firstOrNull()
                if (latest == null) {
                    message = "还没有对话，先聊几句再整理吧。"
                } else {
                    val ok = container.memoryManager.maybeSummarize(latest.id, force = true)
                    message = if (ok) "已根据最近一次对话更新了长期记忆。"
                    else "整理失败：请检查 API 配置、网络，或确认最近对话里有文字内容。"
                }
            } finally {
                busy = false
            }
        }
    }

    fun consumeMessage() {
        message = null
    }
}

private data class MemoryEditorState(
    val id: Long? = null,
    val title: String = "",
    val content: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(
    onBack: () -> Unit,
    vm: MemoryViewModel = viewModel()
) {
    val memories by vm.memories.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var titleInput by remember { mutableStateOf("") }
    var titleInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(settings.userTitle) {
        if (!titleInitialized) {
            titleInput = settings.userTitle
            titleInitialized = true
        }
    }

    var editor by remember { mutableStateOf<MemoryEditorState?>(null) }
    var deleteTarget by remember { mutableStateOf<MemoryEntity?>(null) }
    var showClearAll by remember { mutableStateOf(false) }

    LaunchedEffect(vm.message) {
        val text = vm.message
        if (text != null) {
            snackbarHostState.showSnackbar(text)
            vm.consumeMessage()
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(Modifier.weight(1f)) {
                        Text("记忆", style = MaterialTheme.typography.headlineLarge)
                        Text(
                            "长期记忆会以 Markdown 注入每次对话",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconBubble(
                        icon = Icons.Rounded.Psychology,
                        size = 46,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        container = MaterialTheme.colorScheme.primaryContainer
                    )
                }
            }

            item(key = "title_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("你的称呼", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = titleInput,
                            onValueChange = { titleInput = it },
                            placeholder = { Text("朋友") },
                            singleLine = true,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { vm.updateTitle(titleInput) },
                            shape = AppShapes.pill
                        ) { Text("保存称呼") }
                    }
                }
            }

            item(key = "memory_header") {
                SectionHeader(
                    title = "长期记忆（Markdown）",
                    actionLabel = "从最近对话整理",
                    onAction = { vm.summarizeLatest() }
                )
            }

            if (vm.busy) {
                item(key = "busy") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在阅读最近对话并整理记忆…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (memories.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "还没有长期记忆",
                        body = "聊过几轮后我会自动总结你的偏好和重要事项，也可以点右上角“从最近对话整理”，或手动添加一条笔记。"
                    )
                }
            } else {
                items(memories, key = { "memory_${it.id}" }) { memory ->
                    MemoryCard(
                        memory = memory,
                        onEdit = { editor = MemoryEditorState(memory.id, memory.title, memory.content) },
                        onDelete = { deleteTarget = memory }
                    )
                }
            }

            item(key = "actions") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = { editor = MemoryEditorState() },
                        shape = AppShapes.pill,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("添加笔记")
                    }
                    if (memories.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { showClearAll = true },
                            shape = AppShapes.pill,
                            modifier = Modifier.weight(1f)
                        ) { Text("清空记忆") }
                    }
                }
            }

            item(key = "hint") {
                Text(
                    "记忆每积累约 6 条新消息会自动重新总结一次；对话时我会自然读取这些内容，不会主动提起“记忆库”。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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

    editor?.let { state ->
        var title by remember(state) { mutableStateOf(state.title) }
        var content by remember(state) { mutableStateOf(state.content) }
        AlertDialog(
            onDismissRequest = { editor = null },
            shape = AppShapes.card,
            title = {
                Text(if (state.id == null) "添加记忆笔记" else "编辑记忆", style = MaterialTheme.typography.headlineSmall)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("标题") },
                        singleLine = true,
                        shape = AppShapes.field,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("内容（支持 Markdown）") },
                        minLines = 5,
                        maxLines = 10,
                        shape = AppShapes.field,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (state.id == null) vm.addNote(title, content)
                        else vm.updateNote(state.id, title, content)
                        editor = null
                    },
                    shape = AppShapes.pill
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editor = null }, shape = AppShapes.pill) { Text("取消") }
            }
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "删除这条记忆？",
            message = "“${target.title}”会从长期记忆中移除。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                vm.deleteNote(target.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }

    if (showClearAll) {
        ConfirmDialog(
            title = "清空全部长期记忆？",
            message = "所有自动总结和手动添加的记忆都会被删除，用户称呼会保留。",
            confirmLabel = "清空",
            destructive = true,
            onConfirm = {
                vm.clearAll()
                showClearAll = false
            },
            onDismiss = { showClearAll = false }
        )
    }
}

@Composable
private fun MemoryCard(
    memory: MemoryEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    ExpressiveCard(shape = AppShapes.cardSmall) {
        Column(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(memory.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "更新于 ${Formatters.relativeTime(memory.updatedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = "编辑记忆", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除记忆", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                memory.content,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(end = 10.dp)
            )
        }
    }
}
