package io.github.giuliorossetti.temperatureblanket.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShadesTest {
    private fun line(name: String, vararg shades: Pair<String, Int>, weight: YarnWeight = YarnWeight.DK) =
        YarnLine("Marca", name, weight, 100, 50, "https://example.com", shades.map { Shade(it.first, it.second) })

    @Test
    fun `CIEDE2000 coincide con i dati di riferimento di Sharma`() {
        // Sharma, Wu, Dalal 2005: coppie scelte per i casi delicati di tinta e rotazione.
        val cases = listOf(
            Triple(Lab(50.0, 2.6772, -79.7751), Lab(50.0, 0.0, -82.7485), 2.0425),
            Triple(Lab(50.0, -1.3802, -84.2814), Lab(50.0, 0.0, -82.7485), 1.0000),
            Triple(Lab(50.0, 0.0, 0.0), Lab(50.0, -1.0, 2.0), 2.3669),
            Triple(Lab(50.0, 2.49, -0.001), Lab(50.0, -2.49, 0.0009), 7.1792),
            Triple(Lab(50.0, 2.5, 0.0), Lab(73.0, 25.0, -18.0), 27.1492),
            Triple(Lab(50.0, 2.5, 0.0), Lab(56.0, -27.0, -3.0), 31.9030),
            Triple(Lab(60.2574, -34.0099, 36.2677), Lab(60.4626, -34.1751, 39.4387), 1.2644),
            Triple(Lab(2.0776, 0.0795, -1.1350), Lab(0.9033, -0.0636, -0.5514), 0.9082),
        )
        for ((a, b, expected) in cases) {
            assertEquals(expected, a.differenceFrom(b), 1e-4)
            assertEquals(expected, b.differenceFrom(a), 1e-4)
        }
    }

    @Test
    fun `conversione da sRGB`() {
        val red = Lab.of(0xFF0000)
        assertEquals(53.24, red.l, 0.01)
        assertEquals(80.09, red.a, 0.02)
        assertEquals(67.20, red.b, 0.02)
        assertEquals(100.0, Lab.of(0xFFFFFF).l, 1e-3)
        assertEquals(0.0, Lab.of(0x000000).l, 1e-9)
    }

    @Test
    fun `una linea assegna tinte diverse a colori diversi`() {
        val poor = line("Pochi", "Rosso" to 0xFF0000, "Blu" to 0x0000FF)
        val rich = line("Tanti", "Rosso" to 0xF00000, "Mattone" to 0xC03020, "Blu" to 0x0000F0)
        val catalog = YarnCatalog(listOf(poor, rich, line("Grosso", "Rosso" to 0xFF0000, weight = YarnWeight.CHUNKY)))
        val colors = listOf(0xFF0000, 0xE80808, 0x0000FF)
        assertNull(catalog.assign(colors, poor))
        val matches = catalog.linesFor(colors, YarnWeight.DK)
        assertEquals(listOf("Tanti"), matches.map { it.line.name })
        assertEquals(3, matches.single().shades.map { it.shade.name }.toSet().size)
        assertEquals("Blu", matches.single().shades.last().shade.name)
        assertEquals(listOf("Rosso", "Mattone", "Blu"), catalog.closest(0xFF0000, rich).map { it.shade.name })
    }

    @Test
    fun `il catalogo distribuito e valido e copre ogni spessore e palette`() {
        val file = listOf("app/src/main/assets/filati.tsv", "../app/src/main/assets/filati.tsv").map(::File).first(File::exists)
        val catalog = file.useLines(block = YarnCatalog::parse)
        assertTrue(catalog.lines.size > 40)
        for (line in catalog.lines) {
            assertTrue(line.fullName, line.ballMetres in 30..2000 && line.ballGrams in 25..500)
            assertTrue(line.fullName, line.url.startsWith("https://"))
            assertTrue(line.fullName, line.shades.size >= 15 && line.shades.none { it.name.isBlank() })
        }
        assertEquals(300, catalog.lines.single { it.fullName == "Scheepjes Colour Crafter" }.ballMetres)
        for (weight in YarnWeight.entries) for (ramp in ColorRamp.entries) {
            val best = catalog.linesFor(ramp.colors(9), weight)
            assertTrue("$weight $ramp", best.size >= 5)
            assertEquals(9, best.first().shades.map { it.shade }.toSet().size)
        }
        val best = catalog.linesFor(ColorRamp.COLD_WARM.colors(9), YarnWeight.DK).first()
        println("Miglior DK: ${best.line.fullName} ${best.difference} ${best.shades.map { it.shade.name }}")
        assertTrue("${best.difference}", best.difference < 10)
    }
}
