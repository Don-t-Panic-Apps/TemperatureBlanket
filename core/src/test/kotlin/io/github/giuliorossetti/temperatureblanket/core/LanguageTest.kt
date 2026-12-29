package io.github.giuliorossetti.temperatureblanket.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LanguageTest {
    @After
    fun italian() {
        Language.current = Language.ITALIAN
    }

    @Test
    fun `le lingue sconosciute parlano inglese`() {
        assertEquals(Language.ITALIAN, Language.ofSystem("it"))
        assertEquals(Language.ENGLISH, Language.ofSystem("en"))
        assertEquals(Language.ENGLISH, Language.ofSystem("fr"))
    }

    @Test
    fun `nomi e messaggi seguono la lingua anche dopo averla cambiata`() {
        val sizes = BlanketSizes.propose(455, YarnWeight.ARAN, Technique.STOCKINETTE)
        assertEquals("Coperta", Model.BLANKET.label)
        Language.current = Language.ENGLISH
        assertEquals("Blanket", Model.BLANKET.label)
        assertEquals("Single bed", BlanketSizes.propose(455, YarnWeight.ARAN, Technique.STOCKINETTE).single { it.widthCm == 150 }.label)
        assertEquals(sizes.map { it.lengthCm }, BlanketSizes.propose(455, YarnWeight.ARAN, Technique.STOCKINETTE).map { it.lengthCm })
        assertNotEquals(ScaleDefinition.absolutePreset.copy(boundaries = emptyList()).problem(), null)
    }

    @Test
    fun `i colori hanno nomi diversi in entrambe le lingue`() {
        for (language in Language.entries) {
            Language.current = language
            for (ramp in ColorRamp.entries) {
                val names = ColorNames.of(ramp.colors(9))
                assertEquals(names.size, names.toSet().size)
                assertEquals(emptyList<String>(), names.filter { '/' in it })
            }
        }
        assertEquals(listOf("snow"), ColorNames.of(listOf(0xFFFFFF)))
    }
}
