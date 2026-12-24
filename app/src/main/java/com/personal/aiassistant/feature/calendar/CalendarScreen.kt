package com.personal.aiassistant.feature.calendar

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.aiassistant.agent.proactive.triggers.CalendarEventWatcher
import com.personal.aiassistant.core.database.ReminderEntity
import com.personal.aiassistant.domain.CalendarEvent
import com.personal.aiassistant.domain.ReminderRepeat
import com.personal.aiassistant.domain.ReminderStatus
import com.personal.aiassistant.ui.components.ConfirmDialog
import com.personal.aiassistant.ui.components.EmptyHint
import com.personal.aiassistant.ui.components.IconBadge
import com.personal.aiassistant.ui.components.PrimaryButton
import com.personal.aiassistant.ui.components.SecondaryButton
import com.personal.aiassistant.ui.components.SectionLabel
import com.personal.aiassistant.ui.components.UiBadge
import com.personal.aiassistant.ui.components.UiCard
import com.personal.aiassistant.ui.components.UiChip
import com.personal.aiassistant.ui.theme.AppShapes
import com.personal.aiassistant.ui.util.Formatters
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val timeParser = DateTimeFormatter.ofPattern("H:mm")

private data class EventDraft(
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val location: String,
    val description: String,
    val conflicts: List<CalendarEvent>
)

private fun parseTimeOrNull(text: String): LocalTime? =
    runCatching { LocalTime.parse(text.trim(), timeParser) }.getOrNull()

