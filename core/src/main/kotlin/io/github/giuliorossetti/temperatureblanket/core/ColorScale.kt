package io.github.giuliorossetti.temperatureblanket.core

enum class ScaleType { ABSOLUTE, SEASONAL_PERCENTILE }

/**
 * Fasce discrete: la fascia i copre [limite(i−1), limite(i)), con prima e ultima aperte.
 * Un valore uguale a un limite appartiene quindi alla fascia superiore.
 */
object Bands {
    const val MIN_BANDS = 2
    const val MAX_BANDS = 20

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
            t("Le fasce devono essere fra ${Bands.MIN_BANDS} e ${Bands.MAX_BANDS}.", "You need between ${Bands.MIN_BANDS} and ${Bands.MAX_BANDS} colours.")
        boundaries.size != colors.size - 1 -> t("Serve un limite fra ogni coppia di fasce.", "There must be a limit between each pair of colours.")
        boundaries.any { !it.isFinite() } -> t("Ogni limite deve essere un numero.", "Each limit must be a number.")
        boundaries.zipWithNext().any { (a, b) -> a >= b } -> t("I limiti devono essere in ordine crescente.", "The limits must go up in order.")
        type == ScaleType.SEASONAL_PERCENTILE && boundaries.any { it <= 0.0 || it >= 100.0 } ->
            t("I percentili devono essere compresi fra 0 e 100, estremi esclusi.", "Percentiles must be between 0 and 100, not including either end.")
        type == ScaleType.SEASONAL_PERCENTILE && historyYears !in 1..MAX_HISTORY_YEARS ->
            t("Lo storico deve essere fra 1 e $MAX_HISTORY_YEARS anni.", "Past years must be between 1 and $MAX_HISTORY_YEARS.")
        type == ScaleType.SEASONAL_PERCENTILE && windowDays !in 0..MAX_WINDOW_DAYS ->
            t("La finestra stagionale deve essere fra 0 e $MAX_WINDOW_DAYS giorni.", "The days around it must be between 0 and $MAX_WINDOW_DAYS.")
        else -> null
    }

    companion object {
        const val DEFAULT_HISTORY_YEARS = 20
        const val MAX_HISTORY_YEARS = 50
        const val DEFAULT_WINDOW_DAYS = 15
        const val MAX_WINDOW_DAYS = 60

        val absolutePreset = ScaleDefinition(
            ScaleType.ABSOLUTE,
            listOf(0.0, 5.0, 10.0, 15.0, 20.0, 25.0, 30.0, 35.0),
            Palette.coldToWarm(9),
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

/** Palette dal freddo al caldo: i colori intermedi sono interpolati per qualsiasi numero di fasce. */
enum class ColorRamp(private val italian: String, private val english: String, private vararg val anchors: Int) {
    /** Derivata da ColorBrewer RdYlBu, leggibile anche con daltonismo rosso-verde. */
    COLD_WARM("Inverno ed estate", "Winter and summer", 0x2F5DA8, 0x6FA3D4, 0xB5D9E8, 0xFBF0B9, 0xF9C46B, 0xEE7F4B, 0xBF2F35),
    RAINBOW("Arcobaleno", "Rainbow", 0x5E4FA2, 0x3288BD, 0x66C2A5, 0xE6F598, 0xFEE08B, 0xF46D43, 0x9E0142),
    VIRIDIS("Bosco e lago", "Woods and lake", 0x440154, 0x3B528B, 0x21918C, 0x5EC962, 0xFDE725),
    PASTEL("Zucchero filato", "Candyfloss", 0xA9B8E8, 0xB9DDEB, 0xD3EBD0, 0xFBF3C7, 0xFAD5B0, 0xF4B0A8),
    NATURAL("Lana naturale", "Natural wool", 0x3B4A5A, 0x7C93A3, 0xC9CFC8, 0xE9DDC3, 0xD3A56F, 0xA5613A, 0x5E2B20),
    BLUES("Mare", "Sea", 0xE6F0FA, 0x9CC3E6, 0x4A86C5, 0x12355B),
    ;

    val label: String get() = t(italian, english)

    fun colors(count: Int): List<Int> = Palette.interpolate(anchors, count)

    companion object {
        /** La palette da cui provengono esattamente questi colori, se nessuno è stato cambiato a mano. */
        fun of(colors: List<Int>): ColorRamp? =
            if (colors.isEmpty()) null else entries.find { it.colors(colors.size) == colors }
    }
}

object Palette {
    fun coldToWarm(count: Int): List<Int> = ColorRamp.COLD_WARM.colors(count)

    internal fun interpolate(anchors: IntArray, count: Int): List<Int> {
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

/**
 * Modifiche al numero di fasce. Una palette intatta si ridistribuisce sul nuovo numero; i colori
 * scelti a mano restano alle loro fasce. Le operazioni non possibili restituiscono null.
 */
object BandEditor {
    private const val STEP = 5.0

    fun addBelow(scale: ScaleDefinition): ScaleDefinition? {
        val first = scale.boundaries.first()
        val boundary = if (scale.type == ScaleType.ABSOLUTE) first - stepOf(scale.boundaries.take(2)) else first / 2
        return resized(scale, listOf(boundary) + scale.boundaries, listOf(scale.colors.first()) + scale.colors)
    }

    fun addAbove(scale: ScaleDefinition): ScaleDefinition? {
        val last = scale.boundaries.last()
        val boundary =
            if (scale.type == ScaleType.ABSOLUTE) last + stepOf(scale.boundaries.takeLast(2)) else (last + 100) / 2
        return resized(scale, scale.boundaries + boundary, scale.colors + scale.colors.last())
    }

    /** Divide a metà; le fasce estreme, che sono aperte, si dividono aggiungendo un limite all'esterno. */
    fun split(scale: ScaleDefinition, index: Int): ScaleDefinition? = when (index) {
        0 -> addBelow(scale)
        scale.boundaries.size -> addAbove(scale)
        else -> {
            val middle = (scale.boundaries[index - 1] + scale.boundaries[index]) / 2
            resized(
                scale,
                scale.boundaries.take(index) + middle + scale.boundaries.drop(index),
                scale.colors.take(index + 1) + scale.colors.drop(index),
            )
        }
    }

    /** I valori della fascia tolta passano a quella precedente o, per la prima, a quella seguente. */
    fun remove(scale: ScaleDefinition, index: Int): ScaleDefinition? {
        val boundary = (index - 1).coerceAtLeast(0)
        return resized(
            scale,
            scale.boundaries.filterIndexed { i, _ -> i != boundary },
            scale.colors.filterIndexed { i, _ -> i != index },
        )
    }

    /** Fasce tutte della stessa ampiezza fra due temperature, più le due estreme aperte. */
    fun uniform(scale: ScaleDefinition, from: Double, to: Double, width: Double): ScaleDefinition? {
        if (!from.isFinite() || !to.isFinite() || !width.isFinite() || width <= 0 || to <= from) return null
        // Tolleranza per ampiezze come 0,1, non rappresentabili esattamente.
        val steps = Math.floor((to - from) / width + 1e-9)
        if (steps + 2 > Bands.MAX_BANDS) return null
        val boundaries = List(steps.toInt() + 1) { from + it * width }
        val ramp = ColorRamp.of(scale.colors) ?: ColorRamp.COLD_WARM
        return scale.copy(boundaries = boundaries, colors = ramp.colors(boundaries.size + 1))
    }

    private fun stepOf(pair: List<Double>) = if (pair.size == 2) pair[1] - pair[0] else STEP

    private fun resized(scale: ScaleDefinition, boundaries: List<Double>, colors: List<Int>): ScaleDefinition? {
        if (colors.size !in Bands.MIN_BANDS..Bands.MAX_BANDS) return null
        return scale.copy(
            boundaries = boundaries,
            colors = ColorRamp.of(scale.colors)?.colors(colors.size) ?: colors,
        )
    }
}
