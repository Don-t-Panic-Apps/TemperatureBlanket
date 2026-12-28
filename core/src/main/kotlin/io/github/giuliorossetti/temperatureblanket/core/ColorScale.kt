package io.github.giuliorossetti.temperatureblanket.core

enum class ScaleType { ABSOLUTE, SEASONAL_PERCENTILE }

/**
 * Fasce discrete: la fascia i copre [limite(i−1), limite(i)), con prima e ultima aperte.
 * Un valore uguale a un limite appartiene quindi alla fascia superiore.
 */
object Bands {
    const val MIN_BANDS = 2
    const val MAX_BANDS = 12

    /** I limiti possono coincidere (percentili di una distribuzione con valori ripetuti). */
    fun indexOf(value: Double, boundaries: List<Double>): Int = boundaries.count { value >= it }
}

/** Definizione scelta dall'utente. I limiti sono °C oppure percentili, secondo il tipo. */
data class ScaleDefinition(
    val type: ScaleType,
    val boundaries: List<Double>,
    val colors: List<Int>,
    val historyYears: Int = DEFAULT_HISTORY_YEARS,
    val windowDays: Int = DEFAULT_WINDOW_DAYS,
) {
    /** Primo problema riscontrato, oppure null se la definizione è valida. */
    fun problem(): String? = when {
        colors.size !in Bands.MIN_BANDS..Bands.MAX_BANDS ->
            "Le fasce devono essere fra ${Bands.MIN_BANDS} e ${Bands.MAX_BANDS}."
        boundaries.size != colors.size - 1 -> "Serve un limite fra ogni coppia di fasce."
        boundaries.any { !it.isFinite() } -> "Ogni limite deve essere un numero."
        boundaries.zipWithNext().any { (a, b) -> a >= b } -> "I limiti devono essere in ordine crescente."
        type == ScaleType.SEASONAL_PERCENTILE && boundaries.any { it <= 0.0 || it >= 100.0 } ->
            "I percentili devono essere compresi fra 0 e 100, estremi esclusi."
        type == ScaleType.SEASONAL_PERCENTILE && historyYears !in 1..MAX_HISTORY_YEARS ->
            "Lo storico deve essere fra 1 e $MAX_HISTORY_YEARS anni."
        type == ScaleType.SEASONAL_PERCENTILE && windowDays !in 0..MAX_WINDOW_DAYS ->
            "La finestra stagionale deve essere fra 0 e $MAX_WINDOW_DAYS giorni."
        else -> null
    }

    companion object {
        const val DEFAULT_HISTORY_YEARS = 20
        const val MAX_HISTORY_YEARS = 50
        const val DEFAULT_WINDOW_DAYS = 15
        const val MAX_WINDOW_DAYS = 60

        val absolutePreset = ScaleDefinition(
            ScaleType.ABSOLUTE,
            listOf(0.0, 5.0, 10.0, 15.0, 20.0, 25.0),
            Palette.coldToWarm(7),
        )
        val percentilePreset = ScaleDefinition(
            ScaleType.SEASONAL_PERCENTILE,
            listOf(10.0, 25.0, 40.0, 60.0, 75.0, 90.0),
            Palette.coldToWarm(7),
        )

        fun preset(type: ScaleType) = when (type) {
            ScaleType.ABSOLUTE -> absolutePreset
            ScaleType.SEASONAL_PERCENTILE -> percentilePreset
        }
    }
}

object Palette {
    /** Divergente blu → crema → rosso (derivata da ColorBrewer RdYlBu), leggibile anche con daltonismo rosso-verde. */
    private val anchors = intArrayOf(0x2F5DA8, 0x6FA3D4, 0xB5D9E8, 0xFBF0B9, 0xF9C46B, 0xEE7F4B, 0xBF2F35)

    fun coldToWarm(count: Int): List<Int> {
        require(count >= 1)
        if (count == 1) return listOf(opaque(anchors[anchors.size / 2]))
        return List(count) { i ->
            val position = i.toDouble() * (anchors.size - 1) / (count - 1)
            val low = position.toInt().coerceAtMost(anchors.size - 2)
            opaque(blend(anchors[low], anchors[low + 1], position - low))
        }
    }

    /** Bianco o nero, secondo quale contrasta di più (luminanza relativa WCAG). */
    fun contentColorFor(argb: Int): Int {
        val luminance = luminance(argb)
        val onBlack = (luminance + 0.05) / 0.05
        val onWhite = 1.05 / (luminance + 0.05)
        return if (onBlack >= onWhite) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    }

    fun toHex(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)

    fun fromHex(text: String): Int? {
        val digits = text.trim().removePrefix("#")
        if (digits.length != 6 || digits.any { it.digitToIntOrNull(16) == null }) return null
        return opaque(digits.toInt(16))
    }

    private fun opaque(rgb: Int) = rgb or 0xFF000000.toInt()

    private fun blend(a: Int, b: Int, t: Double): Int = intArrayOf(16, 8, 0).fold(0) { acc, shift ->
        val from = a shr shift and 0xFF
        val to = b shr shift and 0xFF
        acc or (Math.round(from + (to - from) * t).toInt() shl shift)
    }

    private fun luminance(argb: Int): Double {
        fun channel(shift: Int): Double {
            val c = (argb shr shift and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
