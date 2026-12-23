package com.personal.aiassistant.feature.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.domain.SearchProvider
import com.personal.aiassistant.ui.components.ConfirmDialog
import com.personal.aiassistant.ui.components.ExpressiveCard
import com.personal.aiassistant.ui.components.InfoRow
import com.personal.aiassistant.ui.components.SectionHeader
import com.personal.aiassistant.ui.components.StatusPill
import com.personal.aiassistant.ui.theme.AppShapes

@Composable
fun SettingsScreen(vm: SettingsViewModel = viewModel()) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var notificationsEnabled by remember { mutableStateOf(NotificationHelper.canPostNotifications(context)) }
    var exactAlarmsAllowed by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                (context.getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() ?: true)
        )
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { notificationsEnabled = NotificationHelper.canPostNotifications(context) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationsEnabled = NotificationHelper.canPostNotifications(context)
        exactAlarmsAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (context.getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() ?: true)
    }

    LaunchedEffect(uiState.message) {
        val message = uiState.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            vm.consumeMessage()
        }
    }

    var baseUrl by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var systemPrompt by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var fieldsInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(settings) {
        if (!fieldsInitialized) {
            baseUrl = settings.baseUrl
            model = settings.model
            systemPrompt = settings.systemPrompt
            fieldsInitialized = true
        }
    }

    var searchProvider by remember { mutableStateOf(SearchProvider.BRAVE) }
    var searchBaseUrl by remember { mutableStateOf("") }
    var searchKeyInput by remember { mutableStateOf("") }
    var searchInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(settings) {
        if (!searchInitialized) {
            searchProvider = settings.searchProvider
            searchBaseUrl = settings.searchBaseUrl
            searchInitialized = true
        }
    }

    var showClearHistory by remember { mutableStateOf(false) }
    var showClearTasks by remember { mutableStateOf(false) }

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
                        Text("Settings", style = MaterialTheme.typography.displayMedium)
                        Text(
                            "Local-first · BYOK · encrypted secrets",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = AppShapes.chip,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(14.dp)
                                .size(24.dp)
                        )
                    }
                }
            }

            item(key = "api_header") { SectionHeader("AI provider (OpenAI compatible)") }
            item(key = "api_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Bring your own key", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("Base URL") },
                            supportingText = { Text("e.g. https://api.openai.com/v1 or your local server") },
                            singleLine = true,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = model,
                            onValueChange = { model = it },
                            label = { Text("Model") },
                            singleLine = true,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            label = { Text("API key") },
                            placeholder = {
                                Text(
                                    if (settings.hasApiKey) "Saved ${settings.maskedApiKey} — leave blank to keep"
                                    else "sk-… (stored encrypted)"
                                )
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = systemPrompt,
                            onValueChange = { systemPrompt = it },
                            label = { Text("System prompt") },
                            minLines = 3,
                            maxLines = 6,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    vm.saveApiSettings(baseUrl, model, systemPrompt, apiKeyInput)
                                    apiKeyInput = ""
                                },
                                shape = AppShapes.pill,
                                modifier = Modifier.weight(1f)
                            ) { Text("Save") }
                            FilledTonalButton(
                                onClick = { vm.testConnection(baseUrl, apiKeyInput) },
                                enabled = !uiState.testing,
                                shape = AppShapes.pill,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (uiState.testing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(if (uiState.testing) "Testing…" else "Test connection")
                            }
                        }
                        uiState.testSuccess?.let { success ->
                            Surface(
                                shape = AppShapes.chip,
                                color = if (success) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.errorContainer,
                                contentColor = if (success) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(uiState.testMessage, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        if (settings.hasApiKey) {
                            TextButton(onClick = { vm.clearApiKey() }, shape = AppShapes.pill) {
                                Text("Remove saved key", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Keys are encrypted with Android Keystore (AES-GCM) and never written to logs.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "search_header") { SectionHeader("Web search provider") }
            item(key = "search_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Your own search API", style = MaterialTheme.typography.titleMedium)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchProvider.entries.forEach { provider ->
                                FilterChip(
                                    selected = searchProvider == provider,
                                    onClick = { searchProvider = provider },
                                    label = { Text(provider.label) },
                                    shape = AppShapes.pill
                                )
                            }
                        }
                        if (searchProvider == SearchProvider.CUSTOM) {
                            OutlinedTextField(
                                value = searchBaseUrl,
                                onValueChange = { searchBaseUrl = it },
                                label = { Text("Custom endpoint URL") },
                                supportingText = { Text("Use {query} placeholder or ?q= will be appended") },
                                singleLine = true,
                                shape = AppShapes.field,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedTextField(
                            value = searchKeyInput,
                            onValueChange = { searchKeyInput = it },
                            label = { Text("Search API key") },
                            placeholder = {
                                Text(
                                    if (settings.hasSearchApiKey) "Saved — leave blank to keep"
                                    else "Stored encrypted"
                                )
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = AppShapes.field,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    vm.saveSearchSettings(searchProvider, searchBaseUrl, searchKeyInput)
                                    searchKeyInput = ""
                                },
                                shape = AppShapes.pill,
                                modifier = Modifier.weight(1f)
                            ) { Text("Save search") }
                            if (settings.hasSearchApiKey) {
                                OutlinedButton(
                                    onClick = { vm.clearSearchKey() },
                                    shape = AppShapes.pill,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Remove key") }
                            }
                        }
                    }
                }
            }

            item(key = "proactive_header") { SectionHeader("Notifications & background") }
            item(key = "proactive_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                active = notificationsEnabled,
                                activeText = "Notifications allowed",
                                inactiveText = "Notifications blocked"
                            )
                            StatusPill(
                                active = exactAlarmsAllowed,
                                activeText = "Exact alarms allowed",
                                inactiveText = "Exact alarms off"
                            )
                        }
                        if (!notificationsEnabled) {
                            FilledTonalButton(
                                onClick = {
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
                                },
                                shape = AppShapes.pill
                            ) {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Enable notifications")
                            }
                        }
                        if (!exactAlarmsAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            FilledTonalButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                Uri.parse("package:${context.packageName}")
                                            )
                                        )
                                    }
                                },
                                shape = AppShapes.pill
                            ) {
                                Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Allow exact alarms")
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            },
                            shape = AppShapes.pill
                        ) {
                            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Battery optimization settings")
                        }
                        Text(
                            "Reminders use AlarmManager (exact when permitted, otherwise inexact) and are " +
                                "restored after reboot. Periodic checks for reminders, calendar and email run " +
                                "through WorkManager with retry and result logging.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "data_header") { SectionHeader("Local data") }
            item(key = "data_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(Modifier.padding(18.dp)) {
                        InfoRow("Chat history", "Stored in local Room DB")
                        InfoRow("Reminders", "Stored locally + AlarmManager")
                        InfoRow("Calendar", "Device Calendar Provider")
                        InfoRow("Backend server", "None required")
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { showClearHistory = true },
                                shape = AppShapes.pill,
                                modifier = Modifier.weight(1f)
                            ) { Text("Clear chats") }
                            OutlinedButton(
                                onClick = { showClearTasks = true },
                                shape = AppShapes.pill,
                                modifier = Modifier.weight(1f)
                            ) { Text("Clear tasks") }
                        }
                    }
                }
            }

            item(key = "about_header") { SectionHeader("About") }
            item(key = "about_card") {
                ExpressiveCard(shape = AppShapes.card) {
                    Column(Modifier.padding(18.dp)) {
                        Text("Pulse Assistant 1.0.0", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Open-source, local-first Android AI assistant. Native Kotlin + Jetpack Compose (Material 3 Expressive). " +
                                "Email provider is an interface-only integration in this build.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "github.com/daibiaochen6-blip/Android-AI-Personal-Assistant",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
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

    if (showClearHistory) {
        ConfirmDialog(
            title = "Clear chat history?",
            message = "All conversations, messages and pending confirmations will be deleted from this device.",
            confirmLabel = "Clear chats",
            destructive = true,
            onConfirm = {
                vm.clearChatHistory()
                showClearHistory = false
            },
            onDismiss = { showClearHistory = false }
        )
    }

    if (showClearTasks) {
        ConfirmDialog(
            title = "Clear local tasks?",
            message = "All reminders and their alarms will be cancelled and deleted, along with background worker logs.",
            confirmLabel = "Clear tasks",
            destructive = true,
            onConfirm = {
                vm.clearLocalTasks()
                showClearTasks = false
            },
            onDismiss = { showClearTasks = false }
        )
    }
}
