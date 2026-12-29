package io.github.giuliorossetti.temperatureblanket.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorNamesTest {
    @Test
    fun `nomi riconoscibili per la palette predefinita`() {
        assertEquals(
            listOf("genziana", "azzurro cielo", "ghiaccio", "burro", "miele", "zucca", "ciliegia"),
            ColorNames.of(ColorRamp.COLD_WARM.colors(7)),
        )
    }

    @Test
    fun `colori diversi hanno nomi diversi in ogni palette`() {
        for (ramp in ColorRamp.entries) for (count in Bands.MIN_BANDS..Bands.MAX_BANDS) {
            assertEquals("$ramp $count", count, ColorNames.of(ramp.colors(count)).toSet().size)
        }
        assertEquals(emptyList<String>(), ColorNames.of(emptyList()))
        assertEquals(listOf("neve", "neve"), ColorNames.of(listOf(-1, -1)))
    }
}
