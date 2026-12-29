package io.github.giuliorossetti.temperatureblanket.core

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime

/** Promemoria per riprendere il lavoro: ogni giorno, oppure una volta a settimana. */
data class Reminder(val enabled: Boolean, val time: LocalTime, val day: DayOfWeek?) {

    /** Prossima occorrenza, sempre dopo [now]; segue l'ora locale anche quando cambia l'ora legale. */
    fun next(now: ZonedDateTime): ZonedDateTime {
        val today = now.toLocalDate()
        val date = generateSequence(today) { it.plusDays(1) }.first { date ->
            (day == null || date.dayOfWeek == day) && date.atTime(time).atZone(now.zone).isAfter(now)
        }
        return date.atTime(time).atZone(now.zone)
    }

    companion object {
        val default = Reminder(false, LocalTime.of(21, 0), DayOfWeek.SUNDAY)
    }
}
