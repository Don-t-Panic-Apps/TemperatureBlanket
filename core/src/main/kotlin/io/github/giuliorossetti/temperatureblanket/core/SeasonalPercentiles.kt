package io.github.giuliorossetti.temperatureblanket.core

import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId

/**
 * Distribuzione storica dei giorni stagionalmente vicini.
 *
 * Per ogni anno di riferimento si prende la stessa ricorrenza del giorno e i giorni reali entro
 * ±finestra. Lavorando su date reali, il passaggio dicembre–gennaio e gli anni bisestili non
 * richiedono casi speciali; il 29 febbraio, negli anni comuni, è centrato sul 28 febbraio.
 */
object SeasonalPercentiles {

    /** Tutti i 366 giorni di calendario. */
    val allMonthDays: List<MonthDay> =
        (0L until 366L).map { MonthDay.from(LocalDate.of(2000, 1, 1).plusDays(it)) }

    fun sample(history: Map<LocalDate, Double>, target: MonthDay, windowDays: Int): List<Double> {
        if (history.isEmpty()) return emptyList()
        val firstYear = history.keys.minOf { it.year }
        val lastYear = history.keys.maxOf { it.year }
        // Un anno in più per lato: il 1° gennaio successivo raccoglie anche i giorni di fine dicembre.
        return (firstYear - 1..lastYear + 1).flatMap { year ->
            val center = target.atYear(year)
            (-windowDays..windowDays).mapNotNull { history[center.plusDays(it.toLong())] }
        }
    }

    /** Soglie in °C dei percentili richiesti, o null se lo storico è vuoto. */
    fun thresholds(
        history: Map<LocalDate, Double>,
        target: MonthDay,
        windowDays: Int,
        percentiles: List<Double>,
    ): List<Double>? {
        val sorted = sample(history, target, windowDays).sorted()
        if (sorted.isEmpty()) return null
        return percentiles.map { Statistics.quantile(sorted, it / 100.0) }
    }

    /**
     * Ultimi [years] anni solari interamente consolidati: l'anno precedente conta solo quando anche
     * il suo 31 dicembre ha superato il ritardo di pubblicazione di ERA5-Land.
     */
    fun historyRange(years: Int, zone: ZoneId, now: Instant): DateRange {
        val today = now.atZone(zone).toLocalDate()
        val lastYear = today.minusDays(UpdatePolicy.CONSOLIDATION_DELAY_DAYS).year - 1
        return DateRange(LocalDate.of(lastYear - years + 1, 1, 1), LocalDate.of(lastYear, 12, 31))
    }
}
