package io.github.giuliorossetti.temperatureblanket.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class YarnWeight(private val italian: String, private val english: String, val ballGrams: Int, val ballMetres: Int) {
    FINE("Sottile", "Fine", 50, 160),
    DK("Medio (DK)", "Medium (DK)", 50, 115),
    ARAN("Aran", "Aran", 50, 85),
    CHUNKY("Grosso", "Chunky", 100, 105),
    ;

    val label: String get() = t(italian, english)
}

/**
 * @property widthsPerRow filo di una riga, in multipli della larghezza
 * @property stitches punti in dieci centimetri per ciascun [YarnWeight], nell'ordine
 * @property rows righe in dieci centimetri, nello stesso ordine
 * @property chains catenelle in più da avviare all'uncinetto; null ai ferri
 */
enum class Technique(
    private val italian: String,
    private val english: String,
    val widthsPerRow: Double,
    private val stitches: List<Int>,
    private val rows: List<Int>,
    val chains: Int?,
) {
    STOCKINETTE("Maglia rasata", "Stockinette", 4.1, listOf(28, 22, 18, 14), listOf(36, 30, 24, 18), null),
    GARTER("Legaccio", "Garter stitch", 4.1, listOf(26, 21, 17, 13), listOf(52, 44, 36, 26), null),
    SINGLE_CROCHET("Maglia bassa", "Single crochet (UK double)", 8.0, listOf(22, 17, 14, 11), listOf(24, 20, 16, 12), 1),
    DOUBLE_CROCHET("Maglia alta", "Double crochet (UK treble)", 14.0, listOf(22, 17, 14, 11), listOf(12, 10, 8, 6), 3),
    ;

    val label: String get() = t(italian, english)

    fun stitchesIn10cm(weight: YarnWeight): Double = stitches[weight.ordinal].toDouble()
    fun rowsIn10cm(weight: YarnWeight): Double = rows[weight.ordinal].toDouble()
}

/** Che cosa si sta lavorando. */
enum class Model(private val italian: String, private val english: String) {
    BLANKET("Coperta", "Blanket"),
    SCARF("Sciarpa", "Scarf"),

    /** Lavorato in tondo: la larghezza è il giro testa, le righe sono giri. */
    HAT("Cappellino", "Hat"),

    /** Punti e righe vengono da uno schema dell'utente: l'app dà solo i colori. */
    CUSTOM("Modello mio", "My own pattern"),
    ;

    val label: String get() = t(italian, english)

    /** I disegni che hanno senso per questo modello. */
    val patterns: List<Pattern>
        get() = when (this) {
            BLANKET, SCARF -> Pattern.entries
            HAT -> listOf(Pattern.ROWS, Pattern.ZIGZAG, Pattern.MIN_MAX)
            CUSTOM -> listOf(Pattern.ROWS, Pattern.MIN_MAX)
        }
}

/** Quanto tempo racconta ogni riga. */
enum class Cadence(private val italian: String, private val english: String, val days: Int) {
    DAY("Ogni giorno", "Every day", 1),
    WEEK("Ogni settimana", "Every week", 7),
    ;

    val label: String get() = t(italian, english)
}

/**
 * @property strands colori per giorno
 * @property yarnFactor filo in più rispetto a una riga dritta della stessa larghezza
 */
enum class Pattern(private val italian: String, private val english: String, val strands: Int, val yarnFactor: Double) {
    ROWS("A righe", "Stripes", 1, 1.0),
    ZIGZAG("A zig-zag", "Zigzag", 1, 1.2),
    SQUARES("A quadrati", "Squares", 1, 1.0),
    MIN_MAX("Minima e massima", "Lowest and highest", 2, 1.0),
    ;

    val label: String get() = t(italian, english)
}

