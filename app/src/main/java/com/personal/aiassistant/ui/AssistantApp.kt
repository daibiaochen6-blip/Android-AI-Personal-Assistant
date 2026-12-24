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
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.personal.aiassistant.feature.watches.WatchesScreen
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val ROUTE_CHAT_HOME = "assistant"
private const val ROUTE_CALENDAR = "calendar"
private const val ROUTE_WATCHES = "watches"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_MEMORY = "memory"
private const val ROUTE_TOOLS = "tools"
private const val ROUTE_INBOX = "inbox"

private val topLevelRoutes = listOf(ROUTE_CHAT_HOME, ROUTE_CALENDAR, ROUTE_WATCHES, ROUTE_SETTINGS)

private val bottomItems = listOf(
    NavigationItem(label = "对话", icon = Icons.Rounded.AutoAwesome),
    NavigationItem(label = "日程", icon = Icons.Rounded.CalendarMonth),
    NavigationItem(label = "关注", icon = Icons.Rounded.Visibility),
    NavigationItem(label = "我的", icon = Icons.Rounded.Person)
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
    val isTopLevel = currentRoute == null || currentRoute in topLevelRoutes
    val showBottomBar = isTopLevel && !imeVisible
    val selectedIndex = topLevelRoutes.indexOf(currentRoute).coerceAtLeast(0)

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
        containerColor = MiuixTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    items = bottomItems,
                    selected = selectedIndex,
                    onClick = { index -> navigateTop(topLevelRoutes[index]) }
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = ROUTE_CHAT_HOME,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(ROUTE_CHAT_HOME) {
                ChatHomeScreen(
                    onOpenSettings = { navigateTop(ROUTE_SETTINGS) },
                    onOpenMemory = { navController.navigate(ROUTE_MEMORY) }
                )
            }
            composable(ROUTE_CALENDAR) { CalendarScreen() }
            composable(ROUTE_WATCHES) {
                WatchesScreen(
                    onOpenChat = { id -> navController.navigate("chat/$id") }
                )
            }
            composable(ROUTE_SETTINGS) {
                SettingsScreen(
                    onOpenMemory = { navController.navigate(ROUTE_MEMORY) },
                    onOpenTools = { navController.navigate(ROUTE_TOOLS) },
                    onOpenInbox = { navController.navigate(ROUTE_INBOX) }
                )
            }
            composable(ROUTE_MEMORY) {
                MemoryScreen(onBack = { navController.popBackStack() })
            }
            composable(ROUTE_TOOLS) {
                ToolsScreen(onBack = { navController.popBackStack() })
            }
            composable(ROUTE_INBOX) {
                InboxScreen(onBack = { navController.popBackStack() })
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
