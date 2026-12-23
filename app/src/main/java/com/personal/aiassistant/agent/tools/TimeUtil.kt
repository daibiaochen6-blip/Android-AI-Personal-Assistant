package com.personal.aiassistant.agent.tools

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object TimeUtil {
    private val displayFormatter = DateTimeFormatter.ofPattern("EEE, MMM d 'at' HH:mm")

    fun parseUserTime(iso: String?, epochMs: Long?): Long {
        if (epochMs != null) return epochMs
        val raw = iso?.trim().orEmpty()
        require(raw.isNotEmpty()) {
            "Provide 'time_iso' (local ISO-8601 such as 2026-12-24T09:00:00) or 'epoch_ms'."
        }
        return runCatching {
            LocalDateTime.parse(raw).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
            ?: runCatching {
                LocalDate.parse(raw).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrNull()
            ?: throw IllegalArgumentException(
                "Invalid time '$raw'. Use ISO-8601 local time like 2026-12-24T09:00:00."
            )
    }

    fun parseDate(raw: String?): LocalDate {
        val text = raw?.trim().orEmpty()
        require(text.isNotEmpty()) { "Missing date (YYYY-MM-DD)." }
        return runCatching { LocalDate.parse(text) }.getOrElse {
            throw IllegalArgumentException("Invalid date '$text'. Use YYYY-MM-DD.")
        }
    }

    fun format(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(displayFormatter)

    fun iso(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime().toString()
}
