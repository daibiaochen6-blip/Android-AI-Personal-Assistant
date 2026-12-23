package com.personal.aiassistant.feature.inbox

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
import androidx.compose.material.icons.automirrored.rounded.ScheduleSend
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.proactive.workers.EmailCheckWorker
import com.personal.aiassistant.ui.components.EmptyState
import com.personal.aiassistant.ui.components.ExpressiveCard
import com.personal.aiassistant.ui.components.IconBubble
import com.personal.aiassistant.ui.components.PillBadge
import com.personal.aiassistant.ui.components.SectionHeader
import com.personal.aiassistant.ui.theme.AppShapes
import com.personal.aiassistant.ui.util.Formatters
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class InboxViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AssistantApplication
    private val container = app.container

    val emailRuns = container.database.workerRunDao().observeRecent(50)
        .map { runs -> runs.filter { it.workerName == EmailCheckWorker.WORK_NAME } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun runCheckNow(onEnqueued: () -> Unit) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<EmailCheckWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(app).enqueue(request)
        onEnqueued()
    }
}

@Composable
fun InboxScreen(vm: InboxViewModel = viewModel()) {
    val runs by vm.emailRuns.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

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
                        Text("邮箱", style = MaterialTheme.typography.displayMedium)
                        Text(
                            "邮箱服务商接口 · 第一阶段",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconBubble(
                        icon = Icons.Rounded.Email,
                        size = 52,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        container = MaterialTheme.colorScheme.tertiaryContainer
                    )
                }
            }

            item(key = "status") {
                ExpressiveCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = AppShapes.card
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBubble(
                                icon = Icons.Rounded.MailOutline,
                                size = 46,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                container = MaterialTheme.colorScheme.secondaryContainer
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("尚未连接邮箱", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "EmailProvider 接口已经实现，但当前版本还没有接入 Gmail API 或 IMAP 后端。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillBadge(text = "只读设计")
                            PillBadge(
                                text = "绝不自动发送",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = {
                                vm.runCheckNow {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("已通过 WorkManager 安排一次邮箱检查。")
                                    }
                                }
                            },
                            shape = AppShapes.pill
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("立即执行一次后台检查")
                        }
                    }
                }
            }

            item(key = "capabilities_header") {
                SectionHeader("规划中的能力")
            }
            item(key = "capabilities") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CapabilityRow(
                        title = "未读邮件摘要",
                        detail = "Provider 方法 listUnread() 已就绪；AI 工具 list_unread_emails 会如实返回未配置错误。",
                        badge = "接口就绪"
                    )
                    CapabilityRow(
                        title = "搜索邮件",
                        detail = "Provider 方法 search() 已就绪，可接入 Gmail 查询语法或 IMAP 搜索。",
                        badge = "接口就绪"
                    )
                    CapabilityRow(
                        title = "邮件会话总结",
                        detail = "summarizeThread() 返回会话邮件，供助理总结。",
                        badge = "接口就绪"
                    )
                    CapabilityRow(
                        title = "回复草稿",
                        detail = "createReplyDraft() 仅在本地生成草稿；本版本故意没有提供发送接口。",
                        badge = "仅草稿"
                    )
                    CapabilityRow(
                        title = "定时检查重要邮件",
                        detail = "EmailCheckWorker 每小时执行一次（需要联网），并记录每次运行结果。",
                        badge = "后台任务已启用"
                    )
                }
            }

            item(key = "runs_header") {
                SectionHeader("后台邮箱检查记录")
            }
            if (runs.isEmpty()) {
                item(key = "runs_empty") {
                    EmptyState(
                        icon = Icons.AutoMirrored.Rounded.ScheduleSend,
                        title = "还没有检查记录",
                        body = "每小时一次的后台检查会在这里记录结果。也可以点击上方按钮立即触发一次。"
                    )
                }
            } else {
                items(runs, key = { it.id }) { run ->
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
                                Text(run.message, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    Formatters.relativeTime(run.finishedAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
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
}

@Composable
private fun CapabilityRow(title: String, detail: String, badge: String) {
    ExpressiveCard(shape = AppShapes.cardSmall) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                PillBadge(text = badge)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