/** Misure e filato della coperta; la lunghezza dipende da quanto si lavora ogni giorno. */
data class BlanketSpec(
    val widthCm: Int,
    val rowsPerDay: Int,
    val weight: YarnWeight = YarnWeight.ARAN,
    val technique: Technique = Technique.STOCKINETTE,
    val ballMetres: Int = weight.ballMetres,
    /** Filo misurato su una riga di campione; sostituisce la stima della tecnica. */
    val sampleRowMetres: Double? = null,
    val pattern: Pattern = Pattern.ROWS,
    /** Lato di un quadrato; conta solo per [Pattern.SQUARES]. */
    val squareCm: Int = DEFAULT_SQUARE_CM,
    val model: Model = Model.BLANKET,
    val cadence: Cadence = Cadence.DAY,
    /** Punti e righe contati in dieci centimetri di campione; sostituiscono i valori tipici. */
    val swatchStitches: Double? = null,
    val swatchRows: Double? = null,
    /** Punti per riga e righe totali dello schema dell'utente, per [Model.CUSTOM]. */
    val customStitches: Int? = null,
    val customRows: Int? = null,
) {
    val stitchesIn10cm: Double get() = swatchStitches?.takeIf { it in SWATCH } ?: technique.stitchesIn10cm(weight)
    val rowHeightCm: Double get() = 10 / (swatchRows?.takeIf { it in SWATCH } ?: technique.rowsIn10cm(weight))

    /** Larghezza lavorata: quella dei punti, se vengono da uno schema. */
    val actualWidthCm: Double
        get() = when {
            model == Model.CUSTOM && customStitches != null -> customStitches * 10 / stitchesIn10cm
            pattern == Pattern.SQUARES -> columns * squareCm.toDouble()
            else -> widthCm.toDouble()
        }

    /**
     * Punti di una riga, o del lato di un quadrato. Lo zig-zag si arrotonda al motivo, il cappellino a un
     * numero comodo per coste e diminuzioni.
     */
    val stitches: Int
        get() {
            if (model == Model.CUSTOM && customStitches != null) return customStitches
            val straight = (if (pattern == Pattern.SQUARES) squareCm else widthCm) * stitchesIn10cm / 10
            val multiple = when {
                pattern == Pattern.ZIGZAG -> ZIGZAG_STITCHES
                model == Model.HAT -> HAT_STITCHES
                else -> 1
            }
            return ((straight * pattern.yarnFactor / multiple).roundToInt() * multiple).coerceAtLeast(multiple)
        }

    /** Righe lavorate per ogni giorno o settimana, contando tutti i colori. */
    val rowsPerUnit: Int get() = rowsPerDay * pattern.strands

    /** Giorni o settimane che entrano nel lavoro; lo schema dell'utente finisce quando finiscono le sue righe. */
    fun units(period: DateRange): List<DateRange> {
        val all = period.chunked(cadence.days)
        val rows = customRows?.takeIf { model == Model.CUSTOM } ?: return all
        return all.take(ceil(rows / rowsPerUnit.toDouble()).toInt())
    }

    /** Filo di una riga, oppure di un quadrato. */
    val metresPerRow: Double
        get() = sampleRowMetres ?: if (pattern == Pattern.SQUARES) {
            // Stesso filo a parità di superficie: un quadrato vale tante righe corte quante ne contiene.
            squareCm / 100.0 * technique.widthsPerRow * squareCm / rowHeightCm
        } else {
            actualWidthCm / 100.0 * technique.widthsPerRow * pattern.yarnFactor
        }

    /** Filo di ciascun colore del giorno. */
    val metresPerStrand: Double get() = if (pattern == Pattern.SQUARES) metresPerRow else metresPerRow * rowsPerDay
    val metresPerDay: Double get() = metresPerStrand * pattern.strands
    val dayHeightCm: Double get() = rowsPerUnit * rowHeightCm

    /** Quadrati affiancati in una fila. */
    val columns: Int get() = (widthCm.toDouble() / squareCm).roundToInt().coerceAtLeast(1)

    /** @param days giorni o settimane lavorati */
    fun lengthCm(days: Long): Double =
        if (pattern == Pattern.SQUARES) ceil(days.toDouble() / columns) * squareCm else days * dayHeightCm

    fun problem(): String? = when {
        model != Model.CUSTOM && widthCm !in 10..400 -> t("La larghezza deve essere fra 10 e 400 cm.", "The width must be between 10 and 400 cm.")
        rowsPerDay !in 1..MAX_ROWS_PER_DAY -> t("Le righe al giorno devono essere fra 1 e $MAX_ROWS_PER_DAY.", "Rows must be between 1 and $MAX_ROWS_PER_DAY each time.")
        squareCm !in 2..60 -> t("Un quadrato deve avere il lato fra 2 e 60 cm.", "A square's side must be between 2 and 60 cm.")
        pattern !in model.patterns -> t("Questo disegno non si adatta al modello.", "This design doesn't suit this model.")
        listOfNotNull(swatchStitches, swatchRows).any { it !in SWATCH } ->
            t("In dieci centimetri di campione ci stanno fra 2 e 100 punti o righe.", "A 10 cm swatch holds between 2 and 100 stitches or rows.")
        model == Model.CUSTOM && (customStitches == null || customStitches !in 4..2000) ->
            t("Scrivi quanti punti ha una riga del tuo schema, fra 4 e 2000.", "Write how many stitches a row of your pattern has, between 4 and 2000.")
        model == Model.CUSTOM && (customRows == null || customRows !in 1..20_000) -> t("Scrivi quante righe ha il tuo schema.", "Write how many rows your pattern has.")
        ballMetres !in 10..2000 -> t("I metri per gomitolo devono essere fra 10 e 2000.", "Metres per ball must be between 10 and 2000.")
        sampleRowMetres != null && (!sampleRowMetres.isFinite() || sampleRowMetres !in 0.1..200.0) ->
            t("Il filo di una riga deve essere fra 0,1 e 200 metri.", "The yarn for one row must be between 0.1 and 200 metres.")
        else -> null
    }

    companion object {
        const val MAX_ROWS_PER_DAY = 30
        const val DEFAULT_SQUARE_CM = 10

        /** Un motivo a zig-zag molto comune; altri schemi hanno multipli diversi. */
        const val ZIGZAG_STITCHES = 12
        const val HAT_STITCHES = 8

        /** Punti o righe plausibili in dieci centimetri. */
        private val SWATCH = 2.0..100.0
    }
}

