package com.personal.aiassistant.ui

import android.net.Uri
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.personal.aiassistant.feature.calendar.CalendarScreen
import com.personal.aiassistant.feature.chat.AssistantScreen
import com.personal.aiassistant.feature.chat.ChatRoute
import com.personal.aiassistant.feature.inbox.InboxScreen
import com.personal.aiassistant.feature.settings.SettingsScreen
import com.personal.aiassistant.feature.tools.ToolsScreen

private const val ROUTE_ASSISTANT = "assistant"
private const val ROUTE_CALENDAR = "calendar"
private const val ROUTE_INBOX = "inbox"
private const val ROUTE_TOOLS = "tools"
private const val ROUTE_SETTINGS = "settings"

private val topLevelRoutes = setOf(
    ROUTE_ASSISTANT, ROUTE_CALENDAR, ROUTE_INBOX, ROUTE_TOOLS, ROUTE_SETTINGS
)

private data class BottomItem(val route: String, val label: String, val icon: ImageVector)

private val bottomItems = listOf(
    BottomItem(ROUTE_ASSISTANT, "Assistant", Icons.Rounded.AutoAwesome),
    BottomItem(ROUTE_CALENDAR, "Calendar", Icons.Rounded.CalendarMonth),
    BottomItem(ROUTE_INBOX, "Inbox", Icons.Rounded.Mail),
    BottomItem(ROUTE_TOOLS, "Tools", Icons.Rounded.Build),
    BottomItem(ROUTE_SETTINGS, "Settings", Icons.Rounded.Settings)
)

private fun chatDestination(conversationId: Long, prompt: String): String =
    if (prompt.isBlank()) "chat/$conversationId"
    else "chat/$conversationId?prompt=${Uri.encode(prompt)}"

@Composable
fun AssistantApp(
    openConversationId: Long?,
    openTab: String?,
    onNavigationHandled: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute == null || currentRoute in topLevelRoutes

    val navigateTop: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(openConversationId, openTab) {
        if (openConversationId != null && openConversationId > 0) {
            navController.navigate("chat/$openConversationId")
            onNavigationHandled()
        } else if (openTab != null && openTab in topLevelRoutes) {
            navigateTop(openTab)
            onNavigationHandled()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                ExpressiveBottomBar(
                    currentRoute = currentRoute,
                    onNavigate = navigateTop
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = ROUTE_ASSISTANT,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(ROUTE_ASSISTANT) {
                AssistantScreen(
                    onOpenChat = { id, prompt ->
                        navController.navigate(chatDestination(id, prompt))
                    },
                    onOpenCalendar = { navigateTop(ROUTE_CALENDAR) },
                    onOpenSettings = { navigateTop(ROUTE_SETTINGS) }
                )
            }
            composable(ROUTE_CALENDAR) { CalendarScreen() }
            composable(ROUTE_INBOX) { InboxScreen() }
            composable(ROUTE_TOOLS) { ToolsScreen() }
            composable(ROUTE_SETTINGS) { SettingsScreen() }
            composable(
                route = "chat/{conversationId}?prompt={prompt}",
                arguments = listOf(
                    navArgument("conversationId") { type = NavType.LongType },
                    navArgument("prompt") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { entry ->
                val conversationId = entry.arguments?.getLong("conversationId") ?: return@composable
                val prompt = entry.arguments?.getString("prompt").orEmpty()
                ChatRoute(
                    conversationId = conversationId,
                    initialPrompt = prompt,
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true } }
                )
            }
        }
    }
}

@Composable
private fun ExpressiveBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    ShortNavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        bottomItems.forEach { item ->
            ShortNavigationBarItem(
                selected = currentRoute == item.route,
                onClick = { onNavigate(item.route) },
                icon = {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label
                    )
                },
                label = {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}
