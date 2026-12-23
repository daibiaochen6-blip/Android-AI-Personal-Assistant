package com.personal.aiassistant.ui.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Formatters {
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val dateTimeFmt = DateTimeFormatter.ofPattern("EEE, MMM d · HH:mm")
    private val dateFmt = DateTimeFormatter.ofPattern("EEE, MMM d")
    private val longDateFmt = DateTimeFormatter.ofPattern("EEEE, MMMM d")

    fun time(millis: Long): String = toZdt(millis).format(timeFmt)

    fun dateTime(millis: Long): String = toZdt(millis).format(dateTimeFmt)

    fun date(date: LocalDate): String = date.format(dateFmt)

    fun longDate(date: LocalDate): String = date.format(longDateFmt)

    fun dateTime(date: LocalDate, timeMillis: Long): String =
        "${date.format(dateFmt)} · ${toZdt(timeMillis).format(timeFmt)}"

    fun dayNumber(date: LocalDate): String = date.dayOfMonth.toString()

    fun weekdayShort(date: LocalDate): String =
        date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())

    fun greeting(): String {
        val hour = LocalDateTime.now().hour
        return when (hour) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    fun relativeTime(millis: Long, now: Long = System.currentTimeMillis()): String {
        val diff = now - millis
        return when {
            diff < 60_000L -> "just now"
            diff < 3_600_000L -> "${diff / 60_000L}m ago"
            diff < 86_400_000L -> "${diff / 3_600_000L}h ago"
            diff < 7 * 86_400_000L -> "${diff / 86_400_000L}d ago"
            else -> dateTime(millis)
        }
    }

    fun eventTimeRange(startMillis: Long, endMillis: Long, allDay: Boolean): String =
        if (allDay) "All day" else "${time(startMillis)} – ${time(endMillis)}"

    private fun toZdt(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
}
