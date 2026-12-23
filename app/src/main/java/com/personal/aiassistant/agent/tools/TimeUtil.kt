package com.personal.aiassistant.agent.tools

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object TimeUtil {
    private val displayFormatter = DateTimeFormatter.ofPattern("M月d日 EEE HH:mm", Locale.CHINA)

    fun parseUserTime(iso: String?, epochMs: Long?): Long {
        if (epochMs != null) return epochMs
        val raw = iso?.trim().orEmpty()
        require(raw.isNotEmpty()) {
            "请提供 'time_iso'（本地 ISO-8601，如 2026-12-24T09:00:00）或 'epoch_ms'。"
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
                "无效时间 '$raw'，请使用 ISO-8601 本地时间，例如 2026-12-24T09:00:00。"
            )
    }

    fun parseDate(raw: String?): LocalDate {
        val text = raw?.trim().orEmpty()
        require(text.isNotEmpty()) { "缺少日期参数（YYYY-MM-DD）。" }
        return runCatching { LocalDate.parse(text) }.getOrElse {
            throw IllegalArgumentException("无效日期 '$text'，请使用 YYYY-MM-DD 格式。")
        }
    }

    fun format(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(displayFormatter)

    fun iso(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime().toString()
}
