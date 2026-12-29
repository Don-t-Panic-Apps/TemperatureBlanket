package io.github.giuliorossetti.temperatureblanket.core

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderTest {
    private fun at(text: String) = ZonedDateTime.parse("$text[Europe/Rome]")

    @Test
    fun `ogni giorno alla stessa ora`() {
        val daily = Reminder(true, LocalTime.of(21, 0), null)
        assertEquals(at("2026-12-29T21:00+01:00"), daily.next(at("2026-12-29T08:00+01:00")))
        assertEquals(at("2026-12-30T21:00+01:00"), daily.next(at("2026-12-29T21:00+01:00")))
        // La notte del cambio d'ora resta alle 21 locali.
        assertEquals(at("2026-03-29T21:00+02:00"), daily.next(at("2026-03-28T22:00+01:00")))
    }

    @Test
    fun `una volta a settimana`() {
        val weekly = Reminder(true, LocalTime.of(9, 30), DayOfWeek.SUNDAY)
        assertEquals(at("2027-01-03T09:30+01:00"), weekly.next(at("2026-12-29T08:00+01:00")))
        assertEquals(at("2027-01-10T09:30+01:00"), weekly.next(at("2027-01-03T10:00+01:00")))
    }
}
