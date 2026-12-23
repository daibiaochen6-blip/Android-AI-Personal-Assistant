package com.personal.aiassistant.feature.chat

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personal.aiassistant.AssistantApplication
import com.personal.aiassistant.agent.proactive.notification.NotificationHelper
import com.personal.aiassistant.data.CalendarRepository
import com.personal.aiassistant.domain.CalendarEvent
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class AssistantViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AssistantApplication
    private val container = app.container

    val conversations = container.chatRepository.observeConversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeReminders = container.reminderRepository.observeActive()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pendingActions = container.database.pendingActionDao().observeAllPending()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val workerRuns = container.database.workerRunDao().observeRecent(6)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var todayEvents by mutableStateOf<List<CalendarEvent>>(emptyList())
        private set
    var calendarPermission by mutableStateOf(container.calendarRepository.hasReadPermission())
        private set
    var notificationsEnabled by mutableStateOf(NotificationHelper.canPostNotifications(app))
        private set
    var exactAlarmsAllowed by mutableStateOf(container.alarmScheduler.canScheduleExact())
        private set

    fun refresh() {
        calendarPermission = container.calendarRepository.hasReadPermission()
        notificationsEnabled = NotificationHelper.canPostNotifications(app)
        exactAlarmsAllowed = container.alarmScheduler.canScheduleExact()
        if (calendarPermission) {
            viewModelScope.launch {
                val today = LocalDate.now()
                todayEvents = runCatching {
                    container.calendarRepository.queryEvents(
                        CalendarRepository.startOfDayMillis(today),
                        CalendarRepository.endOfDayMillis(today)
                    )
                }.getOrDefault(emptyList())
            }
        } else {
            todayEvents = emptyList()
        }
    }

    fun createConversation(onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val id = container.chatRepository.createConversation()
            onCreated(id)
        }
    }

    fun deleteConversation(id: Long) {
        viewModelScope.launch {
            container.chatRepository.deleteConversation(id)
        }
    }
}
