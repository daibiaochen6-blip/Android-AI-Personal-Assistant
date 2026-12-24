package com.personal.aiassistant.feature.inbox

import android.app.Application
import android.widget.Toast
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
import androidx.compose.material.icons.automirrored.rounded.ScheduleSend
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.personal.aiassistant.ui.components.EmptyHint
import com.personal.aiassistant.ui.components.IconBadge
import com.personal.aiassistant.ui.components.PrimaryButton
import com.personal.aiassistant.ui.components.SecondaryButton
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
fun InboxScreen(
    onBack: () -> Unit,
    vm: InboxViewModel = viewModel()
) {
    val runs by vm.emailRuns.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MiuixTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SmallTopAppBar(
                title = "邮箱",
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
            item(key = "status") {
                UiCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(icon = Icons.Rounded.MailOutline, size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("还没连接邮箱", style = MiuixTheme.textStyles.title2, color = MiuixTheme.colorScheme.onSurface)
                            Text(
                                "接口已经留好，Gmail / IMAP 还没接入，所以现在不会读取任何邮件。",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = "立即跑一次后台检查",
                        onClick = {
                            vm.runCheckNow {
                                Toast.makeText(context, "已安排一次后台检查", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "capabilities") {
                UiCard(modifier = Modifier.fillMaxWidth()) {
                    Text("规划中的能力", style = MiuixTheme.textStyles.title3, color = MiuixTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    listOf(
                        "未读邮件摘要：listUnread() 接口就绪，AI 工具会如实提示未配置",
                        "搜索邮件：search() 接口就绪，可接 Gmail 查询或 IMAP 搜索",
                        "会话总结：summarizeThread() 返回邮件供助理总结",
                        "回复草稿：只在本地生成，本版本故意不提供发送功能",
                        "定时检查：每小时后台执行（需联网），结果记录在下方"
                    ).forEach { line ->
                        Row(
                            modifier = Modifier.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text("·", style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(line, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        }
                    }
                }
            }

            item(key = "runs_title") {
                Text(
                    "后台检查记录",
                    style = MiuixTheme.textStyles.subtitle,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                )
            }

            if (runs.isEmpty()) {
                item(key = "runs_empty") {
                    EmptyHint(
                        icon = Icons.AutoMirrored.Rounded.ScheduleSend,
                        title = "还没有检查记录",
                        body = "点上面的按钮可以立刻触发一次，结果会显示在这里。"
                    )
                }
            } else {
                items(runs, key = { it.id }) { run ->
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
                                Text(run.message, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurface)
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
}