data class SizeProposal(val label: String, val widthCm: Int, val rowsPerDay: Int, val lengthCm: Int, val squareCm: Int = BlanketSpec.DEFAULT_SQUARE_CM)

object BlanketSizes {
    private class Target(private val italian: String, private val english: String, val width: Int, val length: Int) {
        val label: String get() = t(italian, english)
    }

    private val targets = mapOf(
        Model.BLANKET to listOf(
            Target("Culla", "Cot", 75, 100), Target("Plaid", "Throw", 120, 150), Target("Letto singolo", "Single bed", 150, 200), Target("Matrimoniale", "Double bed", 220, 240),
        ),
        Model.SCARF to listOf(Target("Scaldacollo", "Cowl", 28, 60), Target("Sciarpa", "Scarf", 30, 160), Target("Sciarpa lunga", "Long scarf", 35, 200)),
        // Il cappellino si allarga: il giro è più stretto della testa.
        Model.HAT to listOf(Target("Bimbo", "Child", 42, 18), Target("Adulto", "Adult", 50, 22), Target("Con risvolto", "With brim", 50, 28)),
        Model.CUSTOM to emptyList(),
    )

    /** Troppo corta non serve allo scopo; un po' più lunga sì. */
    private val accepted = 0.85..1.3

    fun propose(days: Long, weight: YarnWeight, technique: Technique, pattern: Pattern = Pattern.ROWS): List<SizeProposal> =
        propose(days, BlanketSpec(100, 1, weight, technique, pattern = pattern))

    /**
     * Una riga è alta quanto il filato permette: si può scegliere solo quante farne ogni volta. Si propongono
     * le misure usuali che il periodo raggiunge con un numero intero di righe.
     *
     * @param units giorni o settimane del periodo
     * @return vuoto se il cappellino verrebbe comunque troppo alto, o se il modello è dell'utente
     */
    fun propose(units: Long, spec: BlanketSpec): List<SizeProposal> {
        val usual = targets.getValue(spec.model)
        if (usual.isEmpty()) return emptyList()
        if (spec.pattern == Pattern.SQUARES) return proposeSquares(units, usual)
        val row = units * spec.rowHeightCm * spec.pattern.strands
        val sizes = usual.mapNotNull { target ->
            val rows = rowsFor(target.length.toDouble(), row)
            val length = rows * row
            if (length / target.length !in accepted) null
            else SizeProposal(target.label, target.width, rows, length.roundToInt())
        }
        if (sizes.isNotEmpty() || spec.model == Model.HAT) return sizes
        val target = usual[1]
        val rows = rowsFor(target.length.toDouble(), row)
        val length = rows * row
        val width = if (spec.model == Model.SCARF) target.width else ((length * 0.8 / 5).roundToInt() * 5).coerceIn(20, 220)
        return listOf(SizeProposal(if (length > width * 1.5) t("Striscia lunga", "Long strip") else t("Su misura", "Made to measure"), width, rows, length.roundToInt()))
    }

    /** Righe ogni volta per avvicinarsi alla lunghezza voluta. */
    fun rowsFor(lengthCm: Double, units: Long, spec: BlanketSpec): Int = rowsFor(lengthCm, units * spec.rowHeightCm * spec.pattern.strands)

    private fun rowsFor(lengthCm: Double, oneRowCm: Double): Int =
        (lengthCm / oneRowCm).roundToInt().coerceIn(1, BlanketSpec.MAX_ROWS_PER_DAY)

