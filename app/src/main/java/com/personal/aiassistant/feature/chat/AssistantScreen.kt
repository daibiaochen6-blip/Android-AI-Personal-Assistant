package com.personal.aiassistant.feature.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.aiassistant.core.database.ConversationEntity
import com.personal.aiassistant.core.database.ReminderEntity
import com.personal.aiassistant.domain.ReminderRepeat
import com.personal.aiassistant.ui.components.ConfirmDialog
import com.personal.aiassistant.ui.components.EmptyState
import com.personal.aiassistant.ui.components.ExpressiveCard
import com.personal.aiassistant.ui.components.GradientHero
import com.personal.aiassistant.ui.components.IconBubble
import com.personal.aiassistant.ui.components.PillBadge
import com.personal.aiassistant.ui.components.SectionHeader
import com.personal.aiassistant.ui.components.StatusPill
import com.personal.aiassistant.ui.theme.AppShapes
import com.personal.aiassistant.ui.util.Formatters
import java.time.LocalDate

private val quickPrompts = listOf(
    "Remind me tomorrow at 9:00 to plan my day",
    "What's on my calendar today?",
    "Search the web for today's AI news",
    "List my reminders"
)

@Composable
fun AssistantScreen(
    onOpenChat: (Long, String) -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenSettings: () -> Unit,
    vm: AssistantViewModel = viewModel()
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val reminders by vm.activeReminders.collectAsStateWithLifecycle()
    val pending by vm.pendingActions.collectAsStateWithLifecycle()
    val runs by vm.workerRuns.collectAsStateWithLifecycle()
    var deleteTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    val today = LocalDate.now()

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = Formatters.greeting() + ",",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Your assistant",
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                IconBubble(
                    icon = Icons.Rounded.AutoAwesome,
                    size = 52,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    container = MaterialTheme.colorScheme.primary
                )
            }
        }

        item(key = "hero") {
            GradientHero {
                Column {
                    Text(
                        text = "A proactive copilot\nthat lives on your phone",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Local-first · Your own API key · Confirms before writing",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { vm.createConversation { id -> onOpenChat(id, "") } },
                            shape = AppShapes.pill,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New chat", fontWeight = FontWeight.SemiBold)
                        }
                        FilledTonalButton(
                            onClick = onOpenCalendar,
                            shape = AppShapes.pill,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color.White.copy(alpha = 0.22f),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reminders")
                        }
                    }
                }
            }
        }

        item(key = "quick") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Try asking",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickPrompts.forEach { prompt ->
                        Surface(
                            onClick = { vm.createConversation { id -> onOpenChat(id, prompt) } },
                            shape = AppShapes.pill,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        item(key = "status") {
            ExpressiveCard(onClick = onOpenSettings, shape = AppShapes.card) {
                Column(Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Proactive engine", style = MaterialTheme.typography.titleMedium)
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            active = vm.notificationsEnabled,
                            activeText = "Notifications on",
                            inactiveText = "Notifications blocked"
                        )
                        StatusPill(
                            active = vm.exactAlarmsAllowed,
                            activeText = "Exact alarms",
                            inactiveText = "Inexact alarms"
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    val lastRun = runs.firstOrNull()
                    Text(
                        text = if (lastRun == null) "Background checks scheduled via WorkManager."
                        else "Last check: ${lastRun.workerName.replace('_', ' ')} · ${Formatters.relativeTime(lastRun.finishedAt)} — ${lastRun.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (pending.isNotEmpty()) {
            item(key = "pending_header") {
                SectionHeader("Waiting for you")
            }
            items(pending, key = { "approval_${it.id}" }) { action ->
                ExpressiveCard(
                    onClick = { onOpenChat(action.conversationId, "") },
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = AppShapes.card
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Confirm: ${action.toolName.replace('_', ' ')}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                action.preview.replace("\n", " · "),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                    }
                }
            }
        }

        item(key = "today_header") {
            SectionHeader(
                title = "Today · ${Formatters.date(today)}",
                actionLabel = "Calendar",
                onAction = onOpenCalendar
            )
        }
        item(key = "today") {
            when {
                !vm.calendarPermission -> ExpressiveCard {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBubble(
                            icon = Icons.Rounded.CalendarMonth,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            container = MaterialTheme.colorScheme.secondaryContainer
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Connect your calendar", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "See today's events and let the assistant plan around them.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(onClick = onOpenCalendar, shape = AppShapes.pill) {
                            Text("Open")
                        }
                    }
                }
                vm.todayEvents.isEmpty() -> ExpressiveCard {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBubble(
                            icon = Icons.Rounded.Event,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            container = MaterialTheme.colorScheme.secondaryContainer
                        )
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Clear schedule", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "No events today. Ask me to add one.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.todayEvents.take(4).forEach { event ->
                        ExpressiveCard(shape = AppShapes.cardSmall) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.width(62.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = if (event.allDay) "All day" else Formatters.time(event.startMillis),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (!event.allDay) {
                                        Text(
                                            text = Formatters.time(event.endMillis),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        event.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (event.location.isNotBlank()) {
                                        Text(
                                            event.location,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "reminders_header") {
            SectionHeader(
                title = "Upcoming reminders",
                actionLabel = "Manage",
                onAction = onOpenCalendar
            )
        }
        item(key = "reminders") {
            if (reminders.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.Schedule,
                    title = "No reminders scheduled",
                    body = "Ask: \"Remind me to call mom at 18:30\". Reminders fire even when the app is closed."
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reminders.take(4).forEach { reminder ->
                        ReminderSummaryRow(reminder)
                    }
                }
            }
        }

        item(key = "chats_header") {
            SectionHeader(title = "Recent chats")
        }
        item(key = "chats") {
            if (conversations.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.ChatBubbleOutline,
                    title = "No conversations yet",
                    body = "Start a chat and try asking the assistant to schedule something."
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    conversations.take(6).forEach { conversation ->
                        ExpressiveCard(
                            onClick = { onOpenChat(conversation.id, "") },
                            shape = AppShapes.cardSmall
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconBubble(
                                    icon = Icons.Rounded.ChatBubbleOutline,
                                    size = 40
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
                                IconButton(onClick = { deleteTarget = conversation }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete conversation",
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

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "Delete conversation?",
            message = "\"${target.title}\" and its messages will be removed from this device.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                vm.deleteConversation(target.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
private fun ReminderSummaryRow(reminder: ReminderEntity) {
    ExpressiveCard(shape = AppShapes.cardSmall) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBubble(
                icon = Icons.Rounded.NotificationsActive,
                size = 40,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                container = MaterialTheme.colorScheme.primaryContainer
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    reminder.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    Formatters.dateTime(reminder.nextTriggerAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (reminder.repeatRule != ReminderRepeat.NONE) {
                PillBadge(reminder.repeatRule.lowercase())
            }
        }
    }
}
