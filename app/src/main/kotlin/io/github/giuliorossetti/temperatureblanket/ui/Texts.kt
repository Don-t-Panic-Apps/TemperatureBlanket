package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.LocalDays
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
import io.github.giuliorossetti.temperatureblanket.core.UpdatePolicy
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Situazione di un giorno così come va mostrata, indipendentemente dal colore. */
enum class DayState(val symbol: String, val label: String) {
    OUTSIDE("", "Fuori periodo"),
    FUTURE("", "Giorno futuro"),
    PENDING("…", "In attesa dei dati"),
    PROVISIONAL("~", "Colorato, provvisorio"),
    CONSOLIDATED("", "Colorato, consolidato"),
    INCOMPLETE("½", "Dati incompleti"),
    ERROR("!", "Errore di acquisizione"),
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
        ScaleType.ABSOLUTE -> "Soglie assolute"
        ScaleType.SEASONAL_PERCENTILE -> "Percentili locali"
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
            DayState.FUTURE -> "Verrà elaborato quando sarà interamente trascorso a ${view.location.name}."
            DayState.PENDING -> when {
                day?.acquisition?.isColorable == true -> "Dati pronti: manca la calibrazione della scala."
                else -> "Il giorno è trascorso, i dati non sono ancora arrivati."
            }
            DayState.PROVISIONAL ->
                if (day != null && day.acquisition?.progress()?.let { UpdatePolicy.isFinal(it, view.location.zone, now) } == true) {
                    "Il dato consolidato non è disponibile: resta il valore provvisorio."
                } else {
                    "Valore provvisorio. Il colore potrà cambiare quando arriverà ERA5-Land, circa sei giorni dopo."
                }
            DayState.CONSOLIDATED -> "Valore consolidato dalla rianalisi: non cambierà più."
            DayState.INCOMPLETE -> "Mancano alcune ore: il giorno non viene colorato finché non è completo."
            DayState.ERROR -> day?.acquisition?.problem ?: "L'ultimo tentativo non è riuscito."
        }
    }

    private fun capitalized(text: String) = text.replaceFirstChar { it.titlecase(italian) }
}
