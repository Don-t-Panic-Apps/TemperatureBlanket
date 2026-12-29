package io.github.giuliorossetti.temperatureblanket.sync

import io.github.giuliorossetti.temperatureblanket.core.t
import androidx.room.withTransaction
import io.github.giuliorossetti.temperatureblanket.api.WeatherApi
import io.github.giuliorossetti.temperatureblanket.api.WeatherException
import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.DayStatistics
import io.github.giuliorossetti.temperatureblanket.core.LocalDays
import io.github.giuliorossetti.temperatureblanket.core.SeasonalPercentiles
import io.github.giuliorossetti.temperatureblanket.core.UpdatePolicy
import io.github.giuliorossetti.temperatureblanket.data.AppDatabase
import io.github.giuliorossetti.temperatureblanket.data.CalendarEntity
import io.github.giuliorossetti.temperatureblanket.data.CalendarRepository
import io.github.giuliorossetti.temperatureblanket.data.DataSource
import io.github.giuliorossetti.temperatureblanket.data.DayAcquisitionEntity
import io.github.giuliorossetti.temperatureblanket.data.DayStatisticsEntity
import io.github.giuliorossetti.temperatureblanket.data.HistoryDayEntity
import io.github.giuliorossetti.temperatureblanket.data.HourlyEntity
import io.github.giuliorossetti.temperatureblanket.data.LocationEntity
import io.github.giuliorossetti.temperatureblanket.data.Monitoring
import io.github.giuliorossetti.temperatureblanket.data.ScaleEntity
import io.github.giuliorossetti.temperatureblanket.data.ScaleThresholdEntity
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SyncProgress(val calendarId: Long, val label: String, val done: Int, val total: Int)

/**
 * @property newlyColored giorni colorati per la prima volta in questa esecuzione, già registrati come notificati
 * @property retry c'è stato un errore temporaneo: conviene riprovare
 */
data class SyncResult(val newlyColored: List<LocalDate>, val retry: Boolean, val problem: String?) {
    companion object {
        val nothing = SyncResult(emptyList(), retry = false, problem = null)
    }
}

/**
 * Porta un calendario allo stato più aggiornato possibile. Ogni passo legge dal database che cosa
 * manca e salva ciò che ottiene, quindi si può interrompere e ripetere in qualsiasi momento.
 */
