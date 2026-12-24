package com.personal.aiassistant.feature.tools

import android.app.Application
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.personal.aiassistant.agent.tools.AgentTool
import com.personal.aiassistant.agent.tools.ToolCategory
import com.personal.aiassistant.agent.proactive.workers.CalendarCheckWorker
import com.personal.aiassistant.agent.proactive.workers.EmailCheckWorker
import com.personal.aiassistant.agent.proactive.workers.ReminderCheckWorker
import com.personal.aiassistant.agent.proactive.workers.WatchCheckWorker
import com.personal.aiassistant.agent.proactive.workers.WatchWorker
import com.personal.aiassistant.ui.components.ExpressiveCard
import com.personal.aiassistant.ui.components.IconBubble
import com.personal.aiassistant.ui.components.PillBadge
import com.personal.aiassistant.ui.components.SectionHeader
import com.personal.aiassistant.ui.theme.AppShapes
import com.personal.aiassistant.ui.util.Formatters
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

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
fun ToolsScreen(vm: ToolsViewModel = viewModel()) {
    val pendingCount by vm.pendingCount.collectAsStateWithLifecycle()
    val runs by vm.runs.collectAsStateWithLifecycle()
    val readOnlyCount = vm.tools.count { !it.requiresConfirmation }
    val confirmCount = vm.tools.count { it.requiresConfirmation }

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
                    Text("工具", style = MaterialTheme.typography.displayMedium)
                    Text(
                        "助理可以调用的统一工具注册表",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconBubble(
                    icon = Icons.Rounded.Build,
                    size = 52,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    container = MaterialTheme.colorScheme.primaryContainer
                )
            }
        }

        item(key = "stats") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard("${vm.tools.size}", "个工具", Modifier.weight(1f))
                StatCard("$readOnlyCount", "只读工具", Modifier.weight(1f))
                StatCard("$confirmCount", "需确认", Modifier.weight(1f))
            }
        }

        if (pendingCount > 0) {
            item(key = "pending") {
                ExpressiveCard(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = AppShapes.cardSmall
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "有 $pendingCount 个写操作正在聊天中等待你确认。",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        item(key = "registry_header") {
            SectionHeader("工具注册表")
        }
        items(vm.tools, key = { "tool_${it.name}" }) { tool ->
            ToolCard(tool)
        }

        item(key = "plugins_header") {
            SectionHeader("插件与扩展点")
        }
        item(key = "plugins") {
            ExpressiveCard(shape = AppShapes.card) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(icon = Icons.Rounded.Extension, size = 42)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("ToolPlugin 接口", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "第三方工具可以实现 ToolPlugin 并注册进 ToolRegistry；" +
                                    "EmailPushWatcher 已预留 Gmail 推送 / IMAP IDLE 的事件监听接口。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    PillBadge(
                        text = if (vm.plugins.isEmpty()) "尚未安装插件" else "已加载 ${vm.plugins.size} 个插件",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "workers_header") {
            SectionHeader("后台任务")
        }
        if (runs.isEmpty()) {
            item(key = "workers_empty") {
                ExpressiveCard(shape = AppShapes.cardSmall) {
                    Text(
                        "还没有后台任务运行记录。提醒补漏、日历和邮箱检查已通过 WorkManager 调度。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(runs, key = { "run_${it.id}" }) { run ->
                Surface(
                    shape = AppShapes.chip,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (run.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (run.success) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                workerLabel(run.workerName),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                run.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            Formatters.relativeTime(run.finishedAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item(key = "safety") {
            ExpressiveCard(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = AppShapes.card
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("人工确认关卡", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "模型只能“请求”调用写工具。Agent 循环会把它保存为待确认操作并暂停，只有你在聊天中点击“确认执行”后才会真正执行；" +
                            "点击“取消”则把拒绝结果回传给模型，不会进行任何修改。",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    ExpressiveCard(modifier = modifier, shape = AppShapes.cardSmall) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ToolCard(tool: AgentTool) {
    ExpressiveCard(shape = AppShapes.cardSmall) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(
                    icon = categoryIcon(tool.category),
                    size = 42,
                    tint = if (tool.requiresConfirmation) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onSecondaryContainer,
                    container = if (tool.requiresConfirmation) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        tool.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        categoryLabel(tool.category),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                PillBadge(
                    text = if (tool.requiresConfirmation) "需确认" else "只读",
                    containerColor = if (tool.requiresConfirmation) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (tool.requiresConfirmation) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                tool.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
