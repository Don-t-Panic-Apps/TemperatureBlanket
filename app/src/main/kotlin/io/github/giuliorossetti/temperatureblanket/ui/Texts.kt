package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.BlanketSpec
import io.github.giuliorossetti.temperatureblanket.core.Cadence
import io.github.giuliorossetti.temperatureblanket.core.Language
import io.github.giuliorossetti.temperatureblanket.core.LocalDays
import io.github.giuliorossetti.temperatureblanket.core.Model
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
import io.github.giuliorossetti.temperatureblanket.core.UpdatePolicy
import io.github.giuliorossetti.temperatureblanket.core.WorkRun
import io.github.giuliorossetti.temperatureblanket.core.t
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
enum class DayState(val symbol: String, private val italian: String, private val english: String) {
    OUTSIDE("", "Fuori dal lavoro", "Outside the project"),
    FUTURE("", "Deve ancora arrivare", "Still to come"),
    PENDING("…", "Aspetto le temperature", "Waiting for the temperatures"),
    PROVISIONAL("", "Colore imbastito", "Colour pencilled in"),
    CONSOLIDATED("", "Colore definitivo", "Final colour"),
    INCOMPLETE("½", "Mancano alcune ore", "A few hours are missing"),
    ERROR("?", "Temperatura non arrivata", "Temperature didn't arrive"),
    ;

