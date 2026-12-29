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
        val known = period(20).dates().toList().associateWith { listOf(((it.dayOfMonth - 1) / 2) % 2) }
        val result = YarnEstimator.estimate(period(20).dates().toList(), known, 3, listOf(2020, 2021), spec) { _, _ -> error("non serve") }
        assertEquals(listOf(10, 10, 0), result.bands.map { it.knownDays })
        assertEquals(51.5, result.bands[0].expectedMetres, 1e-9)
        assertEquals(listOf(2, 2, 0), result.bands.map { it.balls })
        assertTrue(result.years.isEmpty())
        assertEquals(0, result.missingDays)
        assertFalse(result.bands[2].occasional)
    }

    @Test
    fun `i giorni futuri si stimano dagli anni passati`() {
        val known = period(10).dates().associateWith { listOf(0) }
        // Dieci anni: in uno solo compare la fascia 2, negli altri i dieci giorni restanti sono di fascia 1.
        val years = (2011..2020).toList()
        val result = YarnEstimator.estimate(period(20).dates().toList(), known, 3, years, spec) { year, _ -> listOf(if (year == 2015) 2 else 1) }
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
        val known = period(10).dates().associateWith { listOf(0) }
        val result = YarnEstimator.estimate(period(30).dates().toList(), known, 2, emptyList(), spec) { _, _ -> null }
        assertEquals(20, result.missingDays)
        assertEquals(10.0, result.bands[0].expectedDays, 1e-9)
    }

    @Test
    fun `un periodo a cavallo di piu anni ruota sullo storico`() {
        val asked = mutableSetOf<Pair<Int, Int>>()
        YarnEstimator.estimate(DateRange(LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 2)).dates().toList(), emptyMap(), 1, listOf(2019, 2020), spec) { year, date ->
            asked += year to date.year
            listOf(0)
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

    @Test
    fun `i quadrati riempiono la superficie con lo stesso filo delle righe`() {
        for (size in BlanketSizes.propose(365, YarnWeight.ARAN, Technique.STOCKINETTE, Pattern.SQUARES)) {
            val spec = BlanketSpec(size.widthCm, 1, pattern = Pattern.SQUARES, squareCm = size.squareCm)
            assertNull(spec.problem())
            assertEquals(size.lengthCm.toDouble(), spec.lengthCm(365), 1e-9)
            assertTrue(spec.columns * ((365 + spec.columns - 1) / spec.columns) >= 365)
        }
        // Un metro quadro: 100 quadrati da 10 cm oppure 240 righe larghe un metro.
        val squares = BlanketSpec(100, 1, pattern = Pattern.SQUARES, squareCm = 10)
        assertEquals(100.0, squares.lengthCm(100), 1e-9)
        assertEquals(240 * BlanketSpec(100, 1).metresPerDay, 100 * squares.metresPerDay, 1e-6)
        for (days in listOf(1L, 5, 40)) assertTrue(BlanketSizes.propose(days, YarnWeight.DK, Technique.GARTER, Pattern.SQUARES).isNotEmpty())
    }

    @Test
    fun `minima e massima usano due colori al giorno`() {
        val two = spec.copy(pattern = Pattern.MIN_MAX)
        assertEquals(10.0, two.metresPerDay, 1e-9)
        assertEquals(2 * spec.dayHeightCm, two.dayHeightCm, 1e-9)
        val known = period(10).dates().associateWith { listOf(0, 2) }
        val result = YarnEstimator.estimate(period(10).dates().toList(), known, 3, emptyList(), two) { _, _ -> null }
        assertEquals(listOf(10, 0, 10), result.bands.map { it.knownDays })
        assertEquals(10 * 5.0 + 10 * 0.3, result.bands[0].expectedMetres, 1e-9)
        assertEquals(1.2, spec.copy(sampleRowMetres = null, pattern = Pattern.ZIGZAG).metresPerDay / spec.copy(sampleRowMetres = null).metresPerDay, 1e-9)
    }

    @Test
    fun `la scorta dice quanto comprare e quando sta finendo`() {
        val needed = BandYarn(0, 0, 40.0, 200.0, 5, false)
        assertEquals(Stash(0, 5, 0, false), Stash.of(0, needed, 0.0, spec))
        assertEquals(Stash(2, 3, 20, false), Stash.of(2, needed, 0.0, spec))
        assertEquals(Stash(2, 3, 5, true), Stash.of(2, needed, 75.0, spec))
        assertEquals("comprati tutti: niente allarme a fine lavoro", false, Stash.of(5, needed, 230.0, spec).low)
        val done = mapOf(start to listOf(0), start.plusDays(1) to listOf(0), start.plusDays(2) to listOf(1))
        assertEquals(listOf(10.3, 5.3), YarnEstimator.worked(done, 2, spec).map { Math.round(it * 10) / 10.0 })
    }

    @Test
    fun `raggruppa le righe uguali di seguito`() {
        val todo = listOf(1, 1, 1, 0, 1).mapIndexed { i, band -> start.plusDays(i.toLong()) to listOf(band) }
        assertEquals(listOf(3, 1, 1), WorkRun.group(todo).map { it.dates.size })
        assertEquals(start.plusDays(3), WorkRun.group(todo)[1].dates.single())
        assertTrue(WorkRun.group(emptyList()).isEmpty())
    }

    @Test
    fun `punti per riga dalla larghezza`() {
        assertEquals(216, BlanketSpec(120, 1).stitches)
        assertEquals(54, BlanketSpec(30, 1, model = Model.SCARF).stitches)
        assertEquals(264, BlanketSpec(120, 1, YarnWeight.DK).stitches)
        assertEquals("il campione vince sui valori tipici", 240, BlanketSpec(120, 1, swatchStitches = 20.0).stitches)
        assertEquals(18, BlanketSpec(120, 1, pattern = Pattern.SQUARES).stitches)
        // 50 cm a 18 punti fanno 90: si arrotonda a 88, multiplo di 8. Lo zig-zag è multiplo di 12.
        assertEquals(88, BlanketSpec(50, 1, model = Model.HAT).stitches)
        assertEquals(0, BlanketSpec(120, 1, pattern = Pattern.ZIGZAG).stitches % 12)
        val swatch = BlanketSpec(120, 1, swatchRows = 20.0)
        assertEquals(182.5, swatch.lengthCm(365), 1e-9)
    }

    @Test
    fun `nessuna misura proposta e troppo corta per il suo nome`() {
        val year = BlanketSizes.propose(365, YarnWeight.ARAN, Technique.STOCKINETTE)
        assertTrue("152 cm non coprono un letto", year.none { it.label == "Letto singolo" })
        assertEquals("Letto singolo", BlanketSizes.propose(455, YarnWeight.ARAN, Technique.STOCKINETTE).single { it.widthCm == 150 }.label)
    }

    @Test
    fun `sciarpa e cappellino`() {
        assertEquals(BlanketSpec(30, 1, model = Model.SCARF), BlanketSizes.default(365, Model.SCARF))
        val hat = BlanketSizes.default(365, Model.HAT)
        assertEquals(Cadence.WEEK, hat.cadence)
        assertEquals(50, hat.widthCm)
        assertEquals(22.0, hat.lengthCm(53), 0.5)
        assertEquals(Cadence.DAY, BlanketSizes.default(53, Model.HAT).cadence)
        assertTrue("un giro al giorno per un anno è troppo", BlanketSizes.propose(365, BlanketSpec(50, 1, model = Model.HAT)).isEmpty())
        assertNotNull(hat.copy(pattern = Pattern.SQUARES).problem())
        for (model in Model.entries) for (days in listOf(1L, 30, 365, 1500)) assertNull("$model $days", BlanketSizes.default(days, model).problem())
    }

    @Test
    fun `lo schema dell'utente finisce con le sue righe`() {
        val mine = BlanketSpec(50, 2, model = Model.CUSTOM, customStitches = 90, customRows = 145)
        assertEquals(90, mine.stitches)
        assertEquals(50.0, mine.actualWidthCm, 1e-9)
        assertEquals(73, mine.units(period(365)).size)
        assertEquals(20, mine.units(period(20)).size)
        assertEquals(4.1 * 0.5, mine.metresPerRow, 1e-9)
        assertNotNull(mine.copy(customStitches = null).problem())
        assertNotNull(mine.copy(customRows = 0).problem())
    }

    @Test
    fun `una riga a settimana`() {
        val weekly = BlanketSpec(50, 1, model = Model.HAT, cadence = Cadence.WEEK)
        val units = weekly.units(period(365))
        assertEquals(53, units.size)
        assertEquals(7L, units.first().days)
        assertEquals(1L, units.last().days)
        assertEquals(1, weekly.units(period(3)).size)
    }
}
