package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.BlanketSpec
import io.github.giuliorossetti.temperatureblanket.core.Cadence
import io.github.giuliorossetti.temperatureblanket.core.LocalDays
import io.github.giuliorossetti.temperatureblanket.core.Model
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
import io.github.giuliorossetti.temperatureblanket.core.UpdatePolicy
import io.github.giuliorossetti.temperatureblanket.core.WorkRun
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Situazione di un giorno così come va mostrata, indipendentemente dal colore. */
enum class DayState(val symbol: String, val label: String) {
    OUTSIDE("", "Fuori dal lavoro"),
    FUTURE("", "Deve ancora arrivare"),
    PENDING("…", "Aspetto le temperature"),
    PROVISIONAL("", "Colore imbastito"),
    CONSOLIDATED("", "Colore definitivo"),
    INCOMPLETE("½", "Mancano alcune ore"),
    ERROR("?", "Temperatura non arrivata"),
}

fun CalendarView.stateOf(date: LocalDate, now: Instant): DayState {
    if (date !in calendar.period) return DayState.OUTSIDE
    if (!LocalDays.isElapsed(date, location.zone, now)) return DayState.FUTURE
    val day = days[date] ?: return DayState.PENDING
    return when (day.acquisition?.status) {
        AcquisitionStatus.PROVISIONAL -> if (day.band == null) DayState.PENDING else DayState.PROVISIONAL
        AcquisitionStatus.CONSOLIDATED -> if (day.band == null) DayState.PENDING else DayState.CONSOLIDATED
        AcquisitionStatus.INCOMPLETE -> DayState.INCOMPLETE
        AcquisitionStatus.ERROR -> DayState.ERROR
        AcquisitionStatus.NONE, null -> DayState.PENDING
    }
}

object Texts {
    private val italian = Locale.ITALIAN
    private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", italian)
    private val longDateFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", italian)
    private val shortDateFormat = DateTimeFormatter.ofPattern("EEE d MMM", italian)
    private val dayMonthFormat = DateTimeFormatter.ofPattern("d MMMM", italian)
    private val monthFormat = DateTimeFormatter.ofPattern("LLLL yyyy", italian)
    private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", italian)
    private val timeFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", italian)

    val weekdays = listOf("lun", "mar", "mer", "gio", "ven", "sab", "dom")

    fun date(date: LocalDate): String = dateFormat.format(date)
    fun longDate(date: LocalDate): String = capitalized(longDateFormat.format(date))
    fun shortDate(date: LocalDate): String = shortDateFormat.format(date)
    fun balls(count: Int): String = if (count == 1) "1 gomitolo" else "$count gomitoli"
    fun dayMonth(date: LocalDate): String = dayMonthFormat.format(date)
    fun month(month: YearMonth): String = capitalized(monthFormat.format(month))
    fun time(instant: Instant): String = timeFormat.format(instant.atZone(ZoneId.systemDefault()))

    fun temperature(value: Double): String {
        val rounded = String.format(italian, "%.1f", value)
        return (if (rounded == "-0,0") "0,0" else rounded.replace('-', '−')) + " °C"
    }

    /** Temperatura come la si direbbe a voce. */
    fun degrees(value: Double): String {
        val rounded = Math.round(value)
        return (if (rounded < 0) "−${-rounded}" else "$rounded") + if (rounded == 1L || rounded == -1L) " grado" else " gradi"
    }

    /** Significato della fascia, senza numeri di fascia né simboli. */
    fun warmth(definition: ScaleDefinition, index: Int): String {
        val limits = definition.boundaries
        if (definition.type == ScaleType.ABSOLUTE) return degreesBand(limits, index)
        val middle = ((limits.getOrNull(index - 1) ?: 0.0) + (limits.getOrNull(index) ?: 100.0)) / 2
        return when {
            middle < 10 -> "molto più freddo del solito"
            middle < 25 -> "più freddo del solito"
            middle < 40 -> "un po' più fresco del solito"
            middle <= 60 -> "come al solito"
            middle <= 75 -> "un po' più mite del solito"
            middle <= 90 -> "più caldo del solito"
            else -> "molto più caldo del solito"
        }
    }