    val label: String get() = t(italian, english)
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
    private val locale: Locale get() = Locale.forLanguageTag(Language.current.tag)
    private fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern, locale)
    private val dateFormat get() = format("d MMM yyyy")
    private val longDateFormat get() = format("EEEE d MMMM yyyy")
    private val shortDateFormat get() = format("EEE d MMM")
    private val dayMonthFormat get() = format("d MMMM")
    private val monthFormat get() = format("LLLL yyyy")
    private val clockFormat get() = format("HH:mm")
    private val timeFormat get() = format("d MMM yyyy, HH:mm")

    val weekdays get() = listOf(t("lun", "Mon"), t("mar", "Tue"), t("mer", "Wed"), t("gio", "Thu"), t("ven", "Fri"), t("sab", "Sat"), t("dom", "Sun"))

    fun date(date: LocalDate): String = dateFormat.format(date)
    fun longDate(date: LocalDate): String = capitalized(longDateFormat.format(date))
    fun shortDate(date: LocalDate): String = shortDateFormat.format(date)
    fun balls(count: Int): String = if (count == 1) t("1 gomitolo", "1 ball") else t("$count gomitoli", "$count balls")
    fun dayMonth(date: LocalDate): String = dayMonthFormat.format(date)
    fun month(month: YearMonth): String = capitalized(monthFormat.format(month))
    fun time(instant: Instant): String = timeFormat.format(instant.atZone(ZoneId.systemDefault()))

    fun temperature(value: Double): String {
        val rounded = String.format(locale, "%.1f", value)
        return (if (rounded == "-0,0" || rounded == "-0.0") rounded.drop(1) else rounded.replace('-', '−')) + " °C"
    }

    /** Temperatura come la si direbbe a voce. */
    fun degrees(value: Double): String {
        val rounded = Math.round(value)
        return (if (rounded < 0) "−${-rounded}" else "$rounded") + if (rounded == 1L || rounded == -1L) t(" grado", " degree") else t(" gradi", " degrees")
    }

    /** Significato della fascia, senza numeri di fascia né simboli. */
    fun warmth(definition: ScaleDefinition, index: Int): String {
        val limits = definition.boundaries
        if (definition.type == ScaleType.ABSOLUTE) return degreesBand(limits, index)
        val middle = ((limits.getOrNull(index - 1) ?: 0.0) + (limits.getOrNull(index) ?: 100.0)) / 2
        return when {
            middle < 10 -> t("molto più freddo del solito", "much colder than usual")
            middle < 25 -> t("più freddo del solito", "colder than usual")
            middle < 40 -> t("un po' più fresco del solito", "a little cooler than usual")
            middle <= 60 -> t("come al solito", "as usual")
            middle <= 75 -> t("un po' più mite del solito", "a little milder than usual")
            middle <= 90 -> t("più caldo del solito", "warmer than usual")
            else -> t("molto più caldo del solito", "much warmer than usual")
        }
    }

    fun degreesBand(limits: List<Double>, index: Int, decimals: Int? = null): String {
        fun format(value: Double) = if (decimals == null) number(value) else number(Math.round(value).toDouble())
        return when (index) {
            0 -> t("sotto ${format(limits.first())} gradi", "below ${format(limits.first())} degrees")
            limits.size -> t("da ${format(limits.last())} gradi in su", "${format(limits.last())} degrees and above")
            else -> t("da ${format(limits[index - 1])} a ${format(limits[index])} gradi", "from ${format(limits[index - 1])} to ${format(limits[index])} degrees")
        }
    }

    /** Righe, giri per ciò che si lavora in tondo, o quadrati. */
    fun rows(spec: BlanketSpec, count: Int): String = when {
        spec.pattern == Pattern.SQUARES -> if (count == 1) t("un quadrato", "one square") else t("$count quadrati", "$count squares")
        spec.model == Model.HAT -> if (count == 1) t("un giro", "one round") else t("$count giri", "$count rounds")
        else -> if (count == 1) t("una riga", "one row") else t("$count righe", "$count rows")
    }

    /** Quanto lavoro sono questi giorni o settimane, per ciascun colore. */
    fun pieces(spec: BlanketSpec, units: Int): String = rows(spec, units * spec.rowsPerDay)

    fun units(spec: BlanketSpec, count: Int): String = when (spec.cadence) {
        Cadence.DAY -> if (count == 1) t("un giorno", "one day") else t("$count giorni", "$count days")
        Cadence.WEEK -> if (count == 1) t("una settimana", "one week") else t("$count settimane", "$count weeks")
    }

    fun every(spec: BlanketSpec): String = if (spec.cadence == Cadence.DAY) t("al giorno", "a day") else t("a settimana", "a week")

    /** "216 punti per riga". */
    fun stitches(spec: BlanketSpec): String = t("${spec.stitches} punti ", "${spec.stitches} stitches ") + when {
        spec.pattern == Pattern.SQUARES -> t("per lato", "per side")
        spec.model == Model.HAT -> t("per giro", "per round")
        else -> t("per riga", "per row")
    }

    /** Come cominciare; all'uncinetto servono alcune catenelle in più per girare. */
    fun castOn(spec: BlanketSpec): String {
        val chains = spec.technique.chains
        return when {
            spec.pattern == Pattern.SQUARES -> t("Ogni quadrato ha ${spec.stitches} punti per lato", "Each square has ${spec.stitches} stitches per side")
            chains == null -> t("Avvia ${spec.stitches} punti", "Cast on ${spec.stitches} stitches")
            spec.model == Model.HAT -> t("Avvia ${spec.stitches} catenelle e chiudi in tondo", "Chain ${spec.stitches} and join in the round")
            else -> t("Avvia ${spec.stitches + chains} catenelle, per ${spec.stitches} punti", "Chain ${spec.stitches + chains}, for ${spec.stitches} stitches")
        }
    }

    /** Posizione nel lavoro: "Riga 37 di 365". */
    fun position(view: CalendarView, first: LocalDate, last: LocalDate): String {
        val each = if (view.blanket.pattern == Pattern.SQUARES) 1 else view.blanket.rowsPerUnit
        val from = view.units.indexOfFirst { it.end == first } * each + 1
        val to = (view.units.indexOfFirst { it.end == last } + 1) * each
        val (one, many) = when {
            view.blanket.pattern == Pattern.SQUARES -> t("Quadrato", "Square") to t("Quadrati", "Squares")
            view.blanket.model == Model.HAT -> t("Giro", "Round") to t("Giri", "Rounds")
            else -> t("Riga", "Row") to t("Righe", "Rows")
        }
        val total = view.blanket.customRows?.takeIf { view.blanket.model == Model.CUSTOM } ?: (view.units.size * each)
        return if (from == to) t("$one $from di $total", "$one $from of $total") else t("$many da $from a ${minOf(to, total)}, di $total", "$many $from to ${minOf(to, total)}, of $total")
    }

    fun size(spec: BlanketSpec, units: Int): String = "${spec.actualWidthCm.roundToInt()} × ${spec.lengthCm(units.toLong()).roundToInt()} cm"

    /** Dimensioni finali; di uno schema dell'utente l'app non conosce la forma, quindi si contano le righe. */
    fun total(spec: BlanketSpec, units: Int): String =
        if (spec.model == Model.CUSTOM) rows(spec, minOf(units * spec.rowsPerUnit, spec.customRows ?: Int.MAX_VALUE)) else size(spec, units)

    /** Il giorno, oppure la settimana, di una riga. */
    fun span(view: CalendarView, first: LocalDate, last: LocalDate = first): String {
        val from = view.unitAt(first)?.start ?: first
        return if (from == last) longDate(last) else t("Da ${shortDate(from)} a ${shortDate(last)}", "From ${shortDate(from)} to ${shortDate(last)}")
    }

    /** "3 righe di burro", oppure "una riga di burro e una riga di miele". */
    fun work(spec: BlanketSpec, names: List<String>, run: WorkRun): String {
        if (run.bands.size == 1) return t("${pieces(spec, run.dates.size)} di ${names[run.bands.single()]}", "${pieces(spec, run.dates.size)} of ${names[run.bands.single()]}")
        val day = run.bands.joinToString(t(" e ", " and ")) { t("${pieces(spec, 1)} di ${names[it]}", "${pieces(spec, 1)} of ${names[it]}") }
        return if (run.dates.size == 1) day else t("$day, per ${run.dates.size} volte", "$day, ${run.dates.size} times")
    }

    fun done(spec: BlanketSpec): String = when {
        spec.pattern == Pattern.SQUARES -> t("Quadrato fatto!", "Square done!")
        spec.model == Model.HAT -> t("Giro fatto!", "Round done!")
        else -> t("Riga fatta!", "Row done!")
    }

    fun time(time: LocalTime): String = clockFormat.format(time)

    fun capitalize(text: String): String = capitalized(text)

    /** Numero senza zeri superflui: 5, 12,5 (12.5 in inglese), −3. */
    fun number(value: Double): String =
        BigDecimal(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
            .let { if (it.signum() == 0) "0" else it.toPlainString() }
            .replace('.', if (Language.current == Language.ITALIAN) ',' else '.').replace('-', '−')

    fun parseNumber(text: String): Double? =
        text.trim().replace(',', '.').replace('−', '-').toDoubleOrNull()?.takeIf { it.isFinite() }

    fun aggregate(aggregate: Aggregate): String = when (aggregate) {
        Aggregate.MEAN -> t("Media", "Average")
        Aggregate.MEDIAN -> t("Mediana", "Median")
        Aggregate.IQR_MEAN -> t("Media IQR", "Middle-hours average")
    }

    fun scaleType(type: ScaleType): String = when (type) {
        ScaleType.ABSOLUTE -> t("In base ai gradi", "By degrees")
        ScaleType.SEASONAL_PERCENTILE -> t("Rispetto al solito", "Compared with usual")
    }

    fun band(definition: ScaleDefinition, index: Int): String = when (definition.type) {
        ScaleType.ABSOLUTE -> interval(definition.boundaries, index) + " °C"
        ScaleType.SEASONAL_PERCENTILE -> interval(definition.boundaries, index) + t("° percentile", "th percentile")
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
                if ('−' in from || '−' in to) t("da $from a $to", "$from to $to") else "$from–$to"
            }
        }
    }

    /** Spiegazione dello stato, compresa la prossima mossa dell'app. */
    fun explain(view: CalendarView, date: LocalDate, state: DayState, now: Instant): String {
        val day = view.days[date]
        return when (state) {
            DayState.OUTSIDE -> t("Questo giorno non fa parte del lavoro.", "This day isn't part of the project.")
            DayState.FUTURE -> t("Il colore arriva quando il giorno è finito.", "The colour arrives when the day is over.")
            DayState.PENDING -> when {
                day?.acquisition?.isColorable == true -> t("Le temperature ci sono: sto ancora preparando i colori.", "The temperatures are here: I'm still getting the colours ready.")
                else -> t("Il giorno è passato, le temperature arrivano a breve.", "The day is over, the temperatures will be here shortly.")
            }
            DayState.PROVISIONAL ->
                if (day != null && day.acquisition?.progress()?.let { UpdatePolicy.isFinal(it, view.location.zone, now) } == true) {
                    t("Puoi lavorarlo: resterà così.", "You can work it: it will stay like this.")
                } else {
                    t("Puoi lavorarlo, ma nei prossimi giorni potrebbe ancora cambiare un pochino.", "You can work it, but over the next few days it may still change a little.")
                }
            DayState.CONSOLIDATED -> t("Non cambierà più.", "It won't change any more.")
            DayState.INCOMPLETE -> t("Il colore arriva quando la giornata è completa.", "The colour arrives when the day is complete.")
            DayState.ERROR -> day?.acquisition?.problem ?: t("L'ultimo tentativo non è riuscito.", "The last try didn't work.")
        }
    }

    private fun capitalized(text: String) = text.replaceFirstChar { it.titlecase(locale) }
}
