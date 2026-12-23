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
                        Text("Inbox", style = MaterialTheme.typography.displayMedium)
                        Text(
                            "Email provider interface · phase 1",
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
                                Text("No mailbox connected", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "The EmailProvider contract is implemented; Gmail API and IMAP " +
                                        "backends are not wired in this build.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillBadge(text = "Read-only design")
                            PillBadge(
                                text = "Never auto-sends",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = {
                                vm.runCheckNow {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Email check enqueued with WorkManager.")
                                    }
                                }
                            },
                            shape = AppShapes.pill
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Run background check now")
                        }
                    }
                }
            }

            item(key = "capabilities_header") {
                SectionHeader("Planned capabilities")
            }
            item(key = "capabilities") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CapabilityRow(
                        title = "Unread email summary",
                        detail = "Provider method listUnread() is ready; AI tool list_unread_emails reports not-configured honestly.",
                        badge = "Interface ready"
                    )
                    CapabilityRow(
                        title = "Search emails",
                        detail = "Provider method search() is ready for Gmail query syntax or IMAP search.",
                        badge = "Interface ready"
                    )
                    CapabilityRow(
                        title = "Thread summary",
                        detail = "summarizeThread() returns thread messages for the assistant to summarize.",
                        badge = "Interface ready"
                    )
                    CapabilityRow(
                        title = "Reply drafts",
                        detail = "createReplyDraft() is local-only. There is deliberately no send API in this release.",
                        badge = "Draft only"
                    )
                    CapabilityRow(
                        title = "Periodic important-email checks",
                        detail = "EmailCheckWorker is scheduled hourly with a network constraint and logs each run.",
                        badge = "Worker active"
                    )
                }
            }

            item(key = "runs_header") {
                SectionHeader("Background email checks")
            }
            if (runs.isEmpty()) {
                item(key = "runs_empty") {
                    EmptyState(
                        icon = Icons.AutoMirrored.Rounded.ScheduleSend,
                        title = "No checks recorded yet",
                        body = "The hourly WorkManager check will log its result here. " +
                            "Use \"Run background check now\" to trigger one immediately."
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
