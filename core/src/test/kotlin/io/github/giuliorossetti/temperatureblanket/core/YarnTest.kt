package io.github.giuliorossetti.temperatureblanket.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YarnTest {
    private val start = LocalDate.of(2026, 1, 1)
    private fun period(days: Long) = DateRange(start, start.plusDays(days - 1))
    private val spec = BlanketSpec(100, 1, ballMetres = 50, sampleRowMetres = 5.0)

    @Test
    fun `un anno in filato aran diventa un plaid con una riga al giorno`() {
        val sizes = BlanketSizes.propose(365, YarnWeight.ARAN, Technique.STOCKINETTE)
        assertTrue(SizeProposal("Plaid", 120, 1, 152) in sizes)
        assertEquals(BlanketSpec(120, 1), BlanketSizes.default(365))
    }

    @Test
    fun `ogni periodo tecnica e filato hanno almeno una proposta valida`() {
        for (days in listOf(1L, 7, 31, 90, 365, 455, 1500)) for (w in YarnWeight.entries) for (t in Technique.entries) {
            val sizes = BlanketSizes.propose(days, w, t)
            assertTrue("$days $w $t", sizes.isNotEmpty())
            for (size in sizes) {
                val spec = BlanketSpec(size.widthCm, size.rowsPerDay, w, t)
                assertNull("$days $w $t", spec.problem())
                assertEquals(size.lengthCm.toDouble(), spec.lengthCm(days), 0.51)
            }
        }
        assertTrue(BlanketSizes.propose(90, YarnWeight.ARAN, Technique.STOCKINETTE).all { it.rowsPerDay > 1 })
    }

    @Test
    fun `una coperta gia tutta nota non usa lo storico`() {
        // 20 giorni a coppie: 10 righe e 5 cambi per colore, quindi 50 + 1,5 m e due gomitoli col margine.
        val known = period(20).dates().toList().associateWith { ((it.dayOfMonth - 1) / 2) % 2 }
        val result = YarnEstimator.estimate(period(20), known, 3, listOf(2020, 2021), spec) { _, _ -> error("non serve") }
        assertEquals(listOf(10, 10, 0), result.bands.map { it.knownDays })
        assertEquals(51.5, result.bands[0].expectedMetres, 1e-9)
        assertEquals(listOf(2, 2, 0), result.bands.map { it.balls })
        assertTrue(result.years.isEmpty())
        assertEquals(0, result.missingDays)
        assertFalse(result.bands[2].occasional)
    }

    @Test
    fun `i giorni futuri si stimano dagli anni passati`() {
        val known = period(10).dates().associateWith { 0 }
        // Dieci anni: in uno solo compare la fascia 2, negli altri i dieci giorni restanti sono di fascia 1.
        val years = (2011..2020).toList()
        val result = YarnEstimator.estimate(period(20), known, 3, years, spec) { year, _ -> if (year == 2015) 2 else 1 }
        assertEquals(10.0, result.bands[0].expectedDays, 1e-9)
        assertEquals(9.0, result.bands[1].expectedDays, 1e-9)
        assertEquals(1.0, result.bands[2].expectedDays, 1e-9)
        assertEquals(2, result.bands[1].balls)
        assertEquals("un colore di un anno su dieci non si compra subito", 0, result.bands[2].balls)
        assertTrue(result.bands[2].occasional)
        assertFalse(result.bands[1].occasional)
        assertEquals(10, result.sample.size)
        assertEquals(0, result.missingDays)
    }

    @Test
    fun `senza storico restano solo i giorni noti e lo si dichiara`() {
        val known = period(10).dates().associateWith { 0 }
        val result = YarnEstimator.estimate(period(30), known, 2, emptyList(), spec) { _, _ -> null }
        assertEquals(20, result.missingDays)
        assertEquals(10.0, result.bands[0].expectedDays, 1e-9)
    }

    @Test
    fun `un periodo a cavallo di piu anni ruota sullo storico`() {
        val asked = mutableSetOf<Pair<Int, Int>>()
        YarnEstimator.estimate(DateRange(LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 2)), emptyMap(), 1, listOf(2019, 2020), spec) { year, date ->
            asked += year to date.year
            0
        }
        assertEquals(setOf(2019 to 2026, 2020 to 2027, 2020 to 2026, 2019 to 2027), asked)
        assertEquals(LocalDate.of(2021, 2, 28), YarnEstimator.sameDay(LocalDate.of(2024, 2, 29), 2021))
    }

    @Test
    fun `il campione sostituisce la stima della tecnica`() {
        assertEquals(4.1, BlanketSpec(100, 1).metresPerDay, 1e-9)
        assertEquals(16.0, BlanketSpec(100, 2, technique = Technique.SINGLE_CROCHET).metresPerDay, 1e-9)
        assertEquals(10.0, spec.copy(rowsPerDay = 2).metresPerDay, 1e-9)
        assertNotNull(spec.copy(widthCm = 0).problem())
        assertNotNull(spec.copy(sampleRowMetres = -1.0).problem())
        assertNotNull(spec.copy(ballMetres = 0).problem())
    }
}