@Composable
fun CalendarScreen(vm: CalendarViewModel = viewModel()) {
    val context = LocalContext.current
    val reminders by vm.reminders.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.refreshPermissionsAndStatus() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshPermissionsAndStatus() }

    DisposableEffect(vm.hasReadPermission) {
        val watcher = CalendarEventWatcher(context) { vm.refreshPermissionsAndStatus() }
        if (vm.hasReadPermission) watcher.start()
        onDispose { watcher.stop() }
    }

    LaunchedEffect(vm.message) {
        val text = vm.message
        if (text != null) {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            vm.clearMessage()
        }
    }

    var showEventDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var eventDraft by remember { mutableStateOf<EventDraft?>(null) }
    var deleteEventTarget by remember { mutableStateOf<CalendarEvent?>(null) }
    var deleteReminderTarget by remember { mutableStateOf<ReminderEntity?>(null) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MiuixTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(title = "日程", largeTitle = "日程")
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!vm.hasReadPermission) {
                item(key = "permission") {
                    UiCard(color = MiuixTheme.colorScheme.tertiaryContainer) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            IconBadge(icon = Icons.Rounded.CalendarMonth, size = 56.dp)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "接入你的日历",
                                style = MiuixTheme.textStyles.headline2,
                                color = MiuixTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "读取和写入都走系统日历，数据只留在本机。助理可以看今日安排、帮你建日程，写入前一定先问你。",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onTertiaryContainer,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(14.dp))
                            PrimaryButton(
                                text = "授予日历权限",
                                onClick = {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.READ_CALENDAR,
                                            Manifest.permission.WRITE_CALENDAR
                                        )
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            } else {
                if (!vm.notificationsEnabled || !vm.exactAlarmsAllowed) {
                    item(key = "warnings") {
                        UiCard(color = MiuixTheme.colorScheme.secondaryContainer) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconBadge(
                                    icon = Icons.Rounded.NotificationsActive,
                                    size = 36.dp,
                                    tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                                    container = Color.Transparent
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "提醒可能不准时",
                                        style = MiuixTheme.textStyles.title4,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "通知或精确闹钟权限未开启，去“我的”里一键修复。",
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "week_strip") {
                    UiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 8.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val today = LocalDate.now()
                            vm.weekDays().forEach { day ->
                                val selected = day == vm.selectedDate
                                val isToday = day == today
                                val hasEvents = vm.eventsOn(day).isNotEmpty()
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { vm.selectDate(day) }
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        Formatters.weekdayShort(day),
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = if (selected) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) MiuixTheme.colorScheme.primary
                                                else Color.Transparent
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            Formatters.dayNumber(day),
                                            style = MiuixTheme.textStyles.title3,
                                            fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) MiuixTheme.colorScheme.onPrimary
                                            else if (isToday) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.onBackground
                                        )
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (hasEvents) MiuixTheme.colorScheme.primary else Color.Transparent
                                            )
                                    ) {}
                                }
                            }
                        }
                    }
                }

                item(key = "day_section") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val label = if (vm.selectedDate == LocalDate.now()) "今天" else Formatters.longDate(vm.selectedDate)
                        Text(
                            label,
                            style = MiuixTheme.textStyles.title2,
                            color = MiuixTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        SecondaryButton(text = "+ 新建日程", onClick = { showEventDialog = true })
                    }
                }

                val dayEvents = vm.eventsOn(vm.selectedDate)
                if (dayEvents.isEmpty()) {
                    item(key = "day_empty") {
                        EmptyHint(
                            icon = Icons.Rounded.Event,
                            title = "这一天没有日程",
                            body = "点“新建日程”，或者直接对助理说：“明天 12:30 帮我约和 Sam 吃午饭”。"
                        )
                    }
                } else {
                    items(dayEvents, key = { "event_${it.id}_${it.startMillis}" }) { event ->
                        EventCard(event = event, onDelete = { deleteEventTarget = event })
                    }
                }
            }

            item(key = "reminders_section") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "提醒",
                        style = MiuixTheme.textStyles.title2,
                        color = MiuixTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    SecondaryButton(text = "+ 新建提醒", onClick = { showReminderDialog = true })
                }
            }

            if (reminders.isEmpty()) {
                item(key = "reminders_empty") {
                    EmptyHint(
                        icon = Icons.Rounded.Schedule,
                        title = "还没有提醒",
                        body = "到点会响铃通知，即使应用被划掉也会尽量叫醒你。"
                    )
                }
            } else {
                items(reminders, key = { "reminder_${it.id}" }) { reminder ->
                    ReminderCard(
                        reminder = reminder,
                        onComplete = { vm.completeReminder(reminder.id) },
                        onDelete = { deleteReminderTarget = reminder }
                    )
                }
            }
        }
    }

    if (showEventDialog) {
        EventFormDialog(
            date = vm.selectedDate,
            onDismiss = { showEventDialog = false },
            onReview = { title, location, description, startTime, endTime ->
                val zone = ZoneId.systemDefault()
                val start = LocalDateTime.of(vm.selectedDate, startTime).atZone(zone).toInstant().toEpochMilli()
                val end = LocalDateTime.of(vm.selectedDate, endTime).atZone(zone).toInstant().toEpochMilli()
                showEventDialog = false
                if (!vm.hasReadPermission) {
                    eventDraft = EventDraft(title, start, end, location, description, emptyList())
                } else {
                    vm.checkConflicts(start, end) { conflicts ->
                        eventDraft = EventDraft(title, start, end, location, description, conflicts)
                    }
                }
            }
        )
    }

    if (showReminderDialog) {
        ReminderFormDialog(
            initialDate = if (vm.selectedDate >= LocalDate.now()) vm.selectedDate else LocalDate.now(),
            onDismiss = { showReminderDialog = false },
            onSubmit = { title, notes, date, time, repeat ->
                val zone = ZoneId.systemDefault()
                val triggerAt = LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli()
                vm.createReminder(title, notes, triggerAt, repeat)
                showReminderDialog = false
            }
        )
    }

    eventDraft?.let { draft ->
        val conflictText = if (draft.conflicts.isEmpty()) "时间不冲突"
        else "注意：和「" + draft.conflicts.joinToString("、") { it.title } + "」时间重叠"
        ConfirmDialog(
            title = "添加这个日程？",
            message = "${draft.title}\n${Formatters.date(vm.selectedDate)} ${Formatters.time(draft.startMillis)}–${Formatters.time(draft.endMillis)}" +
                (if (draft.location.isNotBlank()) "\n地点：${draft.location}" else "") +
                (if (draft.description.isNotBlank()) "\n备注：${draft.description}" else "") +
                "\n$conflictText",
            confirmLabel = "添加到日历",
            dismissLabel = "再改改",
            onConfirm = {
                val current = draft
                eventDraft = null
                vm.createEvent(
                    title = current.title,
                    startMillis = current.startMillis,
                    endMillis = current.endMillis,
                    location = current.location,
                    description = current.description,
                    onDone = {}
                )
            },
            onDismiss = { eventDraft = null }
        )
    }

    deleteEventTarget?.let { target ->
        ConfirmDialog(
            title = "删除日程？",
            message = "“${target.title}”将从设备日历中删除。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                vm.deleteEvent(target.id)
                deleteEventTarget = null
            },
            onDismiss = { deleteEventTarget = null }
        )
    }

    deleteReminderTarget?.let { target ->
        ConfirmDialog(
            title = "删除提醒？",
            message = "“${target.title}”及其已安排的闹钟都会被删除。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                vm.deleteReminder(target.id)
                deleteReminderTarget = null
            },
            onDismiss = { deleteReminderTarget = null }
        )
    }
}

