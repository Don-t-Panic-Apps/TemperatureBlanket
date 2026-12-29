package io.github.giuliorossetti.temperatureblanket.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ColorScaleTest {
    private val absolute = ScaleDefinition.absolutePreset

    @Test
    fun `assegna le fasce del preset assoluto`() {
        val expected = mapOf(
            -10.0 to 0, -0.01 to 0, 0.0 to 1, 4.99 to 1, 5.0 to 2, 12.0 to 3, 19.9 to 4, 20.0 to 5, 24.99 to 5,
            25.0 to 6, 30.0 to 7, 34.9 to 7, 35.0 to 8, 45.0 to 8,
        )
        expected.forEach { (value, band) ->
            assertEquals("valore $value", band, Bands.indexOf(value, absolute.boundaries))
        }
    }

    @Test
    fun `limiti coincidenti saltano la fascia vuota`() {
        assertEquals(2, Bands.indexOf(3.0, listOf(3.0, 3.0, 8.0)))
        assertEquals(0, Bands.indexOf(2.9, listOf(3.0, 3.0, 8.0)))
    }

    @Test
    fun `i preset sono validi con un colore per fascia`() {
        for (preset in listOf(absolute, ScaleDefinition.percentilePreset)) {
            assertNull(preset.problem())
            assertEquals(preset.boundaries.size + 1, preset.colors.distinct().size)
        }
    }

    @Test
    fun `rifiuta definizioni incoerenti`() {
        assertNotNull(absolute.copy(boundaries = listOf(0.0, 5.0, 5.0, 15.0, 20.0, 25.0, 30.0, 35.0)).problem())
        assertNotNull(absolute.copy(boundaries = listOf(0.0, 5.0)).problem())
        assertNotNull(absolute.copy(boundaries = emptyList(), colors = Palette.coldToWarm(1)).problem())
        assertNotNull(absolute.copy(boundaries = listOf(0.0, 5.0, 10.0, 15.0, 20.0, 25.0, 30.0, Double.NaN)).problem())
        val percentile = ScaleDefinition.percentilePreset
        assertNotNull(percentile.copy(boundaries = listOf(0.0, 25.0, 40.0, 60.0, 75.0, 90.0)).problem())
        assertNotNull(percentile.copy(historyYears = 0).problem())
        assertNotNull(percentile.copy(windowDays = 90).problem())
    }

    @Test
    fun `la palette si adatta al numero di fasce`() {
        for (count in Bands.MIN_BANDS..Bands.MAX_BANDS) {
            val colors = Palette.coldToWarm(count)
            assertEquals(count, colors.distinct().size)
            assertEquals(Palette.coldToWarm(7).first(), colors.first())
            assertEquals(Palette.coldToWarm(7).last(), colors.last())
        }
    }

    @Test
    fun `ogni palette ha colori distinti e si riconosce dai colori`() {
        for (ramp in ColorRamp.entries) for (count in Bands.MIN_BANDS..Bands.MAX_BANDS) {
            assertEquals("$ramp $count", count, ramp.colors(count).distinct().size)
            assertEquals(ramp, ColorRamp.of(ramp.colors(count)))
        }
        assertNull(ColorRamp.of(absolute.colors.reversed()))
    }

    @Test
    fun `aggiunge divide e toglie fasce ridistribuendo la palette`() {
        val base = absolute.copy(boundaries = listOf(0.0, 5.0, 15.0), colors = ColorRamp.VIRIDIS.colors(4))
        fun check(expected: List<Double>, actual: ScaleDefinition?) {
            assertEquals(expected, actual!!.boundaries)
            assertEquals(ColorRamp.VIRIDIS.colors(expected.size + 1), actual.colors)
            assertNull(actual.problem())
        }
        check(listOf(0.0, 5.0, 15.0, 25.0), BandEditor.addAbove(base))
        check(listOf(-5.0, 0.0, 5.0, 15.0), BandEditor.addBelow(base))
        check(listOf(0.0, 5.0, 10.0, 15.0), BandEditor.split(base, 2))
        check(listOf(0.0, 5.0, 15.0, 25.0), BandEditor.split(base, 3))
        check(listOf(5.0, 15.0), BandEditor.remove(base, 0))
        check(listOf(0.0, 15.0), BandEditor.remove(base, 2))
        check(listOf(0.0, 5.0), BandEditor.remove(base, 3))
    }

    @Test
    fun `i colori scelti a mano restano alle loro fasce`() {
        val base = absolute.copy(boundaries = listOf(0.0, 10.0), colors = listOf(1, 2, 3))
        assertEquals(listOf(1, 2, 2, 3), BandEditor.split(base, 1)!!.colors)
        assertEquals(listOf(1, 2, 3, 3), BandEditor.addAbove(base)!!.colors)
        assertEquals(listOf(1, 3), BandEditor.remove(base, 1)!!.colors)
    }

    @Test
    fun `rispetta il numero di fasce e i limiti dei percentili`() {
        var scale = ScaleDefinition.percentilePreset
        while (true) scale = BandEditor.addAbove(scale) ?: break
        assertEquals(Bands.MAX_BANDS, scale.colors.size)
        assertNull(scale.problem())
        assertNull(BandEditor.addBelow(ScaleDefinition.percentilePreset)!!.problem())
        assertNull(BandEditor.remove(absolute.copy(boundaries = listOf(0.0), colors = listOf(1, 2)), 0))
    }

    @Test
    fun `genera fasce uniformi`() {
        val scale = BandEditor.uniform(absolute, -5.0, 35.0, 2.5)!!
        assertEquals(17, scale.boundaries.size)
        assertEquals(-5.0, scale.boundaries.first(), 1e-9)
        assertEquals(35.0, scale.boundaries.last(), 1e-9)
        assertNull(scale.problem())
        assertEquals(4, BandEditor.uniform(absolute, 0.0, 0.3, 0.1)!!.boundaries.size)
        assertNull(BandEditor.uniform(absolute, 0.0, 40.0, 1.0))
        assertNull(BandEditor.uniform(absolute, 10.0, 0.0, 1.0))
        assertNull(BandEditor.uniform(absolute, 0.0, 10.0, 0.0))
    }

    @Test
    fun `esadecimali e contrasto`() {
        assertEquals("#2F5DA8", Palette.toHex(Palette.fromHex("#2f5da8")!!))
        assertNull(Palette.fromHex("#12345"))
        assertNull(Palette.fromHex("zzzzzz"))
        assertEquals(0xFFFFFFFF.toInt(), Palette.contentColorFor(0xFF000080.toInt()))
        assertEquals(0xFF000000.toInt(), Palette.contentColorFor(0xFFFBF0B9.toInt()))
    }
}