    private fun proposeSquares(units: Long, usual: List<Target>): List<SizeProposal> = usual.map { target ->
        val side = sqrt(target.width.toDouble() * target.length / units).roundToInt().coerceIn(3, 30)
        val columns = (sqrt(units * target.width.toDouble() / target.length)).roundToInt().coerceAtLeast(1)
        SizeProposal(target.label, columns * side, 1, ceil(units.toDouble() / columns).toInt() * side, side)
    }.filter { it.widthCm in 10..400 }.distinctBy { it.squareCm }
        .ifEmpty { listOf(SizeProposal(t("Su misura", "Made to measure"), 60, 1, ceil(units / 2.0).toInt() * 30, 30)) }

    /** Punto di partenza finché l'utente non sceglie: la misura di mezzo, con la cadenza che meglio la raggiunge. */
    fun default(days: Long, model: Model = Model.BLANKET): BlanketSpec {
        if (model == Model.CUSTOM) return BlanketSpec(50, 1, model = model, customStitches = 90, customRows = days.toInt().coerceIn(1, 20_000))
        val ideal = targets.getValue(model)[1]
        val cadences = if (model == Model.HAT) Cadence.entries else listOf(Cadence.DAY)
        return cadences.map { fitted(days, BlanketSpec(ideal.width, 1, model = model, cadence = it)) }
            .minBy { abs(it.lengthCm(unitsIn(days, it)) - ideal.length) }
    }

    /** La stessa lavorazione con larghezza e righe della misura proposta più vicina a quella di mezzo. */
    fun fitted(days: Long, spec: BlanketSpec): BlanketSpec {
        if (spec.model == Model.CUSTOM) return spec
        val ideal = targets.getValue(spec.model)[1]
        val units = unitsIn(days, spec)
        // A pari lunghezza decide la larghezza: un cappellino da adulto non diventa da bimbo.
        val best = propose(units, spec).minWithOrNull(compareBy({ abs(it.lengthCm - ideal.length) }, { abs(it.widthCm - ideal.width) }))
            ?: return spec.copy(widthCm = ideal.width, rowsPerDay = rowsFor(ideal.length.toDouble(), units, spec))
        return spec.copy(widthCm = best.widthCm, rowsPerDay = best.rowsPerDay, squareCm = best.squareCm)
    }

    private fun unitsIn(days: Long, spec: BlanketSpec): Long = ceil(days / spec.cadence.days.toDouble()).toLong()
}

/**
 * @property knownDays giorni già colorati in questa fascia
 * @property expectedDays giorni totali previsti, in media sugli anni passati
 * @property expectedMetres filo medio, senza margine
 * @property balls gomitoli consigliati
 * @property occasional la fascia compare solo in qualche anno: conviene aspettare a comprarla
 */
data class BandYarn(
    val band: Int,
    val knownDays: Int,
    val expectedDays: Double,
    val expectedMetres: Double,
    val balls: Int,
    val occasional: Boolean,
)

/**
 * @property years anni passati usati come possibili futuri; vuoto se la coperta è già tutta nota
 * @property missingDays giorni non ancora noti che non è stato possibile stimare
 * @property sample fasce, una per colore del giorno, dei giorni non ancora noti secondo l'anno più recente
 */
data class YarnEstimate(
    val bands: List<BandYarn>,
    val years: List<Int>,
    val missingDays: Int,
    val sample: Map<LocalDate, List<Int>>,
) {
    val balls: Int get() = bands.sumOf { it.balls }
    val metres: Double get() = bands.sumOf { it.expectedMetres }
}

object YarnEstimator {
    /** Margine per tensione della mano, bordi e prove. */
    const val MARGIN = 0.10

    /** Due codine da 15 cm a ogni cambio di colore. */
    const val TAILS_METRES = 0.30

    /** Si compra quanto basta in otto anni su dieci. */
    private const val CONFIDENCE = 0.8

