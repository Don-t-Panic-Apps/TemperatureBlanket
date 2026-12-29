package io.github.giuliorossetti.temperatureblanket.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatisticsTest {
    private val eps = 1e-9

    @Test
    fun `quantili con interpolazione lineare come NumPy`() {
        val x = listOf(1.0, 2.0, 3.0, 4.0)
        assertEquals(1.75, Statistics.quantile(x, 0.25), eps)
        assertEquals(2.5, Statistics.quantile(x, 0.5), eps)
        assertEquals(3.25, Statistics.quantile(x, 0.75), eps)
        assertEquals(1.0, Statistics.quantile(x, 0.0), eps)
        assertEquals(4.0, Statistics.quantile(x, 1.0), eps)
        assertEquals(7.0, Statistics.quantile(listOf(7.0), 0.25), eps)
    }

    @Test
    fun `media mediana e media IQR su valori calcolati a mano`() {
        // Q1 = 2,75 e Q3 = 6,25: restano 3, 4, 5, 6. L'ordine di ingresso non conta.
        val s = Statistics.compute(listOf(100.0, 1.0, 5.0, 2.0, 4.0, 3.0, 7.0, 6.0).map { it }, 8)!!
        assertEquals(16.0, s.mean, eps)
        assertEquals(4.5, s.median, eps)
        assertEquals(2.75, s.q1, eps)
        assertEquals(6.25, s.q3, eps)
        assertEquals(4.5, s.iqrMean, eps)
        assertEquals(1.0, s.min, eps)
        assertEquals(100.0, s.max, eps)
    }

    @Test
    fun `media IQR include gli estremi`() {
        // n = 5: Q1 = 2 e Q3 = 9 coincidono con osservazioni e vanno inclusi.
        val s = Statistics.compute(listOf(0.0, 2.0, 4.0, 9.0, 50.0), 5)!!
        assertEquals(2.0, s.q1, eps)
        assertEquals(9.0, s.q3, eps)
        assertEquals(5.0, s.iqrMean, eps)
    }

    @Test
    fun `casi limite della media IQR`() {
        assertEquals(3.0, Statistics.compute(List(24) { 3.0 }, 24)!!.iqrMean, eps)
        assertEquals(5.0, Statistics.compute(listOf(0.0, 10.0), 24)!!.iqrMean, eps)
        assertEquals(-4.0, Statistics.compute(listOf(-4.0), 24)!!.iqrMean, eps)
    }

    @Test
    fun `i valori mancanti non rendono completo il giorno`() {
        assertNull(Statistics.compute(emptyList(), 24))
        assertNull(Statistics.compute(listOf(Double.NaN), 24))
        val partial = Statistics.compute(List(23) { 1.0 } + Double.NaN, 24)!!
        assertEquals(23, partial.validHours)
        assertFalse(partial.isComplete)
        assertTrue(Statistics.compute(List(24) { 1.0 }, 24)!!.isComplete)
    }

    @Test
    fun `value restituisce l'aggregato richiesto`() {
        val s = Statistics.compute(listOf(0.0, 2.0, 4.0, 9.0, 50.0), 5)!!
        assertEquals(13.0, s.value(Aggregate.MEAN), eps)
        assertEquals(4.0, s.value(Aggregate.MEDIAN), eps)
        assertEquals(5.0, s.value(Aggregate.IQR_MEAN), eps)
    }
}
