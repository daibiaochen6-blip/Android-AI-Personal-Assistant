package com.personal.aiassistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.ui.AssistantApp
import com.personal.aiassistant.ui.theme.AssistantTheme

class MainActivity : ComponentActivity() {

    private var pendingConversationId by mutableStateOf<Long?>(null)
    private var pendingTab by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)
        setContent {
            AssistantTheme {
                AssistantApp(
                    openConversationId = pendingConversationId,
                    openTab = pendingTab,
                    onNavigationHandled = {
                        pendingConversationId = null
                        pendingTab = null
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        intent ?: return
        val conversationId = intent.getLongExtra(NotificationHelper.EXTRA_OPEN_CONVERSATION_ID, -1L)
        if (conversationId > 0) pendingConversationId = conversationId
        val tab = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB)
        if (!tab.isNullOrBlank()) pendingTab = tab
    }
}
