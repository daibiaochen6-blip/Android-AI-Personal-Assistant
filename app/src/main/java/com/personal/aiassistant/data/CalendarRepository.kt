package com.personal.aiassistant.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.personal.aiassistant.domain.CalendarEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

class CalendarPermissionException(
    message: String = "Calendar permission is not granted. Grant it from the Calendar tab or Settings."
) : Exception(message)

data class CalendarInfo(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val primary: Boolean,
    val writable: Boolean
)

/**
 * Thin repository over Android's CalendarContract provider. All reads/writes stay on the device's
 * own calendar database; nothing is sent to a server.
 */
class CalendarRepository(private val context: Context) {

    fun hasReadPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun hasWritePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun listCalendars(): List<CalendarInfo> = withContext(Dispatchers.IO) {
        if (!hasReadPermission()) throw CalendarPermissionException()
        val result = mutableListOf<CalendarInfo>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE
        )
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            null,
            null,
            "${CalendarContract.Calendars.IS_PRIMARY} DESC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val name = cursor.getString(1) ?: "Calendar"
                val account = cursor.getString(2) ?: ""
                val primary = cursor.getInt(3) == 1
                val access = cursor.getInt(4)
                val writable = access >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
                result.add(CalendarInfo(id, name, account, primary, writable))
            }
        }
        result
    }

    suspend fun queryEvents(startMillis: Long, endMillis: Long): List<CalendarEvent> =
        withContext(Dispatchers.IO) {
            if (!hasReadPermission()) throw CalendarPermissionException()
            val events = mutableListOf<CalendarEvent>()
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
                .appendPath(startMillis.toString())
                .appendPath(endMillis.toString())
                .build()
            val projection = arrayOf(
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.CALENDAR_ID,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.EVENT_TIMEZONE
            )
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    events.add(
                        CalendarEvent(
                            id = cursor.getLong(0),
                            title = cursor.getString(1) ?: "(No title)",
                            startMillis = cursor.getLong(2),
                            endMillis = cursor.getLong(3),
                            location = cursor.getString(4).orEmpty(),
                            description = cursor.getString(5).orEmpty(),
                            calendarId = cursor.getLong(6),
                            allDay = cursor.getInt(7) == 1,
                            timezone = cursor.getString(8) ?: ZoneId.systemDefault().id
                        )
                    )
                }
            }
            events
        }

    suspend fun findConflicts(
        startMillis: Long,
        endMillis: Long,
        excludeEventId: Long? = null
    ): List<CalendarEvent> {
        val events = queryEvents(startMillis - 86_400_000L, endMillis + 86_400_000L)
        return events.filter { event ->
            event.id != excludeEventId &&
                event.startMillis < endMillis &&
                event.endMillis > startMillis
        }
    }

    suspend fun createEvent(
        title: String,
        startMillis: Long,
        endMillis: Long,
        location: String = "",
        description: String = "",
        calendarId: Long? = null
    ): Long = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) throw CalendarPermissionException()
        require(title.isNotBlank()) { "Event title cannot be empty." }
        require(endMillis > startMillis) { "Event end time must be after the start time." }
        val targetCalendar = calendarId ?: defaultWritableCalendarId()
            ?: throw IllegalStateException("No writable calendar account was found on this device.")
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, targetCalendar)
            put(CalendarContract.Events.TITLE, title.trim())
            put(CalendarContract.Events.DTSTART, startMillis)
            put(CalendarContract.Events.DTEND, endMillis)
            put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
            put(CalendarContract.Events.EVENT_LOCATION, location.trim())
            put(CalendarContract.Events.DESCRIPTION, description.trim())
        }
        val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            ?: throw IllegalStateException("Calendar provider rejected the new event.")
        ContentUris.parseId(uri)
    }

    suspend fun updateEvent(
        eventId: Long,
        title: String? = null,
        startMillis: Long? = null,
        endMillis: Long? = null,
        location: String? = null,
        description: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) throw CalendarPermissionException()
        val values = ContentValues()
        title?.let { values.put(CalendarContract.Events.TITLE, it.trim()) }
        startMillis?.let { values.put(CalendarContract.Events.DTSTART, it) }
        endMillis?.let { values.put(CalendarContract.Events.DTEND, it) }
        location?.let { values.put(CalendarContract.Events.EVENT_LOCATION, it.trim()) }
        description?.let { values.put(CalendarContract.Events.DESCRIPTION, it.trim()) }
        if (values.size() == 0) return@withContext false
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        val rows = context.contentResolver.update(uri, values, null, null)
        rows > 0
    }

    suspend fun deleteEvent(eventId: Long): Boolean = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) throw CalendarPermissionException()
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        val rows = context.contentResolver.delete(uri, null, null)
        rows > 0
    }

    suspend fun getEventById(eventId: Long): CalendarEvent? = withContext(Dispatchers.IO) {
        if (!hasReadPermission()) throw CalendarPermissionException()
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.EVENT_TIMEZONE
        )
        context.contentResolver.query(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
            projection,
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                CalendarEvent(
                    id = cursor.getLong(0),
                    title = cursor.getString(1) ?: "(No title)",
                    startMillis = cursor.getLong(2),
                    endMillis = if (cursor.isNull(3)) cursor.getLong(2) + 3_600_000L else cursor.getLong(3),
                    location = cursor.getString(4).orEmpty(),
                    description = cursor.getString(5).orEmpty(),
                    calendarId = cursor.getLong(6),
                    allDay = cursor.getInt(7) == 1,
                    timezone = cursor.getString(8) ?: ZoneId.systemDefault().id
                )
            } else null
        }
    }

    private fun defaultWritableCalendarId(): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE
        )
        var fallback: Long? = null
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            null,
            null,
            "${CalendarContract.Calendars.IS_PRIMARY} DESC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val primary = cursor.getInt(1) == 1
                val access = cursor.getInt(2)
                val visible = cursor.getInt(3) == 1
                val writable = access >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
                if (writable && primary && visible) return id
                if (writable && fallback == null) fallback = id
            }
        }
        return fallback
    }

    companion object {
        fun startOfDayMillis(date: java.time.LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long =
            date.atStartOfDay(zone).toInstant().toEpochMilli()

        fun endOfDayMillis(date: java.time.LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long =
            date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        fun toLocalDateTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()) =
            Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()
    }
}
