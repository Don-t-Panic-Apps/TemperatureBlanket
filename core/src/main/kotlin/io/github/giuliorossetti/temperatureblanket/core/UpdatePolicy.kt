package io.github.giuliorossetti.temperatureblanket.core

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Stato di acquisizione di un giorno trascorso. */
enum class AcquisitionStatus {
    /** Mai ottenuto alcun dato. */
    NONE,

    /** Tutte le ore disponibili dalla Forecast API, in attesa del consolidamento. */
    PROVISIONAL,

    /** Tutte le ore disponibili dalla rianalisi. */
    CONSOLIDATED,

    /** Dati presenti ma con ore mancanti. */
    INCOMPLETE,

    /** Ultimo tentativo fallito e nessun dato utilizzabile. */
    ERROR,
}

data class DayProgress(
    val date: LocalDate,
    val status: AcquisitionStatus,
    /** Risposte valide della rianalisi in cui il giorno non era completo. */
    val archiveAttempts: Int = 0,
    val lastArchiveAttempt: Instant? = null,
)

data class UpdatePlan(val archive: List<DateRange>, val forecast: DateRange?) {
    val isEmpty: Boolean get() = archive.isEmpty() && forecast == null
}

/** Decide, senza effetti collaterali, che cosa va chiesto e quando un calendario è concluso. */
object UpdatePolicy {
    /** ERA5-Land è pubblicato con circa cinque giorni di ritardo: si tenta dal sesto. */
    const val CONSOLIDATION_DELAY_DAYS = 6L

    /** Massimo valore di past_days accettato dalla Forecast API. */
    const val FORECAST_PAST_DAYS_MAX = 92L

    /** Oltre questa età, e dopo abbastanza tentativi, si rinuncia ad altre revisioni. */
    const val GIVE_UP_AFTER_DAYS = 30L
    const val GIVE_UP_AFTER_ATTEMPTS = 5

    /** Un anno per richiesta: risposte contenute e avanzamento visibile. */
    const val MAX_ARCHIVE_CHUNK_DAYS = 366

    /** Lacune brevi fra giorni da chiedere: una richiesta unica costa meno di due. */
    private const val MERGE_GAP_DAYS = 7L
    private val ARCHIVE_RETRY_INTERVAL: Duration = Duration.ofHours(20)

    fun age(date: LocalDate, zone: ZoneId, now: Instant): Long =
        ChronoUnit.DAYS.between(date, now.atZone(zone).toLocalDate())

    /** Il giorno non riceverà altri aggiornamenti automatici. */
    fun isFinal(day: DayProgress, zone: ZoneId, now: Instant): Boolean = when (day.status) {
        AcquisitionStatus.CONSOLIDATED -> true
        else -> age(day.date, zone, now) >= GIVE_UP_AFTER_DAYS && day.archiveAttempts >= GIVE_UP_AFTER_ATTEMPTS
    }

    /** @param force aggiornamento manuale: ignora le attese fra tentativi e le rinunce. */
    fun plan(days: List<DayProgress>, zone: ZoneId, now: Instant, force: Boolean = false): UpdatePlan {
        val open = days.filter { day ->
            LocalDays.isElapsed(day.date, zone, now) && day.status != AcquisitionStatus.CONSOLIDATED &&
                (force || !isFinal(day, zone, now))
        }
        val archive = open.filter { day ->
            val last = day.lastArchiveAttempt
            age(day.date, zone, now) >= CONSOLIDATION_DELAY_DAYS &&
                (force || last == null || Duration.between(last, now) >= ARCHIVE_RETRY_INTERVAL)
        }
        val archiveDates = archive.mapTo(HashSet()) { it.date }
        // I giorni affidati alla rianalisi passano alla Forecast API solo se questa non basta: vedi il motore.
        val forecast = open.filter {
            it.date !in archiveDates && needsForecast(it.status) && withinForecast(it.date, zone, now)
        }
        return UpdatePlan(
            archive = merge(archive.map { it.date }).flatMap { it.chunked(MAX_ARCHIVE_CHUNK_DAYS) },
            forecast = cover(forecast.map { it.date }),
        )
    }

    fun needsForecast(status: AcquisitionStatus): Boolean =
        status != AcquisitionStatus.PROVISIONAL && status != AcquisitionStatus.CONSOLIDATED

    /** Un giorno di margine, perché la finestra dell'API è contata in giorni UTC. */
    fun withinForecast(date: LocalDate, zone: ZoneId, now: Instant): Boolean =
        age(date, zone, now) < FORECAST_PAST_DAYS_MAX

    fun isFinished(period: DateRange, days: Map<LocalDate, DayProgress>, zone: ZoneId, now: Instant): Boolean =
        LocalDays.isElapsed(period.end, zone, now) &&
            period.dates().all { date -> days[date]?.let { isFinal(it, zone, now) } ?: false }

    fun cover(dates: List<LocalDate>): DateRange? =
        if (dates.isEmpty()) null else DateRange(dates.min(), dates.max())

    fun merge(dates: List<LocalDate>): List<DateRange> =
        dates.sorted().fold(mutableListOf()) { ranges, date ->
            val last = ranges.lastOrNull()
            if (last != null && ChronoUnit.DAYS.between(last.end, date) <= MERGE_GAP_DAYS) {
                ranges[ranges.lastIndex] = last.copy(end = date)
            } else {
                ranges += DateRange(date, date)
            }
            ranges
        }
}