    fun degreesBand(limits: List<Double>, index: Int, decimals: Int? = null): String {
        fun format(value: Double) = if (decimals == null) number(value) else number(Math.round(value).toDouble())
        return when (index) {
            0 -> "sotto ${format(limits.first())} gradi"
            limits.size -> "da ${format(limits.last())} gradi in su"
            else -> "da ${format(limits[index - 1])} a ${format(limits[index])} gradi"
        }
    }

    /** Righe, giri per ciò che si lavora in tondo, o quadrati. */
    fun rows(spec: BlanketSpec, count: Int): String = when {
        spec.pattern == Pattern.SQUARES -> if (count == 1) "un quadrato" else "$count quadrati"
        spec.model == Model.HAT -> if (count == 1) "un giro" else "$count giri"
        else -> if (count == 1) "una riga" else "$count righe"
    }

    /** Quanto lavoro sono questi giorni o settimane, per ciascun colore. */
    fun pieces(spec: BlanketSpec, units: Int): String = rows(spec, units * spec.rowsPerDay)

    fun units(spec: BlanketSpec, count: Int): String = when (spec.cadence) {
        Cadence.DAY -> if (count == 1) "un giorno" else "$count giorni"
        Cadence.WEEK -> if (count == 1) "una settimana" else "$count settimane"
    }

    fun every(spec: BlanketSpec): String = if (spec.cadence == Cadence.DAY) "al giorno" else "a settimana"

    /** "216 punti per riga". */
    fun stitches(spec: BlanketSpec): String = "${spec.stitches} punti " + when {
        spec.pattern == Pattern.SQUARES -> "per lato"
        spec.model == Model.HAT -> "per giro"
        else -> "per riga"
    }

    /** Come cominciare; all'uncinetto servono alcune catenelle in più per girare. */
    fun castOn(spec: BlanketSpec): String {
        val chains = spec.technique.chains
        return when {
            spec.pattern == Pattern.SQUARES -> "Ogni quadrato ha ${spec.stitches} punti per lato"
            chains == null -> "Avvia ${spec.stitches} punti"
            spec.model == Model.HAT -> "Avvia ${spec.stitches} catenelle e chiudi in tondo"
            else -> "Avvia ${spec.stitches + chains} catenelle, per ${spec.stitches} punti"
        }
    }

    /** Posizione nel lavoro: "Riga 37 di 365". */
    fun position(view: CalendarView, first: LocalDate, last: LocalDate): String {
        val each = if (view.blanket.pattern == Pattern.SQUARES) 1 else view.blanket.rowsPerUnit
        val from = view.units.indexOfFirst { it.end == first } * each + 1
        val to = (view.units.indexOfFirst { it.end == last } + 1) * each
        val (one, many) = when {
            view.blanket.pattern == Pattern.SQUARES -> "Quadrato" to "Quadrati"
            view.blanket.model == Model.HAT -> "Giro" to "Giri"
            else -> "Riga" to "Righe"
        }
        val total = view.blanket.customRows?.takeIf { view.blanket.model == Model.CUSTOM } ?: (view.units.size * each)
        return if (from == to) "$one $from di $total" else "$many da $from a ${minOf(to, total)}, di $total"
    }

    fun size(spec: BlanketSpec, units: Int): String = "${spec.actualWidthCm.roundToInt()} × ${spec.lengthCm(units.toLong()).roundToInt()} cm"

    /** Dimensioni finali; di uno schema dell'utente l'app non conosce la forma, quindi si contano le righe. */
    fun total(spec: BlanketSpec, units: Int): String =
        if (spec.model == Model.CUSTOM) rows(spec, minOf(units * spec.rowsPerUnit, spec.customRows ?: Int.MAX_VALUE)) else size(spec, units)

    /** Il giorno, oppure la settimana, di una riga. */
    fun span(view: CalendarView, first: LocalDate, last: LocalDate = first): String {
        val from = view.unitAt(first)?.start ?: first
        return if (from == last) longDate(last) else "Da ${shortDate(from)} a ${shortDate(last)}"
    }

