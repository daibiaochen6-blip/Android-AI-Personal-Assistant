package com.personal.aiassistant.ui

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.data.AppSettings
import com.personal.aiassistant.feature.calendar.CalendarScreen
import com.personal.aiassistant.feature.chat.ChatHomeScreen
import com.personal.aiassistant.feature.chat.ChatRoute
import com.personal.aiassistant.feature.inbox.InboxScreen
import com.personal.aiassistant.feature.memory.MemoryScreen
import com.personal.aiassistant.feature.onboarding.OnboardingScreen
import com.personal.aiassistant.feature.settings.SettingsScreen
import com.personal.aiassistant.feature.tools.ToolsScreen

private const val ROUTE_ASSISTANT = "assistant"
private const val ROUTE_CALENDAR = "calendar"
private const val ROUTE_INBOX = "inbox"
private const val ROUTE_TOOLS = "tools"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_MEMORY = "memory"

private val topLevelRoutes = setOf(
    ROUTE_ASSISTANT, ROUTE_CALENDAR, ROUTE_INBOX, ROUTE_TOOLS, ROUTE_SETTINGS
)

private data class BottomItem(val route: String, val label: String, val icon: ImageVector)

private val bottomItems = listOf(
    BottomItem(ROUTE_ASSISTANT, "对话", Icons.Rounded.AutoAwesome),
    BottomItem(ROUTE_CALENDAR, "日历", Icons.Rounded.CalendarMonth),
    BottomItem(ROUTE_INBOX, "邮箱", Icons.Rounded.Mail),
    BottomItem(ROUTE_TOOLS, "工具", Icons.Rounded.Build),
    BottomItem(ROUTE_SETTINGS, "设置", Icons.Rounded.Settings)
)

/** Entry point: shows OOBE on first launch, otherwise goes straight into the chat experience. */
@Composable
fun AppEntry(
    openConversationId: Long?,
    openTab: String?,
    onNavigationHandled: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as AssistantApplication
    var settings by remember { mutableStateOf<AppSettings?>(null) }
    LaunchedEffect(Unit) {
        app.container.settingsRepository.settings.collect { settings = it }
    }
    val current = settings
    when {
        current == null -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        !current.onboardingCompleted -> OnboardingScreen()
        else -> AssistantApp(openConversationId, openTab, onNavigationHandled)
    }
}

@Composable
fun AssistantApp(
    openConversationId: Long?,
    openTab: String?,
    onNavigationHandled: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val showBottomBar = (currentRoute == null || currentRoute in topLevelRoutes) && !imeVisible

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
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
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
                ChatHomeScreen(
                    onOpenSettings = { navigateTop(ROUTE_SETTINGS) },
                    onOpenMemory = { navController.navigate(ROUTE_MEMORY) }
                )
            }
            composable(ROUTE_CALENDAR) { CalendarScreen() }
            composable(ROUTE_INBOX) { InboxScreen() }
            composable(ROUTE_TOOLS) { ToolsScreen() }
            composable(ROUTE_SETTINGS) {
                SettingsScreen(onOpenMemory = { navController.navigate(ROUTE_MEMORY) })
            }
            composable(ROUTE_MEMORY) {
                MemoryScreen(onBack = { navController.popBackStack() })
            }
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
                    onOpenSettings = { navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true } },
                    onOpenMemory = { navController.navigate(ROUTE_MEMORY) }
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
