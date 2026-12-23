package com.personal.aiassistant.feature.calendar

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
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

class CalendarViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AssistantApplication
    private val container = app.container
    private val calendarRepository = container.calendarRepository
    private val reminderRepository = container.reminderRepository

    val reminders = reminderRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var hasReadPermission by mutableStateOf(calendarRepository.hasReadPermission())
        private set
    var hasWritePermission by mutableStateOf(calendarRepository.hasWritePermission())
        private set
    var notificationsEnabled by mutableStateOf(NotificationHelper.canPostNotifications(app))
        private set
    var exactAlarmsAllowed by mutableStateOf(container.alarmScheduler.canScheduleExact())
        private set

    var selectedDate by mutableStateOf(LocalDate.now())
        private set
    var weekStart by mutableStateOf(LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
        private set
    var weekEvents by mutableStateOf<List<CalendarEvent>>(emptyList())
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun refreshPermissionsAndStatus() {
        hasReadPermission = calendarRepository.hasReadPermission()
        hasWritePermission = calendarRepository.hasWritePermission()
        notificationsEnabled = NotificationHelper.canPostNotifications(app)
        exactAlarmsAllowed = container.alarmScheduler.canScheduleExact()
        loadWeek()
    }

    fun selectDate(date: LocalDate) {
        selectedDate = date
        val targetWeekStart = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        if (targetWeekStart != weekStart) {
            weekStart = targetWeekStart
        }
        loadWeek()
    }

    fun weekDays(): List<LocalDate> = (0..6).map { weekStart.plusDays(it.toLong()) }

    fun eventsOn(date: LocalDate): List<CalendarEvent> {
        val zone = ZoneId.systemDefault()
        return weekEvents
            .filter { Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() == date }
            .sortedBy { it.startMillis }
    }

    fun loadWeek() {
        if (!hasReadPermission) {
            weekEvents = emptyList()
            return
        }
        viewModelScope.launch {
            val start = CalendarRepository.startOfDayMillis(weekStart)
            val end = CalendarRepository.endOfDayMillis(weekStart.plusDays(6))
            weekEvents = runCatching { calendarRepository.queryEvents(start, end) }
                .getOrElse { e ->
                    message = e.message ?: "Could not read calendar."
                    emptyList()
                }
        }
    }

    fun checkConflicts(startMillis: Long, endMillis: Long, onResult: (List<CalendarEvent>) -> Unit) {
        viewModelScope.launch {
            val conflicts = runCatching { calendarRepository.findConflicts(startMillis, endMillis) }
                .getOrDefault(emptyList())
            onResult(conflicts)
        }
    }

    fun createEvent(
        title: String,
        startMillis: Long,
        endMillis: Long,
        location: String,
        description: String,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            try {
                calendarRepository.createEvent(title, startMillis, endMillis, location, description)
                message = "Event \"$title\" created in your calendar."
                loadWeek()
                onDone()
            } catch (e: Exception) {
                message = e.message ?: "Could not create event."
            }
        }
    }

    fun deleteEvent(eventId: Long) {
        viewModelScope.launch {
            try {
                val deleted = calendarRepository.deleteEvent(eventId)
                message = if (deleted) "Event deleted." else "Event was not deleted."
                loadWeek()
            } catch (e: Exception) {
                message = e.message ?: "Could not delete event."
            }
        }
    }

    fun createReminder(title: String, notes: String, triggerAt: Long, repeat: String) {
        viewModelScope.launch {
            try {
                val created = reminderRepository.create(
                    title = title,
                    notes = notes,
                    triggerAt = triggerAt,
                    repeatRule = repeat,
                    source = "user"
                )
                message = "Reminder \"${created.title}\" scheduled for ${com.personal.aiassistant.ui.util.Formatters.dateTime(created.nextTriggerAt)}."
            } catch (e: Exception) {
                message = e.message ?: "Could not create reminder."
            }
        }
    }

    fun completeReminder(id: Long) {
        viewModelScope.launch {
            reminderRepository.complete(id)
            message = "Reminder completed."
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch {
            reminderRepository.delete(id)
            message = "Reminder deleted."
        }
    }

    fun clearMessage() {
        message = null
    }
}
