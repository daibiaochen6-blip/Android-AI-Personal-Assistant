package com.personal.aiassistant.feature.tools

import android.app.Application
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
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.proactive.workers.CalendarCheckWorker
import com.personal.aiassistant.agent.proactive.workers.EmailCheckWorker
import com.personal.aiassistant.agent.proactive.workers.ReminderCheckWorker
import com.personal.aiassistant.agent.proactive.workers.WatchCheckWorker
import com.personal.aiassistant.agent.proactive.workers.WatchWorker
import com.personal.aiassistant.agent.tools.AgentTool
import com.personal.aiassistant.agent.tools.ToolCategory
import com.personal.aiassistant.ui.components.IconBadge
import com.personal.aiassistant.ui.components.UiBadge
import com.personal.aiassistant.ui.components.UiCard
import com.personal.aiassistant.ui.util.Formatters
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

class ToolsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AssistantApplication).container

    val tools: List<AgentTool> = container.toolRegistry.all()
    val plugins = container.toolRegistry.plugins()

    val pendingCount = container.database.pendingActionDao().observeAllPending()
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val runs = container.database.workerRunDao().observeRecent(8)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

private fun categoryIcon(category: ToolCategory): ImageVector = when (category) {
    ToolCategory.REMINDER -> Icons.Rounded.NotificationsActive
    ToolCategory.CALENDAR -> Icons.Rounded.CalendarMonth
    ToolCategory.SEARCH -> Icons.Rounded.Search
    ToolCategory.EMAIL -> Icons.Rounded.Email
    ToolCategory.TIME -> Icons.Rounded.Schedule
    ToolCategory.WATCH -> Icons.Rounded.Visibility
}

private fun categoryLabel(category: ToolCategory): String = when (category) {
    ToolCategory.REMINDER -> "提醒"
    ToolCategory.CALENDAR -> "日历"
    ToolCategory.SEARCH -> "联网"
    ToolCategory.EMAIL -> "邮箱"
    ToolCategory.TIME -> "时间"
    ToolCategory.WATCH -> "主动关注"
}

private fun workerLabel(name: String): String = when (name) {
    ReminderCheckWorker.WORK_NAME -> "提醒补漏检查"
    CalendarCheckWorker.WORK_NAME -> "日历临期检查"
    EmailCheckWorker.WORK_NAME -> "邮箱检查"
    WatchCheckWorker.WORK_NAME -> "主动关注巡检"
    WatchWorker.WORK_NAME -> "主动关注执行"
    else -> name.replace('_', ' ')
}

@Composable
fun ToolsScreen(
    onBack: () -> Unit,
    vm: ToolsViewModel = viewModel()
) {
    val runs by vm.runs.collectAsStateWithLifecycle()
    val pendingCount by vm.pendingCount.collectAsStateWithLifecycle()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MiuixTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SmallTopAppBar(
                title = "工具与后台",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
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
            item(key = "summary") {
                UiCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "共 ${vm.tools.size} 个工具：只读 ${vm.tools.count { !it.requiresConfirmation }} 个，需要确认 ${vm.tools.count { it.requiresConfirmation }} 个。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                    if (pendingCount > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "有 $pendingCount 个写操作正在聊天中等待你确认。",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "写操作只能先生成确认卡片，模型无法绕过确认直接执行。后台模式只提供只读工具。",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }

            item(key = "tools_title") {
                Text(
                    "已注册工具",
                    style = MiuixTheme.textStyles.subtitle,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }
            items(vm.tools, key = { "tool_${it.name}" }) { tool ->
                ToolCard(tool)
            }

            item(key = "plugins") {
                UiCard(modifier = Modifier.fillMaxWidth()) {
                    Text("插件扩展", style = MiuixTheme.textStyles.title3, color = MiuixTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "支持 ToolPlugin 注册第三方工具，并预留了 EmailPushWatcher（Gmail 推送 / IMAP IDLE）接口。当前" +
                            if (vm.plugins.isEmpty()) "尚未安装插件。" else "已加载 ${vm.plugins.size} 个插件。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                }
            }

            item(key = "workers_title") {
                Text(
                    "后台运行记录",
                    style = MiuixTheme.textStyles.subtitle,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }
            if (runs.isEmpty()) {
                item(key = "workers_empty") {
                    UiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                        Text(
                            "还没有运行记录。提醒补漏、日历和关注巡检已通过 WorkManager 调度。",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            } else {
                items(runs, key = { "run_${it.id}" }) { run ->
                    UiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (run.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (run.success) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackgroundVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(workerLabel(run.workerName), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurface)
                                Text(
                                    run.message,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                Formatters.relativeTime(run.finishedAt),
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolCard(tool: AgentTool) {
    UiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = categoryIcon(tool.category),
                size = 38.dp,
                tint = if (tool.requiresConfirmation) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceSecondary,
                container = if (tool.requiresConfirmation) MiuixTheme.colorScheme.tertiaryContainer else MiuixTheme.colorScheme.secondaryContainer
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    tool.name,
                    style = MiuixTheme.textStyles.title4,
                    fontFamily = FontFamily.Monospace,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    categoryLabel(tool.category),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            UiBadge(
                text = if (tool.requiresConfirmation) "需确认" else "只读",
                active = tool.requiresConfirmation
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            tool.description,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}
