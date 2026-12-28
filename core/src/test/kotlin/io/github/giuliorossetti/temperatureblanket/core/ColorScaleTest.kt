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
            25.0 to 6, 40.0 to 6,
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
    fun `i preset sono validi e hanno sette fasce`() {
        for (preset in listOf(absolute, ScaleDefinition.percentilePreset)) {
            assertNull(preset.problem())
            assertEquals(7, preset.colors.distinct().size)
        }
    }

    @Test
    fun `rifiuta definizioni incoerenti`() {
        assertNotNull(absolute.copy(boundaries = listOf(0.0, 5.0, 5.0, 15.0, 20.0, 25.0)).problem())
        assertNotNull(absolute.copy(boundaries = listOf(0.0, 5.0)).problem())
        assertNotNull(absolute.copy(boundaries = emptyList(), colors = Palette.coldToWarm(1)).problem())
        assertNotNull(absolute.copy(boundaries = listOf(0.0, 5.0, 10.0, 15.0, 20.0, Double.NaN)).problem())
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
    fun `esadecimali e contrasto`() {
        assertEquals("#2F5DA8", Palette.toHex(Palette.fromHex("#2f5da8")!!))
        assertNull(Palette.fromHex("#12345"))
        assertNull(Palette.fromHex("zzzzzz"))
        assertEquals(0xFFFFFFFF.toInt(), Palette.contentColorFor(0xFF000080.toInt()))
        assertEquals(0xFF000000.toInt(), Palette.contentColorFor(0xFFFBF0B9.toInt()))
    }
}
