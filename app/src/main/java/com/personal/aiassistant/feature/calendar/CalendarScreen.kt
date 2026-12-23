package com.personal.aiassistant.feature.calendar

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import com.personal.aiassistant.ui.components.EmptyState
import com.personal.aiassistant.ui.components.ExpressiveCard
import com.personal.aiassistant.ui.components.IconBubble
import com.personal.aiassistant.ui.components.PillBadge
import com.personal.aiassistant.ui.components.SectionHeader
import com.personal.aiassistant.ui.theme.AppShapes
import com.personal.aiassistant.ui.util.Formatters
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(vm: CalendarViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val reminders by vm.reminders.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.refreshPermissionsAndStatus() }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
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
            snackbarHostState.showSnackbar(text)
            vm.clearMessage()
        }
    }

    var showEventSheet by remember { mutableStateOf(false) }
    var showReminderSheet by remember { mutableStateOf(false) }
    var eventDraft by remember { mutableStateOf<EventDraft?>(null) }
    var deleteEventTarget by remember { mutableStateOf<CalendarEvent?>(null) }
    var deleteReminderTarget by remember { mutableStateOf<ReminderEntity?>(null) }

    val eventSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val reminderSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                        Text("Calendar", style = MaterialTheme.typography.displayMedium)
                        Text(
                            "Device calendar · ${ZoneId.systemDefault().id}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconBubble(
                        icon = Icons.Rounded.CalendarMonth,
                        size = 52,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        container = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (!vm.hasReadPermission) {
                item(key = "permission") {
                    ExpressiveCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            IconBubble(
                                icon = Icons.Rounded.CalendarMonth,
                                size = 60,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                container = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                "Bring your calendar in",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Pulse reads and writes events through Android's Calendar Provider. " +
                                    "Everything stays on this device. The assistant can view today's agenda " +
                                    "and propose events, which always need your confirmation.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.READ_CALENDAR,
                                            Manifest.permission.WRITE_CALENDAR
                                        )
                                    )
                                },
                                shape = AppShapes.pill
                            ) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Grant calendar access")
                            }
                        }
                    }
                }
            } else {
                if (!vm.notificationsEnabled) {
                    item(key = "notif_warning") {
                        ExpressiveCard(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            shape = AppShapes.cardSmall
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.NotificationsOff, contentDescription = null)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Notifications are blocked", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Reminders will fire but Android won't show them.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                TextButton(onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            )
                                        }
                                    }
                                }) { Text("Enable") }
                            }
                        }
                    }
                }
                if (!vm.exactAlarmsAllowed) {
                    item(key = "exact_warning") {
                        ExpressiveCard(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            shape = AppShapes.cardSmall
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.TimerOff, contentDescription = null)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Exact alarms are off", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Reminders fall back to inexact alarms and may be delayed by Doze.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                TextButton(onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                            )
                                        }
                                    }
                                }) { Text("Allow") }
                            }
                        }
                    }
                }

                item(key = "week_strip") {
                    ExpressiveCard(shape = AppShapes.card) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 12.dp),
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
                                        .clip(AppShapes.chip)
                                        .clickable { vm.selectDate(day) }
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        Formatters.weekdayShort(day),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Surface(
                                        shape = CircleShape,
                                        color = if (selected) MaterialTheme.colorScheme.primary
                                        else Color.Transparent,
                                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary
                                        else if (isToday) MaterialTheme.colorScheme.tertiary
                                        else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                Formatters.dayNumber(day),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Normal
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    if (hasEvents) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .padding(0.dp)
                                        ) {}
                                        Text(
                                            "•",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Spacer(Modifier.height(15.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "day_header") {
                    val label = if (vm.selectedDate == LocalDate.now()) "Today"
                    else Formatters.longDate(vm.selectedDate)
                    SectionHeader(
                        title = label,
                        actionLabel = "Add event",
                        onAction = { showEventSheet = true }
                    )
                }

                val dayEvents = vm.eventsOn(vm.selectedDate)
                if (dayEvents.isEmpty()) {
                    item(key = "day_empty") {
                        EmptyState(
                            icon = Icons.Rounded.Event,
                            title = "Nothing scheduled",
                            body = "Tap \"Add event\" or ask the assistant: \"Book lunch with Sam tomorrow at 12:30\"."
                        )
                    }
                } else {
                    items(dayEvents, key = { "event_${it.id}_${it.startMillis}" }) { event ->
                        EventCard(
                            event = event,
                            onDelete = { deleteEventTarget = event }
                        )
                    }
                }
            }

            item(key = "reminders_header") {
                SectionHeader(
                    title = "Reminders",
                    actionLabel = "Add reminder",
                    onAction = { showReminderSheet = true }
                )
            }

            if (reminders.isEmpty()) {
                item(key = "reminders_empty") {
                    EmptyState(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "No reminders yet",
                        body = "Reminders use AlarmManager and send a system notification even when the app is closed."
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

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(12.dp)
        )
    }

    if (showEventSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEventSheet = false },
            sheetState = eventSheetState,
            shape = AppShapes.sheet,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            EventForm(
                date = vm.selectedDate,
                onCancel = { showEventSheet = false },
                onReview = { title, location, description, startTime, endTime ->
                    val zone = ZoneId.systemDefault()
                    val start = LocalDateTime.of(vm.selectedDate, startTime).atZone(zone).toInstant().toEpochMilli()
                    val end = LocalDateTime.of(vm.selectedDate, endTime).atZone(zone).toInstant().toEpochMilli()
                    showEventSheet = false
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
    }

    if (showReminderSheet) {
        ModalBottomSheet(
            onDismissRequest = { showReminderSheet = false },
            sheetState = reminderSheetState,
            shape = AppShapes.sheet,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            ReminderForm(
                initialDate = if (vm.selectedDate >= LocalDate.now()) vm.selectedDate else LocalDate.now(),
                onCancel = { showReminderSheet = false },
                onSubmit = { title, notes, date, time, repeat ->
                    val zone = ZoneId.systemDefault()
                    val triggerAt = LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli()
                    vm.createReminder(title, notes, triggerAt, repeat)
                    showReminderSheet = false
                }
            )
        }
    }

    eventDraft?.let { draft ->
        val conflictText = if (draft.conflicts.isEmpty()) "No conflicts found."
        else "⚠ Overlaps with: " + draft.conflicts.joinToString(", ") { it.title }
        AlertDialog(
            onDismissRequest = { eventDraft = null },
            shape = AppShapes.card,
            title = { Text("Add this event?", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(draft.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${Formatters.date(vm.selectedDate)} · ${Formatters.time(draft.startMillis)} – ${Formatters.time(draft.endMillis)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (draft.location.isNotBlank()) {
                        Text("Location: ${draft.location}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (draft.description.isNotBlank()) {
                        Text("Notes: ${draft.description}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        conflictText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (draft.conflicts.isEmpty()) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.error
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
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
                    shape = AppShapes.pill
                ) { Text("Add to calendar") }
            },
            dismissButton = {
                TextButton(onClick = { eventDraft = null }, shape = AppShapes.pill) { Text("Cancel") }
            }
        )
    }

    deleteEventTarget?.let { target ->
        ConfirmDialog(
            title = "Delete event?",
            message = "\"${target.title}\" will be removed from your device calendar.",
            confirmLabel = "Delete",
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
            title = "Delete reminder?",
            message = "\"${target.title}\" and its scheduled alarms will be removed.",
            confirmLabel = "Delete",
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
    ExpressiveCard(shape = AppShapes.cardSmall) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.width(64.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    if (event.allDay) "All day" else Formatters.time(event.startMillis),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (!event.allDay) {
                    Text(
                        Formatters.time(event.endMillis),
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
                    maxLines = 2,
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
                if (event.description.isNotBlank()) {
                    Text(
                        event.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete event",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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
    val container = if (active) MaterialTheme.colorScheme.surfaceContainerLow
    else MaterialTheme.colorScheme.surfaceContainer
    val content = if (active) MaterialTheme.colorScheme.onSurface
    else MaterialTheme.colorScheme.onSurfaceVariant
    ExpressiveCard(shape = AppShapes.cardSmall, containerColor = container, contentColor = content) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBubble(
                icon = Icons.Rounded.Schedule,
                size = 42,
                tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                container = if (active) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    reminder.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val whenMillis = if (active) reminder.nextTriggerAt else reminder.triggerAt
                Text(
                    Formatters.dateTime(whenMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (reminder.repeatRule != ReminderRepeat.NONE) {
                        PillBadge(reminder.repeatRule.lowercase())
                    }
                    if (reminder.source == "ai") {
                        PillBadge(
                            text = "from assistant",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    if (!active) {
                        PillBadge(
                            text = reminder.status.lowercase(),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (active) {
                IconButton(onClick = onComplete) {
                    Icon(Icons.Rounded.Check, contentDescription = "Complete reminder", tint = MaterialTheme.colorScheme.secondary)
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete reminder", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EventForm(
    date: LocalDate,
    onCancel: () -> Unit,
    onReview: (title: String, location: String, description: String, startTime: LocalTime, endTime: LocalTime) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var startText by remember { mutableStateOf("09:00") }
    var endText by remember { mutableStateOf("10:00") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp)
            .navigationBarsPadding()
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("New event · ${Formatters.date(date)}", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Title") },
            singleLine = true,
            shape = AppShapes.field,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = startText,
                onValueChange = { startText = it },
                label = { Text("Start (HH:mm)") },
                singleLine = true,
                shape = AppShapes.field,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = endText,
                onValueChange = { endText = it },
                label = { Text("End (HH:mm)") },
                singleLine = true,
                shape = AppShapes.field,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = location,
            onValueChange = { location = it },
            label = { Text("Location (optional)") },
            singleLine = true,
            shape = AppShapes.field,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Notes (optional)") },
            shape = AppShapes.field,
            modifier = Modifier.fillMaxWidth()
        )
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onCancel, shape = AppShapes.pill, modifier = Modifier.weight(1f)) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    val start = parseTimeOrNull(startText)
                    val end = parseTimeOrNull(endText)
                    when {
                        title.isBlank() -> error = "Please enter a title."
                        start == null || end == null -> error = "Use 24-hour HH:mm format, e.g. 09:30."
                        !end.isAfter(start) -> error = "End time must be after start time."
                        else -> {
                            error = null
                            onReview(title.trim(), location.trim(), description.trim(), start, end)
                        }
                    }
                },
                shape = AppShapes.pill,
                modifier = Modifier.weight(1f)
            ) {
                Text("Review & confirm")
            }
        }
    }
}

@Composable
private fun ReminderForm(
    initialDate: LocalDate,
    onCancel: () -> Unit,
    onSubmit: (title: String, notes: String, date: LocalDate, time: LocalTime, repeat: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf(initialDate.toString()) }
    var timeText by remember { mutableStateOf("09:00") }
    var repeat by remember { mutableStateOf(ReminderRepeat.NONE) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp)
            .navigationBarsPadding()
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("New reminder", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("What should I remind you about?") },
            singleLine = true,
            shape = AppShapes.field,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes (optional)") },
            shape = AppShapes.field,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = dateText,
                onValueChange = { dateText = it },
                label = { Text("Date (YYYY-MM-DD)") },
                singleLine = true,
                shape = AppShapes.field,
                modifier = Modifier.weight(1.2f)
            )
            OutlinedTextField(
                value = timeText,
                onValueChange = { timeText = it },
                label = { Text("Time (HH:mm)") },
                singleLine = true,
                shape = AppShapes.field,
                modifier = Modifier.weight(1f)
            )
        }
        Text("Repeat", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReminderRepeat.all.forEach { rule ->
                FilterChip(
                    selected = repeat == rule,
                    onClick = { repeat = rule },
                    label = { Text(rule.lowercase()) },
                    shape = AppShapes.pill
                )
            }
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onCancel, shape = AppShapes.pill, modifier = Modifier.weight(1f)) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    val date = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
                    val time = parseTimeOrNull(timeText)
                    val zone = ZoneId.systemDefault()
                    when {
                        title.isBlank() -> error = "Please enter a reminder title."
                        date == null -> error = "Use YYYY-MM-DD for the date."
                        time == null -> error = "Use 24-hour HH:mm for the time."
                        LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli() <= System.currentTimeMillis() ->
                            error = "Pick a time in the future."
                        else -> {
                            error = null
                            onSubmit(title.trim(), notes.trim(), date, time, repeat)
                        }
                    }
                },
                shape = AppShapes.pill,
                modifier = Modifier.weight(1f)
            ) {
                Text("Create reminder")
            }
        }
    }
}
