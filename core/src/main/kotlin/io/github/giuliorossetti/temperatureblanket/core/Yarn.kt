package io.github.giuliorossetti.temperatureblanket.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class YarnWeight(val label: String, val ballGrams: Int, val ballMetres: Int) {
    FINE("Sottile", 50, 160),
    DK("Medio (DK)", 50, 115),
    ARAN("Aran", 50, 85),
    CHUNKY("Grosso", 100, 105),
}

/**
 * @property widthsPerRow filo di una riga, in multipli della larghezza della coperta
 * @property rowsPer10cm righe in dieci centimetri per ciascun [YarnWeight], nell'ordine
 */
enum class Technique(val label: String, val widthsPerRow: Double, private vararg val rowsPer10cm: Int) {
    STOCKINETTE("Maglia rasata", 4.1, 36, 30, 24, 18),
    GARTER("Legaccio", 4.1, 52, 44, 36, 26),
    SINGLE_CROCHET("Maglia bassa", 8.0, 24, 20, 16, 12),
    DOUBLE_CROCHET("Maglia alta", 14.0, 12, 10, 8, 6),
    ;

    fun rowHeightCm(weight: YarnWeight): Double = 10.0 / rowsPer10cm[weight.ordinal]
}

/**
 * @property strands colori per giorno
 * @property yarnFactor filo in più rispetto a una riga dritta della stessa larghezza
 */
enum class Pattern(val label: String, val strands: Int, val yarnFactor: Double) {
    ROWS("A righe", 1, 1.0),
    ZIGZAG("A zig-zag", 1, 1.2),
    SQUARES("A quadrati", 1, 1.0),
    MIN_MAX("Minima e massima", 2, 1.0),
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
) {
    /** Filo di una riga, oppure di un quadrato. */
    val metresPerRow: Double
        get() = sampleRowMetres ?: if (pattern == Pattern.SQUARES) {
            // Stesso filo a parità di superficie: un quadrato vale tante righe corte quante ne contiene.
            squareCm / 100.0 * technique.widthsPerRow * squareCm / technique.rowHeightCm(weight)
        } else {
            widthCm / 100.0 * technique.widthsPerRow * pattern.yarnFactor
        }

    /** Filo di ciascun colore del giorno. */
    val metresPerStrand: Double get() = if (pattern == Pattern.SQUARES) metresPerRow else metresPerRow * rowsPerDay
    val metresPerDay: Double get() = metresPerStrand * pattern.strands
    val dayHeightCm: Double get() = rowsPerDay * pattern.strands * technique.rowHeightCm(weight)

    /** Quadrati affiancati in una fila. */
    val columns: Int get() = (widthCm.toDouble() / squareCm).roundToInt().coerceAtLeast(1)

    fun lengthCm(days: Long): Double =
        if (pattern == Pattern.SQUARES) ceil(days.toDouble() / columns) * squareCm else days * dayHeightCm

    fun problem(): String? = when {
        widthCm !in 20..400 -> "La larghezza deve essere fra 20 e 400 cm."
        rowsPerDay !in 1..MAX_ROWS_PER_DAY -> "Le righe al giorno devono essere fra 1 e $MAX_ROWS_PER_DAY."
        squareCm !in 2..60 -> "Un quadrato deve avere il lato fra 2 e 60 cm."
        ballMetres !in 10..2000 -> "I metri per gomitolo devono essere fra 10 e 2000."
        sampleRowMetres != null && (!sampleRowMetres.isFinite() || sampleRowMetres !in 0.1..200.0) ->
            "Il filo di una riga deve essere fra 0,1 e 200 metri."
        else -> null
    }

    companion object {
        const val MAX_ROWS_PER_DAY = 30
        const val DEFAULT_SQUARE_CM = 10
    }
}

data class SizeProposal(val label: String, val widthCm: Int, val rowsPerDay: Int, val lengthCm: Int, val squareCm: Int = BlanketSpec.DEFAULT_SQUARE_CM)

object BlanketSizes {
    private data class Target(val label: String, val width: Int, val length: Int)

    private val targets = listOf(
        Target("Culla", 75, 100),
        Target("Plaid", 120, 150),
        Target("Letto singolo", 150, 200),
        Target("Matrimoniale", 220, 240),
    )
    private const val TOLERANCE = 0.3

    /**
     * Una riga è alta quanto il filato permette: si può scegliere solo quante farne al giorno.
     * Si propongono le misure usuali che il periodo raggiunge con un numero intero di righe.
     */
    fun propose(days: Long, weight: YarnWeight, technique: Technique, pattern: Pattern = Pattern.ROWS): List<SizeProposal> {
        if (pattern == Pattern.SQUARES) return proposeSquares(days)
        val row = days * technique.rowHeightCm(weight) * pattern.strands
        val usual = targets.mapNotNull { target ->
            val rows = (target.length / row).roundToInt().coerceIn(1, BlanketSpec.MAX_ROWS_PER_DAY)
            val length = rows * row
            if (abs(length - target.length) > target.length * TOLERANCE) null
            else SizeProposal(target.label, target.width, rows, length.roundToInt())
        }
        if (usual.isNotEmpty()) return usual
        val rows = (targets[1].length / row).roundToInt().coerceIn(1, BlanketSpec.MAX_ROWS_PER_DAY)
        val length = rows * row
        val width = ((length * 0.8 / 5).roundToInt() * 5).coerceIn(20, 220)
        return listOf(SizeProposal(if (length > width * 1.5) "Striscia lunga" else "Su misura", width, rows, length.roundToInt()))
    }

    private fun proposeSquares(days: Long): List<SizeProposal> = targets.map { target ->
        val side = sqrt(target.width.toDouble() * target.length / days).roundToInt().coerceIn(3, 30)
        val columns = (sqrt(days * target.width.toDouble() / target.length)).roundToInt().coerceAtLeast(1)
        SizeProposal(target.label, columns * side, 1, ceil(days.toDouble() / columns).toInt() * side, side)
    }.filter { it.widthCm in 20..400 }.distinctBy { it.squareCm }
        .ifEmpty { listOf(SizeProposal("Su misura", 60, 1, ceil(days / 2.0).toInt() * 30, 30)) }

    /** La proposta più vicina a un plaid, usata finché l'utente non sceglie. */
    fun default(days: Long): BlanketSpec {
        val best = propose(days, YarnWeight.ARAN, Technique.STOCKINETTE).minBy { abs(it.lengthCm - targets[1].length) }
        return BlanketSpec(best.widthCm, best.rowsPerDay)
    }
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
     * I giorni noti contano per quello che sono. Per gli altri ogni anno passato è un possibile
     * futuro completo: così restano le vere sequenze di giorni e quindi i cambi di colore.
     *
     * @param historicalBand fascia che avrebbe un giorno se facesse la temperatura di quello stesso
     * giorno nell'anno indicato, o null se manca
     */
    fun estimate(
        period: DateRange,
        known: Map<LocalDate, List<Int>>,
        bandCount: Int,
        years: List<Int>,
        spec: BlanketSpec,
        historicalBand: (year: Int, date: LocalDate) -> List<Int>?,
    ): YarnEstimate {
        val dates = period.dates().toList()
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
