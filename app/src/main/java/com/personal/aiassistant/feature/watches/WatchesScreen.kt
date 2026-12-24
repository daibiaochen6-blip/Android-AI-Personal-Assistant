package com.personal.aiassistant.feature.watches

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.personal.aiassistant.core.database.WatchEntity
import com.personal.aiassistant.domain.WatchStatus
import com.personal.aiassistant.ui.components.ConfirmDialog
import com.personal.aiassistant.ui.components.EmptyHint
import com.personal.aiassistant.ui.components.IconBadge
import com.personal.aiassistant.ui.components.ScreenHeader
import com.personal.aiassistant.ui.components.SecondaryButton
import com.personal.aiassistant.ui.components.UiBadge
import com.personal.aiassistant.ui.components.UiCard
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

class WatchesViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AssistantApplication).container

    val watches = container.watchRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun cancel(id: Long) {
        viewModelScope.launch { container.watchRepository.cancel(id) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { container.watchRepository.delete(id) }
    }
}

@Composable
fun WatchesScreen(
    onOpenChat: (Long) -> Unit,
    vm: WatchesViewModel = viewModel()
) {
    val watches by vm.watches.collectAsStateWithLifecycle()
    val active = watches.filter { it.status == WatchStatus.ACTIVE }
    val history = watches.filter { it.status != WatchStatus.ACTIVE }
    var cancelTarget by remember { mutableStateOf<WatchEntity?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            ScreenHeader(
                title = "关注",
                subtitle = "到点自动叫醒你，不用打开应用",
                icon = Icons.Rounded.Visibility
            )
        }

        item(key = "intro") {
            UiCard(color = MiuixTheme.colorScheme.tertiaryContainer) {
                Text(
                    text = "怎么用？在对话里说一句就行",
                    style = MiuixTheme.textStyles.title3,
                    color = MiuixTheme.colorScheme.onTertiaryContainer
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "比如：“帮我关注周六下午 2 点的 AI 大会，地点在会展中心，到点提醒我并介绍一下内容。”\n" +
                        "确认后我会在后台等待：到点先发通知，再用模型补充活动介绍。关注期间会显示一条实况提醒。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onTertiaryContainer
                )
            }
        }

        if (active.isEmpty()) {
            item(key = "empty") {
                EmptyHint(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "还没有正在关注的事",
                    body = "去“对话”里让我关注一个活动、一场直播或一件事，到时间我会主动提醒你。"
                )
            }
        } else {
            items(active, key = { "watch_${it.id}" }) { watch ->
                WatchCard(
                    watch = watch,
                    onOpenChat = { watch.conversationId?.let(onOpenChat) },
                    onCancel = { cancelTarget = watch }
                )
            }
        }

        if (history.isNotEmpty()) {
            item(key = "history_title") {
                Text(
                    text = "已结束的关注",
                    style = MiuixTheme.textStyles.subtitle,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                )
            }
            items(history, key = { "history_${it.id}" }) { watch ->
                WatchCard(
                    watch = watch,
                    onOpenChat = { watch.conversationId?.let(onOpenChat) },
                    onCancel = { cancelTarget = watch }
                )
            }
        }
    }

    cancelTarget?.let { target ->
        ConfirmDialog(
            title = "取消关注？",
            message = "“${target.topic}”之后不会再主动提醒你，实况通知也会移除。",
            confirmLabel = "取消关注",
            dismissLabel = "保留",
            destructive = true,
            onConfirm = {
                vm.cancel(target.id)
                cancelTarget = null
            },
            onDismiss = { cancelTarget = null }
        )
    }
}

@Composable
private fun WatchCard(
    watch: WatchEntity,
    onOpenChat: () -> Unit,
    onCancel: () -> Unit
) {
    val active = watch.status == WatchStatus.ACTIVE
    UiCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = Icons.Rounded.NotificationsActive,
                size = 40.dp,
                tint = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackgroundVariant,
                container = if (active) MiuixTheme.colorScheme.tertiaryContainer else MiuixTheme.colorScheme.secondaryContainer
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = watch.topic,
                    style = MiuixTheme.textStyles.title3,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (watch.eventAt != null) {
                    Text(
                        text = com.personal.aiassistant.agent.tools.TimeUtil.format(watch.eventAt),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
            UiBadge(
                text = when (watch.status) {
                    WatchStatus.ACTIVE -> "关注中"
                    WatchStatus.DONE -> "已提醒"
                    else -> "已取消"
                },
                active = active
            )
        }
        if (watch.location.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "地点：${watch.location}",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceSecondary
            )
        }
        if (watch.details.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = watch.details.take(160),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (watch.checkIntervalMinutes > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "每 ${watch.checkIntervalMinutes} 分钟联网看看有没有新消息",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (watch.conversationId != null) {
                SecondaryButton(
                    text = "查看对话",
                    onClick = onOpenChat,
                    modifier = Modifier.weight(1f)
                )
            }
            if (active) {
                SecondaryButton(
                    text = "取消关注",
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
