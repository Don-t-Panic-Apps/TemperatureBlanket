package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.BlanketSpec
import io.github.giuliorossetti.temperatureblanket.core.LocalDays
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

/** Situazione di un giorno così come va mostrata, indipendentemente dal colore. */
enum class DayState(val symbol: String, val label: String) {
    OUTSIDE("", "Fuori dalla coperta"),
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

    /** Quanto lavoro sono questi giorni, nell'unità del disegno scelto. */
    fun pieces(spec: BlanketSpec, days: Int): String {
        if (spec.pattern == Pattern.SQUARES) return if (days == 1) "un quadrato" else "$days quadrati"
        val rows = days * spec.rowsPerDay
        return if (rows == 1) "una riga" else "$rows righe"
    }

    /** "3 righe di burro", oppure "una riga di burro e una riga di miele". */
    fun work(spec: BlanketSpec, names: List<String>, run: WorkRun): String {
        if (run.bands.size == 1) return "${pieces(spec, run.dates.size)} di ${names[run.bands.single()]}"
        val day = run.bands.joinToString(" e ") { "${pieces(spec, 1)} di ${names[it]}" }
        return if (run.dates.size == 1) day else "$day, per ${run.dates.size} volte"
    }

    fun done(spec: BlanketSpec): String = if (spec.pattern == Pattern.SQUARES) "Quadrato fatto!" else "Riga fatta!"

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
            DayState.OUTSIDE -> "Questo giorno non fa parte della coperta."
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