    /**
     * [dates] contiene un elemento per giorno, oppure l'ultimo giorno di ogni settimana.
     *
     * I giorni noti contano per quello che sono. Per gli altri ogni anno passato è un possibile
     * futuro completo: così restano le vere sequenze di giorni e quindi i cambi di colore.
     *
     * @param historicalBand fascia che avrebbe un giorno se facesse la temperatura di quello stesso
     * giorno nell'anno indicato, o null se manca
     */
    fun estimate(
        dates: List<LocalDate>,
        known: Map<LocalDate, List<Int>>,
        bandCount: Int,
        years: List<Int>,
        spec: BlanketSpec,
        historicalBand: (year: Int, date: LocalDate) -> List<Int>?,
    ): YarnEstimate {
        val unknown = dates.filter { it !in known }
        val sorted = if (unknown.isEmpty()) emptyList() else years.sorted()
        val scenarios = sorted.indices.map { first ->
            unknown.mapNotNull { date ->
                // Un periodo su più anni solari prosegue negli anni storici successivi, a rotazione.
                val year = sorted[(first + date.year - unknown.first().year) % sorted.size]
                historicalBand(year, date)?.let { date to it }
            }.toMap()
        }
        val outcomes = scenarios.ifEmpty { listOf(emptyMap()) }.map { usage(dates, known, it, bandCount, spec) }
        val knownDays = IntArray(bandCount).also { counts -> dates.forEach { d -> known[d]?.forEach { counts[it]++ } } }
        val bands = List(bandCount) { band ->
            val metres = outcomes.map { it.metres[band] }.sorted()
            val enough = Statistics.quantile(metres, CONFIDENCE)
            BandYarn(
                band = band,
                knownDays = knownDays[band],
                expectedDays = outcomes.map { it.days[band] }.average(),
                expectedMetres = metres.average(),
                balls = ceil(enough * (1 + MARGIN) / spec.ballMetres - 1e-9).toInt(),
                occasional = enough == 0.0 && metres.last() > 0.0,
            )
        }
        val sample = scenarios.lastOrNull().orEmpty()
        return YarnEstimate(bands, sorted, unknown.size - sample.size, sample)
    }

    private class Usage(val days: IntArray, val metres: DoubleArray)

    private fun usage(
        dates: List<LocalDate>,
        known: Map<LocalDate, List<Int>>,
        scenario: Map<LocalDate, List<Int>>,
        bandCount: Int,
        spec: BlanketSpec,
    ): Usage {
        val days = IntArray(bandCount)
        val metres = DoubleArray(bandCount)
        var previous = -1
        for (date in dates) {
            for (band in known[date] ?: scenario[date] ?: continue) {
                days[band]++
                metres[band] += spec.metresPerStrand
                // I quadrati si lavorano uno a uno: le codine ci sono sempre.
                if (band != previous || spec.pattern == Pattern.SQUARES) metres[band] += TAILS_METRES
                previous = band
            }
        }
        return Usage(days, metres)
    }

    /** Filo già lavorato per ciascun colore, dalle righe segnate come fatte. */
    fun worked(done: Map<LocalDate, List<Int>>, bandCount: Int, spec: BlanketSpec): List<Double> =
        usage(done.keys.sorted(), done, emptyMap(), bandCount, spec).metres.toList()

    /** Lo stesso giorno in un altro anno; il 29 febbraio diventa il 28 negli anni comuni. */
    fun sameDay(date: LocalDate, year: Int): LocalDate = date.withYear(year)
}

/**
 * Scorta di un colore.
 *
 * @property toBuy gomitoli da comprare per arrivare alla fine
 * @property daysLeft giorni di quel colore che si possono ancora lavorare con il filo in casa
 * @property low il filo in casa sta finendo e ne servirà ancora
 */
data class Stash(val owned: Int, val toBuy: Int, val daysLeft: Int, val low: Boolean) {
    companion object {
        /** Sotto questa scorta conviene ricomprare, finché si trova lo stesso bagno. */
        private const val LOW_DAYS = 7

        /** @param owned gomitoli comprati in tutto per questa coperta, compresi quelli già usati */
        fun of(owned: Int, needed: BandYarn, workedMetres: Double, spec: BlanketSpec): Stash {
            val left = (owned.toDouble() * spec.ballMetres - workedMetres).coerceAtLeast(0.0)
            val daysLeft = (left / spec.metresPerStrand + 1e-9).toInt()
            val toBuy = (needed.balls - owned).coerceAtLeast(0)
            return Stash(owned, toBuy, daysLeft, low = owned > 0 && daysLeft < LOW_DAYS && needed.expectedMetres - workedMetres > left)
        }
    }
}

/** Giorni consecutivi da lavorare con gli stessi colori. */
data class WorkRun(val bands: List<Int>, val dates: List<LocalDate>) {
    companion object {
        /** @param todo giorni ancora da fare, in ordine, con i colori di ciascuno */
        fun group(todo: List<Pair<LocalDate, List<Int>>>): List<WorkRun> =
            todo.fold(mutableListOf()) { runs, (date, bands) ->
                val last = runs.lastOrNull()
                if (last != null && last.bands == bands) runs[runs.lastIndex] = last.copy(dates = last.dates + date)
                else runs += WorkRun(bands, listOf(date))
                runs
            }
    }
}
