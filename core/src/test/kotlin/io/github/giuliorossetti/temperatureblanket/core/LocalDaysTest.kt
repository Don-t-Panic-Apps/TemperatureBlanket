package io.github.giuliorossetti.temperatureblanket.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalDaysTest {
    private val rome = ZoneId.of("Europe/Rome")
    private fun d(text: String) = LocalDate.parse(text)
    private fun hours(date: String, zone: ZoneId) = LocalDays.expectedTimestamps(d(date), zone).size

    @Test
    fun `il cambio dell'ora produce giorni di 23 e 25 ore`() {
        assertEquals(24, hours("2026-03-28", rome))
        assertEquals(23, hours("2026-03-29", rome))
        assertEquals(24, hours("2026-03-30", rome))
        assertEquals(25, hours("2026-10-25", rome))
        assertEquals(23, hours("2026-03-08", ZoneId.of("America/New_York")))
        assertEquals(25, hours("2026-11-01", ZoneId.of("America/New_York")))
    }

    @Test
    fun `fusi con offset non intero`() {
        assertEquals(24, hours("2026-06-01", ZoneId.of("Asia/Kolkata")))
        assertEquals(24, hours("2026-06-01", ZoneId.of("Asia/Kathmandu")))
        // Lord Howe sposta l'orologio di mezz'ora: 24,5 ore reali.
        val total = hours("2026-04-05", ZoneId.of("Australia/Lord_Howe"))
        assertTrue(total == 24 || total == 25)
    }

    @Test
    fun `giorni consecutivi non condividono ne perdono ore`() {
        val all = DateRange(d("2026-10-20"), d("2026-10-30")).dates()
            .flatMap { LocalDays.expectedTimestamps(it, rome) }.toList()
        assertEquals(all.size, all.toSet().size)
        assertTrue(all.zipWithNext().all { (a, b) -> b - a == 3600L })
    }

    @Test
    fun `ogni ora attesa appartiene al giorno locale`() {
        for (date in listOf("2026-03-29", "2026-10-25")) {
            assertTrue(LocalDays.expectedTimestamps(d(date), rome).all { LocalDays.dateOf(it, rome) == d(date) })
        }
    }

    @Test
    fun `le date UTC richieste coprono il giorno locale`() {
        val day = DateRange(d("2026-07-10"), d("2026-07-10"))
        assertEquals(DateRange(d("2026-07-09"), d("2026-07-10")), LocalDays.utcDatesCovering(day, rome))
        assertEquals(
            DateRange(d("2026-07-10"), d("2026-07-11")),
            LocalDays.utcDatesCovering(day, ZoneId.of("America/Los_Angeles")),
        )
    }

    @Test
    fun `le statistiche ignorano le ore dei giorni adiacenti`() {
        val date = d("2026-10-25")
        val inside = LocalDays.expectedTimestamps(date, rome)
        val samples = inside.associateWith { 10.0 } + mapOf(inside.first() - 3600 to 99.0, inside.last() + 3600 to 99.0)
        val s = LocalDays.statistics(date, rome, samples)!!
        assertEquals(10.0, s.mean, 1e-9)
        assertEquals(25, s.validHours)
        assertTrue(s.isComplete)
        assertFalse(LocalDays.statistics(date, rome, samples - inside[7])!!.isComplete)
    }

    @Test
    fun `il giorno e trascorso solo alla mezzanotte della localita`() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val date = d("2026-05-01")
        assertFalse(LocalDays.isElapsed(date, tokyo, Instant.parse("2026-05-01T14:59:59Z")))
        assertTrue(LocalDays.isElapsed(date, tokyo, Instant.parse("2026-05-01T15:00:00Z")))
        assertFalse(LocalDays.isElapsed(date, rome, Instant.parse("2026-05-01T15:00:00Z")))
    }

    @Test
    fun `la suddivisione in lotti copre tutto senza sovrapporsi`() {
        val range = DateRange(d("2020-01-01"), d("2022-03-05"))
        val chunks = range.chunked(366)
        assertEquals(range.dates().toList(), chunks.flatMap { it.dates().toList() })
    }
}
