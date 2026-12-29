package io.github.giuliorossetti.temperatureblanket.core

import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonalPercentilesTest {
    private val rome = ZoneId.of("Europe/Rome")

    private fun history(from: Int, to: Int, value: (LocalDate) -> Double) =
        DateRange(LocalDate.of(from, 1, 1), LocalDate.of(to, 12, 31)).dates().associateWith(value)

    @Test
    fun `a meta anno la finestra raccoglie 31 giorni per anno`() {
        val data = history(2001, 2010) { it.toEpochDay().toDouble() }
        val sample = SeasonalPercentiles.sample(data, MonthDay.of(7, 15), 15)
        assertEquals(310, sample.size)
        assertEquals(310, sample.toSet().size)
        assertTrue(sample.map { LocalDate.ofEpochDay(it.toLong()) }.all {
            it in LocalDate.of(it.year, 6, 30)..LocalDate.of(it.year, 7, 30)
        })
    }

    @Test
    fun `il passaggio fra dicembre e gennaio usa entrambi i mesi`() {
        val data = history(2001, 2010) { it.toEpochDay().toDouble() }
        for (target in listOf(MonthDay.of(1, 1), MonthDay.of(12, 31), MonthDay.of(1, 10))) {
            val dates = SeasonalPercentiles.sample(data, target, 15).map { LocalDate.ofEpochDay(it.toLong()) }
            // Le finestre a cavallo dei bordi si ricompongono: sempre 31 giorni per anno.
            assertEquals("$target", 310, dates.size)
            assertEquals("$target", 310, dates.toSet().size)
            assertEquals("$target", setOf(12, 1), dates.map { it.monthValue }.toSet())
        }
    }

    @Test
    fun `il 29 febbraio ha una finestra piena in ogni anno`() {
        val data = history(2001, 2008) { it.toEpochDay().toDouble() }
        val dates = SeasonalPercentiles.sample(data, MonthDay.of(2, 29), 15).map { LocalDate.ofEpochDay(it.toLong()) }
        assertEquals(8 * 31, dates.size)
        assertTrue(LocalDate.of(2004, 2, 29) in dates && LocalDate.of(2004, 3, 15) in dates)
        assertTrue(LocalDate.of(2001, 2, 28) in dates && LocalDate.of(2001, 3, 15) in dates)
    }

    @Test
    fun `soglie dai percentili della distribuzione`() {
        // Un solo anno, finestra ±15 attorno al 16 luglio: valori 1..31.
        val data = history(2020, 2020) { if (it.monthValue == 7) it.dayOfMonth.toDouble() else 999.0 }
        val thresholds = SeasonalPercentiles.thresholds(
            data, MonthDay.of(7, 16), 15, ScaleDefinition.percentilePreset.boundaries,
        )!!
        listOf(4.0, 8.5, 13.0, 19.0, 23.5, 28.0).zip(thresholds).forEach { (e, a) -> assertEquals(e, a, 1e-9) }
        assertEquals(0, Bands.indexOf(3.9, thresholds))
        assertEquals(3, Bands.indexOf(16.0, thresholds))
        assertEquals(6, Bands.indexOf(28.0, thresholds))
    }

    @Test
    fun `calcola tutti i 366 giorni e segnala lo storico vuoto`() {
        assertEquals(366, SeasonalPercentiles.allMonthDays.toSet().size)
        val data = history(2001, 2001) { 1.0 }
        assertTrue(SeasonalPercentiles.allMonthDays.all {
            SeasonalPercentiles.thresholds(data, it, 15, listOf(50.0)) == listOf(1.0)
        })
        assertNull(SeasonalPercentiles.thresholds(emptyMap(), MonthDay.of(1, 1), 15, listOf(50.0)))
    }

    @Test
    fun `lo storico usa solo anni completi e consolidati`() {
        val range = SeasonalPercentiles.historyRange(20, rome, Instant.parse("2026-12-28T12:00:00Z"))
        assertEquals(DateRange(LocalDate.of(2006, 1, 1), LocalDate.of(2025, 12, 31)), range)
        // Il 3 gennaio il 31 dicembre non è ancora consolidato.
        assertEquals(2025, SeasonalPercentiles.historyRange(20, rome, Instant.parse("2027-01-03T12:00:00Z")).end.year)
        assertEquals(2026, SeasonalPercentiles.historyRange(20, rome, Instant.parse("2027-01-10T12:00:00Z")).end.year)
    }
}
