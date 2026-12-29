package io.github.giuliorossetti.temperatureblanket.core

import kotlin.math.floor

/** Aggregato giornaliero selezionabile dall'utente. */
enum class Aggregate { MEAN, MEDIAN, IQR_MEAN }

/** Temperatura (°C) rilevata a un istante non ambiguo. */
data class HourlySample(val epochSecond: Long, val temperature: Double)

/** Statistiche delle temperature orarie disponibili in un giorno civile. */
data class DayStatistics(
    val mean: Double,
    val median: Double,
    val iqrMean: Double,
    val q1: Double,
    val q3: Double,
    val min: Double,
    val max: Double,
    val validHours: Int,
    val expectedHours: Int,
) {
    /** Solo un giorno con tutte le ore attese può essere colorato. */
    val isComplete: Boolean get() = expectedHours > 0 && validHours == expectedHours

    fun value(aggregate: Aggregate): Double = when (aggregate) {
        Aggregate.MEAN -> mean
        Aggregate.MEDIAN -> median
        Aggregate.IQR_MEAN -> iqrMean
    }
}

object Statistics {

    /**
     * Quantile con interpolazione lineare (Hyndman–Fan tipo 7, il default di NumPy e R):
     * h = (n − 1)·p, risultato = x[⌊h⌋] + (h − ⌊h⌋)·(x[⌊h⌋+1] − x[⌊h⌋]).
     */
    fun quantile(sorted: List<Double>, p: Double): Double {
        require(sorted.isNotEmpty()) { "Nessuna osservazione" }
        require(p in 0.0..1.0) { "Probabilità fuori da [0, 1]: $p" }
        val h = (sorted.size - 1) * p
        val low = floor(h).toInt()
        val high = minOf(low + 1, sorted.lastIndex)
        return sorted[low] + (h - low) * (sorted[high] - sorted[low])
    }

    /** Restituisce null se non c'è alcuna osservazione valida. */
    fun compute(temperatures: List<Double>, expectedHours: Int): DayStatistics? {
        val sorted = temperatures.filter { it.isFinite() }.sorted()
        if (sorted.isEmpty()) return null
        val q1 = quantile(sorted, 0.25)
        val q3 = quantile(sorted, 0.75)
        val median = quantile(sorted, 0.5)
        // Con due sole osservazioni distinte nessuna cade in [Q1, Q3]: si ripiega sulla mediana.
        val central = sorted.filter { it in q1..q3 }
        return DayStatistics(
            mean = sorted.average(),
            median = median,
            iqrMean = if (central.isEmpty()) median else central.average(),
            q1 = q1,
            q3 = q3,
            min = sorted.first(),
            max = sorted.last(),
            validHours = sorted.size,
            expectedHours = expectedHours,
        )
    }
}
