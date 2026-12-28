package io.github.giuliorossetti.temperatureblanket.core

/**
 * Finestra scorrevole di un minuto sul peso delle chiamate.
 *
 * Open-Meteo conta come più chiamate le richieste oltre due settimane: vent'anni di storico orario
 * valgono centinaia di chiamate e, senza freno, supererebbero il limite gratuito al minuto.
 */
class CallBudget(private val maxPerMinute: Double = 400.0) {
    private val spent = ArrayDeque<Pair<Long, Double>>()

    /** Millisecondi da attendere prima di spendere [weight]; se 0 la spesa è già registrata. */
    @Synchronized
    fun tryAcquire(weight: Double, nowMillis: Long): Long {
        while (spent.isNotEmpty() && nowMillis - spent.first().first >= WINDOW_MILLIS) spent.removeFirst()
        if (spent.isEmpty() || spent.sumOf { it.second } + weight <= maxPerMinute) {
            spent.addLast(nowMillis to weight)
            return 0
        }
        return (WINDOW_MILLIS - (nowMillis - spent.first().first)).coerceAtLeast(1)
    }

    companion object {
        private const val WINDOW_MILLIS = 60_000L

        /** Stima prudente: una chiamata ogni due settimane iniziate. */
        fun weightOf(days: Long): Double = ((days + 13) / 14).coerceAtLeast(1).toDouble()
    }
}