    /** "3 righe di burro", oppure "una riga di burro e una riga di miele". */
    fun work(spec: BlanketSpec, names: List<String>, run: WorkRun): String {
        if (run.bands.size == 1) return "${pieces(spec, run.dates.size)} di ${names[run.bands.single()]}"
        val day = run.bands.joinToString(" e ") { "${pieces(spec, 1)} di ${names[it]}" }
        return if (run.dates.size == 1) day else "$day, per ${run.dates.size} volte"
    }

    fun done(spec: BlanketSpec): String = when {
        spec.pattern == Pattern.SQUARES -> "Quadrato fatto!"
        spec.model == Model.HAT -> "Giro fatto!"
        else -> "Riga fatta!"
    }

    fun time(time: LocalTime): String = clockFormat.format(time)

    fun capitalize(text: String): String = capitalized(text)

    /** Numero senza zeri superflui: 5, 12,5, −3. */
    fun number(value: Double): String =
        BigDecimal(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
            .let { if (it.signum() == 0) "0" else it.toPlainString() }
            .replace('.', ',').replace('-', '−')

    fun parseNumber(text: String): Double? =
        text.trim().replace(',', '.').replace('−', '-').toDoubleOrNull()?.takeIf { it.isFinite() }

    fun aggregate(aggregate: Aggregate): String = when (aggregate) {
        Aggregate.MEAN -> "Media"
        Aggregate.MEDIAN -> "Mediana"
        Aggregate.IQR_MEAN -> "Media IQR"
    }

    fun scaleType(type: ScaleType): String = when (type) {
        ScaleType.ABSOLUTE -> "In base ai gradi"
        ScaleType.SEASONAL_PERCENTILE -> "Rispetto al solito"
    }

    fun band(definition: ScaleDefinition, index: Int): String = when (definition.type) {
        ScaleType.ABSOLUTE -> interval(definition.boundaries, index) + " °C"
        ScaleType.SEASONAL_PERCENTILE -> interval(definition.boundaries, index) + "° percentile"
    }

    /** Fascia espressa nelle soglie in °C, un decimale. */
    fun celsiusBand(boundaries: List<Double>, index: Int): String = interval(boundaries, index, 1) + " °C"

    private fun interval(boundaries: List<Double>, index: Int, decimals: Int? = null): String {
        fun format(value: Double) =
            if (decimals == null) number(value) else temperature(value).removeSuffix(" °C")
        return when (index) {
            0 -> "< ${format(boundaries.first())}"
            boundaries.size -> "≥ ${format(boundaries.last())}"
            else -> {
                val from = format(boundaries[index - 1])
                val to = format(boundaries[index])
                // Il trattino fra numeri negativi sarebbe ambiguo.
                if ('−' in from || '−' in to) "da $from a $to" else "$from–$to"
            }
        }
    }

    /** Spiegazione dello stato, compresa la prossima mossa dell'app. */
    fun explain(view: CalendarView, date: LocalDate, state: DayState, now: Instant): String {
        val day = view.days[date]
        return when (state) {
            DayState.OUTSIDE -> "Questo giorno non fa parte del lavoro."
            DayState.FUTURE -> "Il colore arriva quando il giorno è finito."
            DayState.PENDING -> when {
                day?.acquisition?.isColorable == true -> "Le temperature ci sono: sto ancora preparando i colori."
                else -> "Il giorno è passato, le temperature arrivano a breve."
            }
            DayState.PROVISIONAL ->
                if (day != null && day.acquisition?.progress()?.let { UpdatePolicy.isFinal(it, view.location.zone, now) } == true) {
                    "Puoi lavorarlo: resterà così."
                } else {
                    "Puoi lavorarlo, ma nei prossimi giorni potrebbe ancora cambiare un pochino."
                }
            DayState.CONSOLIDATED -> "Non cambierà più."
            DayState.INCOMPLETE -> "Il colore arriva quando la giornata è completa."
            DayState.ERROR -> day?.acquisition?.problem ?: "L'ultimo tentativo non è riuscito."
        }
    }

    private fun capitalized(text: String) = text.replaceFirstChar { it.titlecase(italian) }
}
