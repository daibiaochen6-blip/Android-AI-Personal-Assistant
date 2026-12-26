package com.personal.aiassistant.core.common

import android.content.Context
import com.personal.aiassistant.agent.approval.ApprovalManager
import com.personal.aiassistant.agent.loop.AgentEngine
import com.personal.aiassistant.agent.memory.MemoryManager
import com.personal.aiassistant.agent.proactive.scheduler.AlarmScheduler
import com.personal.aiassistant.agent.proactive.scheduler.WatchScheduler
import com.personal.aiassistant.agent.proactive.watch.WatchRunner
import com.personal.aiassistant.agent.tools.CancelWatchTool
import com.personal.aiassistant.agent.tools.CheckCalendarConflictsTool
import com.personal.aiassistant.agent.tools.CompleteReminderTool
import com.personal.aiassistant.agent.tools.CreateCalendarEventTool
import com.personal.aiassistant.agent.tools.CreateWatchTool
import com.personal.aiassistant.agent.tools.ListWatchesTool
import com.personal.aiassistant.agent.tools.CreateEmailReplyDraftTool
import com.personal.aiassistant.agent.tools.CreateReminderTool
import com.personal.aiassistant.agent.tools.DeleteCalendarEventTool
import com.personal.aiassistant.agent.tools.DeleteReminderTool
import com.personal.aiassistant.agent.tools.GetCurrentTimeTool
import com.personal.aiassistant.agent.tools.ListCalendarEventsTool
import com.personal.aiassistant.agent.tools.ListRemindersTool
import com.personal.aiassistant.agent.tools.ListUnreadEmailsTool
import com.personal.aiassistant.agent.tools.SearchEmailsTool
import com.personal.aiassistant.agent.tools.SummarizeEmailThreadTool
import com.personal.aiassistant.agent.tools.ToolContext
import com.personal.aiassistant.agent.tools.ToolRegistry
import com.personal.aiassistant.agent.tools.UpdateCalendarEventTool
import com.personal.aiassistant.agent.tools.UpdateReminderTool
import com.personal.aiassistant.agent.tools.WebFetchTool
import com.personal.aiassistant.agent.tools.WebResearchTool
import com.personal.aiassistant.agent.tools.WebSearchTool
import com.personal.aiassistant.core.database.AppDatabase
import com.personal.aiassistant.core.network.OpenAiClient
import com.personal.aiassistant.core.network.SearchClient
import com.personal.aiassistant.core.security.CryptoManager
import com.personal.aiassistant.core.websearch.BuiltInSearchBackend
import com.personal.aiassistant.core.websearch.DeepSeekSearchBackend
import com.personal.aiassistant.core.websearch.DeepSeekToolsConfig
import com.personal.aiassistant.core.websearch.DirectSearchBackend
import com.personal.aiassistant.core.websearch.OpenWebSearchBackend
import com.personal.aiassistant.core.websearch.OwsConfig
import com.personal.aiassistant.core.websearch.SearchSessionCache
import com.personal.aiassistant.core.websearch.WebResearchService
import com.personal.aiassistant.core.websearch.WebSearchRouter
import com.personal.aiassistant.data.CalendarRepository
import com.personal.aiassistant.data.ChatRepository
import com.personal.aiassistant.data.MemoryRepository
import com.personal.aiassistant.data.ReminderRepository
import com.personal.aiassistant.data.SettingsRepository
import com.personal.aiassistant.data.WatchRepository
import com.personal.aiassistant.data.WebSourceRepository
import com.personal.aiassistant.data.email.EmailRepository
import com.personal.aiassistant.data.email.UnconfiguredEmailProvider
import com.personal.aiassistant.domain.SearchProvider
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Manual dependency graph shared by the app, workers, receivers and view models. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val database: AppDatabase = AppDatabase.get(appContext)
    val cryptoManager = CryptoManager()
    val settingsRepository = SettingsRepository(appContext, cryptoManager)

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val openAiClient = OpenAiClient(httpClient)
    val searchClient = SearchClient(httpClient, settingsRepository)

    // --- Web search subsystem (independent from the chat module; replaceable backends) ---
    val openWebSearchBackend = OpenWebSearchBackend(
        client = httpClient,
        config = {
            val settings = settingsRepository.settings.first()
            OwsConfig(
                baseUrl = settings.openWebSearchBaseUrl,
                timeoutSec = settings.openWebSearchTimeoutSec
            )
        }
    )
    val directSearchBackend = DirectSearchBackend(searchClient, settingsRepository)
    val builtInSearchBackend = BuiltInSearchBackend(httpClient)
    val deepSeekSearchBackend = DeepSeekSearchBackend(
        client = httpClient,
        config = {
            val settings = settingsRepository.settings.first()
            DeepSeekToolsConfig(
                apiKey = settingsRepository.apiKey(),
                baseUrl = settings.baseUrl,
                timeoutSec = 45
            )
        }
    )
    val webSearchRouter = WebSearchRouter(
        openWebSearch = openWebSearchBackend,
        direct = directSearchBackend,
        modeProvider = { settingsRepository.settings.first().webSearchMode },
        directConfigured = {
            val settings = settingsRepository.settings.first()
            when (settings.searchProvider) {
                SearchProvider.CUSTOM -> settings.searchBaseUrl.isNotBlank()
                else -> settings.hasSearchApiKey
            }
        },
        deepSeek = deepSeekSearchBackend,
        builtIn = builtInSearchBackend
    )
    val webSourceRepository = WebSourceRepository(database.webSourceDao())
    val webResearchService = WebResearchService(
        router = webSearchRouter,
        sessionCache = SearchSessionCache(),
        sourceStore = webSourceRepository
    )

    val alarmScheduler = AlarmScheduler(appContext)
    val watchScheduler = WatchScheduler(appContext)
    val reminderRepository = ReminderRepository(database.reminderDao(), alarmScheduler)
    val watchRepository = WatchRepository(database.watchDao(), watchScheduler, appContext)
    val calendarRepository = CalendarRepository(appContext)
    val emailRepository = EmailRepository(UnconfiguredEmailProvider())
    val chatRepository = ChatRepository(
        conversationDao = database.conversationDao(),
        messageDao = database.messageDao(),
        pendingActionDao = database.pendingActionDao(),
        webSourceDao = database.webSourceDao()
    )
    val memoryRepository = MemoryRepository(database.memoryDao())
    val approvalManager = ApprovalManager(database.pendingActionDao())

    val toolContext = ToolContext(
        appContext = appContext,
        reminderRepository = reminderRepository,
        watchRepository = watchRepository,
        calendarRepository = calendarRepository,
        webResearchService = webResearchService,
        emailRepository = emailRepository,
        settingsRepository = settingsRepository
    )

    val toolRegistry: ToolRegistry = ToolRegistry().apply {
        register(GetCurrentTimeTool())
        register(CreateReminderTool())
        register(ListRemindersTool())
        register(UpdateReminderTool())
        register(CompleteReminderTool())
        register(DeleteReminderTool())
        register(CreateWatchTool())
        register(ListWatchesTool())
        register(CancelWatchTool())
        register(ListCalendarEventsTool())
        register(CheckCalendarConflictsTool())
        register(CreateCalendarEventTool())
        register(UpdateCalendarEventTool())
        register(DeleteCalendarEventTool())
        register(WebSearchTool())
        register(WebFetchTool())
        register(WebResearchTool())
        register(ListUnreadEmailsTool())
        register(SearchEmailsTool())
        register(SummarizeEmailThreadTool())
        register(CreateEmailReplyDraftTool())
    }

    val agentEngine = AgentEngine(
        settingsRepository = settingsRepository,
        chatRepository = chatRepository,
        openAiClient = openAiClient,
        toolRegistry = toolRegistry,
        approvalManager = approvalManager,
        toolContext = toolContext,
        memoryRepository = memoryRepository,
        webSourceRepository = webSourceRepository
    )

    val memoryManager = MemoryManager(
        chatRepository = chatRepository,
        memoryRepository = memoryRepository,
        settingsRepository = settingsRepository,
        openAiClient = openAiClient
    )

    val watchRunner = WatchRunner(
        context = appContext,
        settingsRepository = settingsRepository,
        watchRepository = watchRepository,
        openAiClient = openAiClient,
        toolRegistry = toolRegistry,
        toolContext = toolContext
    )
}
