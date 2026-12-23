package com.personal.aiassistant

import com.personal.aiassistant.agent.tools.TimeUtil
import com.personal.aiassistant.data.ReminderRepository
import com.personal.aiassistant.domain.ReminderRepeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ReminderLogicTest {

    @Test
    fun nonRepeatingReminderReturnsSameTrigger() {
        val scheduled = Instant.parse("2026-12-24T09:00:00Z").toEpochMilli()
        val next = ReminderRepository.computeNextTrigger(scheduled, ReminderRepeat.NONE, scheduled)
        assertEquals(scheduled, next)
    }

    @Test
    fun dailyReminderAdvancesByOneDay() {
        val scheduled = Instant.parse("2026-12-24T09:00:00Z").toEpochMilli()
        val next = ReminderRepository.computeNextTrigger(
            scheduled,
            ReminderRepeat.DAILY,
            scheduled - 1_000L
        )
        assertEquals(Instant.parse("2026-12-25T09:00:00Z").toEpochMilli(), next)
    }

    @Test
    fun weeklyReminderAdvancesBySevenDaysAndSkipsPastOccurrences() {
        val scheduled = Instant.parse("2026-12-01T09:00:00Z").toEpochMilli()
        val now = Instant.parse("2026-12-24T09:00:00Z").toEpochMilli()
        val next = ReminderRepository.computeNextTrigger(scheduled, ReminderRepeat.WEEKLY, now)
        assertEquals(Instant.parse("2026-12-29T09:00:00Z").toEpochMilli(), next)
        assertTrue(next > now)
    }

    @Test
    fun monthlyReminderClampsToEndOfShorterMonth() {
        val scheduled = Instant.parse("2026-01-31T09:00:00Z").toEpochMilli()
        val next = ReminderRepository.computeNextTrigger(scheduled, ReminderRepeat.MONTHLY, scheduled)
        assertEquals(Instant.parse("2026-02-28T09:00:00Z").toEpochMilli(), next)
    }

    @Test
    fun parseUserTimeAcceptsIsoAndEpoch() {
        val epoch = 1_800_000_000_000L
        assertEquals(epoch, TimeUtil.parseUserTime(null, epoch))
        val parsed = TimeUtil.parseUserTime("2026-12-24T09:00:00Z", null)
        assertEquals(Instant.parse("2026-12-24T09:00:00Z").toEpochMilli(), parsed)
    }

    @Test
    fun parseUserTimeRejectsGarbage() {
        assertThrows(IllegalArgumentException::class.java) {
            TimeUtil.parseUserTime("not-a-date", null)
        }
    }
}