class SyncEngine(
    private val db: AppDatabase,
    private val api: WeatherApi,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val calendars = db.calendars()
    private val weather = db.weather()
    private val mutex = Mutex()

    private val _progress = MutableStateFlow<SyncProgress?>(null)
    val progress: StateFlow<SyncProgress?> = _progress.asStateFlow()

    /** @param force richiesta manuale: vale anche a monitoraggio fermo e ignora le attese fra tentativi. */
    suspend fun sync(calendarId: Long, force: Boolean = false): SyncResult = mutex.withLock {
        val calendar = calendars.calendar(calendarId) ?: return SyncResult.nothing
        if (calendar.monitoring != Monitoring.ACTIVE && !force && calendar.candidateScaleId == null) {
            return SyncResult.nothing
        }
        try {
            Run(calendar, force).execute()
        } finally {
            _progress.value = null
        }
    }

    /** Scarica gli anni passati che servono a stimare i giorni futuri. Restituisce vero se conviene riprovare. */
    suspend fun prepareEstimate(calendarId: Long): Boolean = mutex.withLock {
        val calendar = calendars.calendar(calendarId) ?: return false
        try {
            Run(calendar, force = false).history()
        } finally {
            _progress.value = null
        }
    }

    private inner class Run(private val calendar: CalendarEntity, private val force: Boolean) {
        private val now: Instant = clock.instant()
        private var problem: String? = null
        private var retry = false

        suspend fun execute(): SyncResult {
            for (scaleId in listOfNotNull(calendar.activeScaleId, calendar.candidateScaleId)) {
                val scale = calendars.scale(scaleId) ?: continue
                if (!scale.ready) guarded { calibrate(scale) }
            }
            if (calendar.monitoring == Monitoring.ACTIVE || force) {
                applyCached()
                fetchArchive()
                fetchForecast()
            }
            // Lo stato può essere cambiato nel frattempo: si rilegge invece di riscriverlo.
            val current = calendars.calendar(calendar.id) ?: return SyncResult.nothing
            calendars.setSyncOutcome(calendar.id, if (problem == null) now else null, problem)
            val colored = claimNewlyColored(current)
            completeIfFinished(current)
            return SyncResult(colored, retry, problem)
        }

        suspend fun history(): Boolean {
            val range = SeasonalPercentiles.historyRange(CalendarRepository.ESTIMATE_YEARS, location().zone, now)
            guarded { downloadHistory(range, t("Sfoglio gli anni passati", "Leafing through past years")) }
            return retry
        }

        private suspend fun <T> guarded(block: suspend () -> T): T? = try {
            block()
        } catch (e: WeatherException) {
            problem = e.message
            retry = retry || e.transient
            null
        }

        private suspend fun location(): LocationEntity = calendars.location(calendar.locationId)

        private suspend fun loadDays(): Map<LocalDate, DayAcquisitionEntity> =
            weather.days(calendar.id).associateBy { it.date }

        private suspend fun plan() = loadDays().let { known ->
            UpdatePolicy.plan(
                calendar.period.dates().map { (known[it] ?: DayAcquisitionEntity(calendar.id, it)).progress() }.toList(),
                location().zone, now, force,
            )
        }

        /** Un altro calendario della stessa località può aver già scaricato queste ore. */
        private suspend fun applyCached() {
            val location = location()
            val plan = plan()
            for (range in plan.archive) {
                applyRange(location, range, location.archiveSource, countAttempt = false, onlyComplete = true)
            }
            plan.forecast?.let {
                applyRange(location, it, DataSource.FORECAST, countAttempt = false, onlyComplete = true)
            }
        }

        private suspend fun fetchArchive() {
            val ranges = plan().archive
            for ((index, range) in ranges.withIndex()) {
                report(t("Raccolgo i giorni passati", "Gathering the past days"), index, ranges.size)
                val location = location()
                val source = guarded { downloadArchive(location, range) }
                if (source == null) {
                    recordFailure(range)
                    // Rete assente o servizio in difficoltà: inutile insistere con gli altri lotti.
                    if (retry) return
                } else {
                    applyRange(location, range, source, countAttempt = true, onlyComplete = false)
                }
            }
        }

        private suspend fun fetchForecast() {
            val location = location()
            val zone = location.zone
            val days = loadDays()
            // Anche i giorni che la rianalisi non ha ancora completato, purché nella finestra di past_days.
            val dates = calendar.period.dates().filter { date ->
                val day = days[date]
                LocalDays.isElapsed(date, zone, now) && UpdatePolicy.withinForecast(date, zone, now) &&
                    UpdatePolicy.needsForecast(day?.status ?: AcquisitionStatus.NONE) &&
                    (force || day == null || !UpdatePolicy.isFinal(day.progress(), zone, now))
            }.toList()
            val range = UpdatePolicy.cover(dates) ?: return
            report(t("Guardo che tempo ha fatto", "Checking what the weather did"), 0, 1)
            val firstUtc = LocalDays.utcDatesCovering(range, zone).start
            val pastDays = ChronoUnit.DAYS.between(firstUtc, now.atOffset(ZoneOffset.UTC).toLocalDate())
                .coerceIn(1, UpdatePolicy.FORECAST_PAST_DAYS_MAX).toInt()
            val samples = guarded { api.recent(location.latitude, location.longitude, pastDays) }
            if (samples == null) {
                recordFailure(range)
                return
            }
            // La risposta contiene anche le ore future di oggi: non vanno mai salvate.
            store(location, DataSource.FORECAST, range, samples)
            applyRange(location, range, DataSource.FORECAST, countAttempt = false, onlyComplete = false)
        }

        private suspend fun downloadArchive(location: LocationEntity, range: DateRange): DataSource {
            val utc = LocalDays.utcDatesCovering(range, location.zone)
            var source = location.archiveSource
            var samples = api.archive(location.latitude, location.longitude, utc, source)
            val old = UpdatePolicy.age(range.start, location.zone, now) >= FALLBACK_AGE_DAYS
            if (samples.isEmpty() && source == DataSource.ERA5_LAND && old) {
                source = DataSource.ERA5
                samples = api.archive(location.latitude, location.longitude, utc, source)
                if (samples.isNotEmpty()) calendars.update(location.copy(archiveSource = source))
            }
            store(location, source, range, samples)
            return source
        }

        private suspend fun store(location: LocationEntity, source: DataSource, range: DateRange, samples: Map<Long, Double>) {
            val from = LocalDays.startOf(range.start, location.zone).epochSecond
            val to = LocalDays.endOf(range.end, location.zone).epochSecond
            weather.upsertHourly(
                samples.filterKeys { it in from until to }
                    .map { (time, value) -> HourlyEntity(location.id, source, time, value, now) },
            )
        }

        /** Ricalcola dal database i giorni dell'intervallo; i giorni già consolidati non cambiano. */
        private suspend fun applyRange(
            location: LocationEntity,
            range: DateRange,
            source: DataSource,
            countAttempt: Boolean,
            onlyComplete: Boolean,
        ) {
            val zone = location.zone
            val samples = weather.hourly(
                location.id, source,
                LocalDays.startOf(range.start, zone).epochSecond, LocalDays.endOf(range.end, zone).epochSecond,
            ).associate { it.epochSecond to it.temperature }
            if (onlyComplete && samples.isEmpty()) return
            db.withTransaction {
                val known = loadDays()
                for (date in range.dates()) {
                    if (date !in calendar.period || !LocalDays.isElapsed(date, zone, now)) continue
                    val day = known[date] ?: DayAcquisitionEntity(calendar.id, date)
                    if (day.status == AcquisitionStatus.CONSOLIDATED) continue
                    if (!source.isReanalysis && day.status == AcquisitionStatus.PROVISIONAL) continue
                    val statistics = LocalDays.statistics(date, zone, samples)
                    if (onlyComplete && statistics?.isComplete != true) continue
                    if (statistics != null) {
                        weather.upsertStatistics(DayStatisticsEntity(calendar.id, date, source, statistics, now))
                    }
                    weather.upsertDay(updated(day, source, statistics, countAttempt))
                }
            }
        }

        private fun updated(
            day: DayAcquisitionEntity,
            source: DataSource,
            statistics: DayStatistics?,
            countAttempt: Boolean,
        ): DayAcquisitionEntity {
            val attempted = if (countAttempt) {
                day.copy(archiveAttempts = day.archiveAttempts + 1, lastArchiveAttempt = now)
            } else {
                day
            }
            return when {
                statistics?.isComplete == true -> attempted.copy(
                    status = if (source.isReanalysis) AcquisitionStatus.CONSOLIDATED else AcquisitionStatus.PROVISIONAL,
                    source = source,
                    revision = day.revision + 1,
                    fetchedAt = now,
                    problem = null,
                )
                // Un colore già assegnato resta finché non arriva una giornata completa.
                day.status == AcquisitionStatus.PROVISIONAL -> attempted
                statistics != null -> attempted.copy(
                    status = AcquisitionStatus.INCOMPLETE, source = source, fetchedAt = now, problem = null,
                )
                day.status == AcquisitionStatus.INCOMPLETE -> attempted
                else -> attempted.copy(status = AcquisitionStatus.NONE, problem = null)
            }
        }

        private suspend fun recordFailure(range: DateRange) = db.withTransaction {
            val known = loadDays()
            val zone = location().zone
            for (date in range.dates()) {
                if (date !in calendar.period || !LocalDays.isElapsed(date, zone, now)) continue
                val day = known[date] ?: DayAcquisitionEntity(calendar.id, date)
                if (day.status == AcquisitionStatus.NONE || day.status == AcquisitionStatus.ERROR) {
                    weather.upsertDay(day.copy(status = AcquisitionStatus.ERROR, problem = problem))
                }
            }
        }

        private suspend fun calibrate(scale: ScaleEntity) {
            val range = DateRange(requireNotNull(scale.historyStart), requireNotNull(scale.historyEnd))
            freezeThresholds(scale, downloadHistory(range, t("Imparo com'è di solito il tempo qui", "Learning what the weather is usually like here")), range)
        }

        /** Completa lo storico giornaliero con una sola fonte per tutti gli anni. */
        private suspend fun downloadHistory(range: DateRange, label: String): LocationEntity {
            var location = location()
            val years = (range.start.year..range.end.year).toList()
            var index = 0
            while (index < years.size) {
                report(label, index, years.size)
                val year = DateRange(LocalDate.of(years[index], 1, 1), LocalDate.of(years[index], 12, 31))
                val source = location.archiveSource
                val saved = weather.history(location.id, source, year.start, year.end)
                // Lo storico salvato dalle prime versioni non ha minima e massima: si riscarica.
                if (saved.count { !it.complete || it.min != null } < year.days) {
                    val utc = LocalDays.utcDatesCovering(year, location.zone)
                    val samples = api.archive(location.latitude, location.longitude, utc, source)
                    if (samples.isEmpty() && source == DataSource.ERA5_LAND) {
                        // Cella senza ERA5-Land: tutta la distribuzione deve usare la stessa fonte.
                        location = location.copy(archiveSource = DataSource.ERA5)
                        calendars.update(location)
                        index = 0
                        continue
                    }
                    weather.upsertHistory(
                        withContext(Dispatchers.Default) {
                            year.dates().map { historyDay(location, source, it, samples) }.toList()
                        },
                    )
                }
                index++
            }
            return location
        }

        private fun historyDay(location: LocationEntity, source: DataSource, date: LocalDate, samples: Map<Long, Double>) =
            LocalDays.statistics(date, location.zone, samples).let {
                HistoryDayEntity(location.id, source, date, it?.mean, it?.median, it?.iqrMean, it?.isComplete == true, it?.min, it?.max)
            }

        /** Congela le soglie di tutti gli aggregati, così cambiarli non richiede una nuova calibrazione. */
        private suspend fun freezeThresholds(scale: ScaleEntity, location: LocationEntity, range: DateRange) {
            val history = weather.history(location.id, location.archiveSource, range.start, range.end)
                .filter { it.complete }
            if (history.size < range.days * MIN_HISTORY_COVERAGE) {
                throw WeatherException(
                    t("Storico locale insufficiente per la scala percentile (${history.size} giorni su ${range.days}).", "Not enough past weather here to compare with (${history.size} days out of ${range.days})."),
                    transient = false,
                )
            }
            val rows = withContext(Dispatchers.Default) {
                Aggregate.entries.flatMap { aggregate ->
                    val values = history.associate { it.date to requireNotNull(it.value(aggregate)) }
                    SeasonalPercentiles.allMonthDays.map { monthDay ->
                        ScaleThresholdEntity(
                            scale.id, aggregate, monthDay.monthValue * 100 + monthDay.dayOfMonth,
                            requireNotNull(
                                SeasonalPercentiles.thresholds(values, monthDay, scale.windowDays, scale.boundaries),
                            ),
                        )
                    }
                }
            }
            db.withTransaction {
                // L'utente può aver scartato la proposta durante il calcolo.
                if (calendars.scale(scale.id) == null) return@withTransaction
                calendars.insertThresholds(rows)
                calendars.markScaleReady(scale.id, location.archiveSource)
            }
        }

        /** Lettura e marcatura nella stessa transazione: un giorno è restituito una sola volta. */
        private suspend fun claimNewlyColored(current: CalendarEntity): List<LocalDate> = db.withTransaction {
            val ready = current.activeScaleId?.let { calendars.scale(it) }?.ready == true
            if (!ready) return@withTransaction emptyList()
            weather.datesToColor(calendar.id).also { weather.claimColored(calendar.id, now) }
        }

        private suspend fun completeIfFinished(current: CalendarEntity) {
            val scale = current.activeScaleId?.let { calendars.scale(it) }
            val days = loadDays().mapValues { it.value.progress() }
            if (scale?.ready == true && UpdatePolicy.isFinished(calendar.period, days, location().zone, now)) {
                calendars.completeIfActive(calendar.id)
            }
        }

        private fun report(label: String, done: Int, total: Int) {
            _progress.value = SyncProgress(calendar.id, label, done, total)
        }
    }

    private companion object {
        /** Una risposta vuota per giorni più vecchi di così non è un ritardo di pubblicazione. */
        const val FALLBACK_AGE_DAYS = 15L
        const val MIN_HISTORY_COVERAGE = 0.9
    }
}
