package com.personal.aiassistant.feature.memory

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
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
import com.personal.aiassistant.ui.components.EmptyHint
import com.personal.aiassistant.ui.components.LoadingRow
import com.personal.aiassistant.ui.components.PrimaryButton
import com.personal.aiassistant.ui.components.SecondaryButton
import com.personal.aiassistant.ui.components.SectionLabel
import com.personal.aiassistant.ui.components.UiCard
import com.personal.aiassistant.ui.util.Formatters
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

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

@Composable
fun MemoryScreen(
    onBack: () -> Unit,
    vm: MemoryViewModel = viewModel()
) {
    val memories by vm.memories.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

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

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MiuixTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SmallTopAppBar(
                title = "记忆",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    Text(
                        text = if (vm.busy) "整理中…" else "从最近对话整理",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .clickable(enabled = !vm.busy) { vm.summarizeLatest() }
                    )
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            vm.message?.let { message ->
                item(key = "message") {
                    UiCard(
                        color = MiuixTheme.colorScheme.tertiaryContainer,
                        contentPadding = 12.dp,
                        onClick = { vm.consumeMessage() }
                    ) {
                        Text(
                            message,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            item(key = "title_card") {
                UiCard(modifier = Modifier.fillMaxWidth()) {
                    Text("你的称呼", style = MiuixTheme.textStyles.title3, color = MiuixTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = "怎么称呼你",
                        useLabelAsPlaceholder = true,
                        singleLine = true
                    )
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton(
                        text = "保存称呼",
                        onClick = { vm.updateTitle(titleInput) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "mem_header") { SectionLabel("长期记忆（Markdown）") }

            if (vm.busy) {
                item(key = "busy") {
                    LoadingRow(text = "正在阅读最近对话并整理记忆…")
                }
            }

            if (memories.isEmpty()) {
                item(key = "empty") {
                    EmptyHint(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "还没有长期记忆",
                        body = "聊过几轮后我会自动总结你的偏好和重要事项，也可以让助理“记住……”或点右上角从最近对话整理。"
                    )
                }
            } else {
                items(memories, key = { "memory_${it.id}" }) { memory ->
                    UiCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    memory.title,
                                    style = MiuixTheme.textStyles.title3,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    "更新于 ${Formatters.relativeTime(memory.updatedAt)}",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            IconButton(onClick = { editor = MemoryEditorState(memory.id, memory.title, memory.content) }) {
                                Icon(
                                    Icons.Rounded.Edit,
                                    contentDescription = "编辑记忆",
                                    tint = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(onClick = { deleteTarget = memory }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除记忆",
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            memory.content,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                    }
                }
            }

            item(key = "actions") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(
                        text = "添加笔记",
                        onClick = { editor = MemoryEditorState() },
                        modifier = Modifier.weight(1f)
                    )
                    if (memories.isNotEmpty()) {
                        SecondaryButton(
                            text = "清空记忆",
                            onClick = { showClearAll = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item(key = "hint") {
                Text(
                    "每积累约 4 条新消息会自动重新总结一次；聊天时我会自然读取这些内容，不会主动提起“记忆库”。",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }

    editor?.let { state ->
        val showState = remember(state) { mutableStateOf(true) }
        var title by remember(state) { mutableStateOf(state.title) }
        var content by remember(state) { mutableStateOf(state.content) }
        SuperDialog(
            show = showState,
            title = if (state.id == null) "添加记忆笔记" else "编辑记忆",
            onDismissRequest = { editor = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "标题",
                    useLabelAsPlaceholder = true,
                    singleLine = true
                )
                TextField(
                    value = content,
                    onValueChange = { content = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "内容（支持 Markdown）",
                    minLines = 5,
                    maxLines = 10
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(
                        text = "取消",
                        onClick = { editor = null },
                        modifier = Modifier.weight(1f)
                    )
                    PrimaryButton(
                        text = "保存",
                        onClick = {
                            if (state.id == null) vm.addNote(title, content)
                            else vm.updateNote(state.id, title, content)
                            editor = null
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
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
