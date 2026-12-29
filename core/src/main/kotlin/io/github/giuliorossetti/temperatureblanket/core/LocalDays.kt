package io.github.giuliorossetti.temperatureblanket.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Intervallo di date, estremi inclusi. */
data class DateRange(val start: LocalDate, val end: LocalDate) {
    init {
        require(!end.isBefore(start)) { "Intervallo invertito: $start – $end" }
    }

    val days: Long get() = end.toEpochDay() - start.toEpochDay() + 1

    operator fun contains(date: LocalDate): Boolean = date in start..end

    fun dates(): Sequence<LocalDate> =
        (start.toEpochDay()..end.toEpochDay()).asSequence().map(LocalDate::ofEpochDay)

    fun chunked(maxDays: Int): List<DateRange> {
        require(maxDays > 0)
        val result = mutableListOf<DateRange>()
        var from = start
        while (!from.isAfter(end)) {
            val to = minOf(from.plusDays(maxDays - 1L), end)
            result += DateRange(from, to)
            from = to.plusDays(1)
        }
        return result
    }
}

/**
 * Corrispondenza fra istanti e giorni civili di una località.
 *
 * Le rilevazioni sono allineate alle ore piene UTC. Il giorno civile è l'intervallo fra due
 * mezzanotti locali, quindi un cambio dell'ora produce da sé giorni di 23 o 25 rilevazioni.
 */
object LocalDays {
    private const val HOUR = 3600L

    fun startOf(date: LocalDate, zone: ZoneId): Instant = date.atStartOfDay(zone).toInstant()

    fun endOf(date: LocalDate, zone: ZoneId): Instant = startOf(date.plusDays(1), zone)

    fun isElapsed(date: LocalDate, zone: ZoneId, now: Instant): Boolean = !now.isBefore(endOf(date, zone))

    fun dateOf(epochSecond: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochSecond(epochSecond).atZone(zone).toLocalDate()

    /** Istanti (ore piene UTC) che compongono il giorno civile. */
    fun expectedTimestamps(date: LocalDate, zone: ZoneId): List<Long> {
        val start = startOf(date, zone).epochSecond
        val end = endOf(date, zone).epochSecond
        val first = Math.floorDiv(start + HOUR - 1, HOUR) * HOUR
        return (first until end step HOUR).toList()
    }

    /** Date UTC da richiedere all'API per coprire interamente l'intervallo locale. */
    fun utcDatesCovering(range: DateRange, zone: ZoneId): DateRange = DateRange(
        startOf(range.start, zone).atZone(ZoneOffset.UTC).toLocalDate(),
        endOf(range.end, zone).minusSeconds(1).atZone(ZoneOffset.UTC).toLocalDate(),
    )

    /** Statistiche del giorno, contando soltanto le ore attese e una sola volta ciascuna. */
    fun statistics(date: LocalDate, zone: ZoneId, samples: Map<Long, Double>): DayStatistics? {
        val expected = expectedTimestamps(date, zone)
        return Statistics.compute(expected.mapNotNull(samples::get), expected.size)
    }
}