@Composable
private fun EventCard(event: CalendarEvent, onDelete: () -> Unit) {
    UiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier.width(58.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    if (event.allDay) "全天" else Formatters.time(event.startMillis),
                    style = MiuixTheme.textStyles.title3,
                    color = MiuixTheme.colorScheme.primary
                )
                if (!event.allDay) {
                    Text(
                        Formatters.time(event.endMillis),
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    event.title,
                    style = MiuixTheme.textStyles.title3,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (event.location.isNotBlank()) {
                    Text(
                        event.location,
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (event.description.isNotBlank()) {
                    Text(
                        event.description,
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "删除日程",
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ReminderCard(
    reminder: ReminderEntity,
    onComplete: () -> Unit,
    onDelete: () -> Unit
) {
    val active = reminder.status == ReminderStatus.ACTIVE
    val repeatLabel = when (reminder.repeatRule) {
        ReminderRepeat.DAILY -> "每天"
        ReminderRepeat.WEEKLY -> "每周"
        ReminderRepeat.MONTHLY -> "每月"
        else -> ""
    }
    UiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = Icons.Rounded.Schedule,
                size = 38.dp,
                tint = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                container = if (active) MiuixTheme.colorScheme.tertiaryContainer else MiuixTheme.colorScheme.secondaryContainer
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    reminder.title,
                    style = MiuixTheme.textStyles.title3,
                    color = if (active) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val whenMillis = if (active) reminder.nextTriggerAt else reminder.triggerAt
                Text(
                    Formatters.dateTime(whenMillis),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (repeatLabel.isNotEmpty()) UiBadge(text = repeatLabel, active = false)
                    if (reminder.source == "ai") UiBadge(text = "助理创建")
                    if (!active) {
                        UiBadge(
                            text = if (reminder.status == ReminderStatus.COMPLETED) "已完成" else "已取消",
                            active = false
                        )
                    }
                }
            }
            if (active) {
                IconButton(onClick = onComplete) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "完成提醒",
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "删除提醒",
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun EventFormDialog(
    date: LocalDate,
    onDismiss: () -> Unit,
    onReview: (title: String, location: String, description: String, startTime: LocalTime, endTime: LocalTime) -> Unit
) {
    val showState = remember { mutableStateOf(true) }
    var title by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var startText by remember { mutableStateOf("09:00") }
    var endText by remember { mutableStateOf("10:00") }
    var error by remember { mutableStateOf<String?>(null) }

    SuperDialog(
        show = showState,
        title = "新建日程 · ${Formatters.date(date)}",
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = "标题",
                useLabelAsPlaceholder = true,
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = startText,
                    onValueChange = { startText = it },
                    modifier = Modifier.weight(1f),
                    label = "开始 HH:mm",
                    useLabelAsPlaceholder = true,
                    singleLine = true
                )
                TextField(
                    value = endText,
                    onValueChange = { endText = it },
                    modifier = Modifier.weight(1f),
                    label = "结束 HH:mm",
                    useLabelAsPlaceholder = true,
                    singleLine = true
                )
            }
            TextField(
                value = location,
                onValueChange = { location = it },
                modifier = Modifier.fillMaxWidth(),
                label = "地点（可选）",
                useLabelAsPlaceholder = true,
                singleLine = true
            )
            TextField(
                value = description,
                onValueChange = { description = it },
                modifier = Modifier.fillMaxWidth(),
                label = "备注（可选）",
                useLabelAsPlaceholder = true
            )
            error?.let {
                Text(it, style = MiuixTheme.textStyles.footnote1, color = Color(0xFFE5484D))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(text = "取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                PrimaryButton(
                    text = "下一步",
                    onClick = {
                        val start = parseTimeOrNull(startText)
                        val end = parseTimeOrNull(endText)
                        when {
                            title.isBlank() -> error = "请输入标题。"
                            start == null || end == null -> error = "时间用 24 小时制 HH:mm，例如 09:30。"
                            !end.isAfter(start) -> error = "结束时间要晚于开始时间。"
                            else -> {
                                error = null
                                onReview(title.trim(), location.trim(), description.trim(), start, end)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ReminderFormDialog(
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    onSubmit: (title: String, notes: String, date: LocalDate, time: LocalTime, repeat: String) -> Unit
) {
    val showState = remember { mutableStateOf(true) }
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf(initialDate.toString()) }
    var timeText by remember { mutableStateOf("09:00") }
    var repeat by remember { mutableStateOf(ReminderRepeat.NONE) }
    var error by remember { mutableStateOf<String?>(null) }

    SuperDialog(
        show = showState,
        title = "新建提醒",
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = "提醒我做什么",
                useLabelAsPlaceholder = true,
                singleLine = true
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("今晚 20:00", "明早 9:00", "明天 15:00").forEach { label ->
                    UiChip(
                        text = label,
                        selected = false,
                        onClick = {
                            val now = LocalDateTime.now()
                            val target: LocalDateTime = when (label) {
                                "今晚 20:00" -> {
                                    val today = now.toLocalDate().atTime(20, 0)
                                    if (today.isAfter(now)) today else today.plusDays(1)
                                }
                                "明早 9:00" -> now.toLocalDate().plusDays(1).atTime(9, 0)
                                else -> now.toLocalDate().plusDays(1).atTime(15, 0)
                            }
                            dateText = target.toLocalDate().toString()
                            timeText = String.format("%02d:%02d", target.hour, target.minute)
                        }
                    )
                }
            }
            TextField(
                value = notes,
                onValueChange = { notes = it },
                modifier = Modifier.fillMaxWidth(),
                label = "备注（可选）",
                useLabelAsPlaceholder = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = dateText,
                    onValueChange = { dateText = it },
                    modifier = Modifier.weight(1.25f),
                    label = "日期（如 2026-12-25）",
                    useLabelAsPlaceholder = true,
                    singleLine = true
                )
                TextField(
                    value = timeText,
                    onValueChange = { timeText = it },
                    modifier = Modifier.weight(1f),
                    label = "时间（如 09:00）",
                    useLabelAsPlaceholder = true,
                    singleLine = true
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReminderRepeat.all.forEach { rule ->
                    val label = when (rule) {
                        ReminderRepeat.NONE -> "不重复"
                        ReminderRepeat.DAILY -> "每天"
                        ReminderRepeat.WEEKLY -> "每周"
                        ReminderRepeat.MONTHLY -> "每月"
                        else -> rule
                    }
                    UiChip(text = label, selected = repeat == rule, onClick = { repeat = rule })
                }
            }
            error?.let {
                Text(it, style = MiuixTheme.textStyles.footnote1, color = Color(0xFFE5484D))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(text = "取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                PrimaryButton(
                    text = "创建提醒",
                    onClick = {
                        val date = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
                        val time = parseTimeOrNull(timeText)
                        val zone = ZoneId.systemDefault()
                        when {
                            title.isBlank() -> error = "请输入提醒标题。"
                            date == null -> error = "日期格式应为 YYYY-MM-DD。"
                            time == null -> error = "时间格式应为 HH:mm。"
                            LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli() <= System.currentTimeMillis() ->
                                error = "请选择未来的时间。"
                            else -> {
                                error = null
                                onSubmit(title.trim(), notes.trim(), date, time, repeat)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
