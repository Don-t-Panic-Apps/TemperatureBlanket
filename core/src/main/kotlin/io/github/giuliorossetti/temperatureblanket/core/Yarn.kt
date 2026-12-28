package io.github.giuliorossetti.temperatureblanket.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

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

/** Misure e filato della coperta; la lunghezza dipende da quante righe si lavorano al giorno. */
data class BlanketSpec(
    val widthCm: Int,
    val rowsPerDay: Int,
    val weight: YarnWeight = YarnWeight.ARAN,
    val technique: Technique = Technique.STOCKINETTE,
    val ballMetres: Int = weight.ballMetres,
    /** Filo misurato su una riga di campione; sostituisce la stima della tecnica. */
    val sampleRowMetres: Double? = null,
) {
    val metresPerRow: Double get() = sampleRowMetres ?: (widthCm / 100.0 * technique.widthsPerRow)
    val metresPerDay: Double get() = metresPerRow * rowsPerDay
    val dayHeightCm: Double get() = rowsPerDay * technique.rowHeightCm(weight)

    fun lengthCm(days: Long): Double = days * dayHeightCm

    fun problem(): String? = when {
        widthCm !in 20..400 -> "La larghezza deve essere fra 20 e 400 cm."
        rowsPerDay !in 1..MAX_ROWS_PER_DAY -> "Le righe al giorno devono essere fra 1 e $MAX_ROWS_PER_DAY."
        ballMetres !in 10..2000 -> "I metri per gomitolo devono essere fra 10 e 2000."
        sampleRowMetres != null && (!sampleRowMetres.isFinite() || sampleRowMetres !in 0.1..200.0) ->
            "Il filo di una riga deve essere fra 0,1 e 200 metri."
        else -> null
    }

    companion object {
        const val MAX_ROWS_PER_DAY = 30
    }
}

data class SizeProposal(val label: String, val widthCm: Int, val rowsPerDay: Int, val lengthCm: Int)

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
    fun propose(days: Long, weight: YarnWeight, technique: Technique): List<SizeProposal> {
        val row = days * technique.rowHeightCm(weight)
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
 * @property sample fasce dei giorni non ancora noti secondo l'anno più recente
 */
data class YarnEstimate(
    val bands: List<BandYarn>,
    val years: List<Int>,
    val missingDays: Int,
    val sample: Map<LocalDate, Int>,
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
        known: Map<LocalDate, Int>,
        bandCount: Int,
        years: List<Int>,
        spec: BlanketSpec,
        historicalBand: (year: Int, date: LocalDate) -> Int?,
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
        val knownDays = IntArray(bandCount).also { counts -> dates.forEach { d -> known[d]?.let { counts[it]++ } } }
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
        known: Map<LocalDate, Int>,
        scenario: Map<LocalDate, Int>,
        bandCount: Int,
        spec: BlanketSpec,
    ): Usage {
        val days = IntArray(bandCount)
        val metres = DoubleArray(bandCount)
        var previous = -1
        for (date in dates) {
            val band = known[date] ?: scenario[date] ?: continue
            days[band]++
            metres[band] += spec.metresPerDay
            if (band != previous) metres[band] += TAILS_METRES
            previous = band
        }
        return Usage(days, metres)
    }

    /** Lo stesso giorno in un altro anno; il 29 febbraio diventa il 28 negli anni comuni. */
    fun sameDay(date: LocalDate, year: Int): LocalDate = date.withYear(year)
}
