package io.github.giuliorossetti.temperatureblanket.data

import androidx.room.withTransaction
import io.github.giuliorossetti.temperatureblanket.api.Place
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.BandYarn
import io.github.giuliorossetti.temperatureblanket.core.Bands
import io.github.giuliorossetti.temperatureblanket.core.BlanketSizes
import io.github.giuliorossetti.temperatureblanket.core.BlanketSpec
import io.github.giuliorossetti.temperatureblanket.core.Cadence
import io.github.giuliorossetti.temperatureblanket.core.ColorNames
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.Language
import io.github.giuliorossetti.temperatureblanket.core.LineMatch
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
import io.github.giuliorossetti.temperatureblanket.core.SeasonalPercentiles
import io.github.giuliorossetti.temperatureblanket.core.ShadeMatch
import io.github.giuliorossetti.temperatureblanket.core.Stash
import io.github.giuliorossetti.temperatureblanket.core.WorkRun
import io.github.giuliorossetti.temperatureblanket.core.YarnEstimate
import io.github.giuliorossetti.temperatureblanket.core.YarnEstimator
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Scala con le soglie in °C dell'aggregato in uso. */
data class ResolvedScale(val scale: ScaleEntity, val seasonalThresholds: Map<Int, List<Double>>) {
    val definition: ScaleDefinition = scale.definition

    private val namesByLanguage = ConcurrentHashMap<Language, List<String>>()

    /** Nome di ogni colore nella lingua in uso, dalla fascia più fredda. */
    val names: List<String> get() = namesByLanguage.getOrPut(Language.current) { ColorNames.of(definition.colors) }

    /** Limiti in °C validi per il giorno, o null se la scala non è ancora calibrata. */
    fun boundariesFor(date: LocalDate): List<Double>? = when (scale.type) {
        ScaleType.ABSOLUTE -> scale.boundaries
        ScaleType.SEASONAL_PERCENTILE -> seasonalThresholds[date.monthValue * 100 + date.dayOfMonth]
    }

    fun bandOf(date: LocalDate, value: Double): Int? = boundariesFor(date)?.let { Bands.indexOf(value, it) }

    /** Fasce da lavorare per questi valori: una, oppure minima e massima. Null se manca qualcosa. */
    fun bandsOf(pattern: Pattern, date: LocalDate, value: Double?, min: Double?, max: Double?): List<Int>? {
        val values = if (pattern == Pattern.MIN_MAX) listOf(min, max) else listOf(value)
        return values.map { it?.let { known -> bandOf(date, known) } ?: return null }
    }
}

data class DayView(
    val date: LocalDate,
    val acquisition: DayAcquisitionEntity?,
    /** Statistiche della fonte in uso. */
    val statistics: DayStatisticsEntity?,
    /** Statistiche provvisorie sostituite dal dato consolidato. */
    val superseded: DayStatisticsEntity?,
    val marked: Boolean,
    val value: Double?,
    /** Presente solo se il giorno è completo e la scala è pronta. */
    val band: Int?,
    val color: Int?,
    /** Fasce da lavorare quel giorno: una, oppure minima e massima. */
    val bands: List<Int> = listOfNotNull(band),
    val colors: List<Int> = listOfNotNull(color),
)

data class CalendarView(
    val calendar: CalendarEntity,
    val location: LocationEntity,
    val scale: ResolvedScale?,
    val candidate: ResolvedScale?,
    val days: Map<LocalDate, DayView>,
    val blanket: BlanketSpec,
    /** Tinte scelte, per colore della scala. */
    val shades: Map<Int, YarnShadeEntity>,
    /** Gomitoli comprati, per colore. */
    val stash: Map<Int, Int>,
    val memories: Map<LocalDate, DayMemoryEntity>,
) {
    /** I giorni o le settimane raccontati da ogni riga, in ordine di lavorazione. */
    val units: List<DateRange> = blanket.units(calendar.period)

    /**
     * Righe con un colore, in ordine di lavorazione. Una settimana ha la media dei suoi giorni, porta la data
     * dell'ultimo e compare solo quando sono arrivati tutti.
     */
    val rows: List<DayView> = units.mapNotNull { unit ->
        if (blanket.cadence == Cadence.DAY) days[unit.end]?.takeIf { it.band != null } else week(unit)
    }
    private val byUnit = rows.associateBy { it.date }

    private fun week(unit: DateRange): DayView? {
        val colored = unit.dates().toList().map { date -> days[date]?.takeIf { it.band != null } ?: return null }
        val resolved = scale ?: return null
        fun mean(pick: (DayView) -> Double?): Double? {
            return colored.map { pick(it) ?: return null }.average()
        }
        val value = mean { it.value } ?: return null
        val band = resolved.bandOf(unit.end, value) ?: return null
        val bands = resolved.bandsOf(
            blanket.pattern, unit.end, value, mean { it.statistics?.values?.min }, mean { it.statistics?.values?.max },
        ) ?: return null
        val palette = resolved.definition.colors
        return colored.last().copy(value = value, band = band, color = palette[band], bands = bands, colors = bands.map(palette::get))
    }

    /** Il giorno o la settimana a cui appartiene la data; null se il lavoro finisce prima. */
    fun unitAt(date: LocalDate): DateRange? =
        units.getOrNull(((date.toEpochDay() - calendar.startDate.toEpochDay()) / blanket.cadence.days).toInt())?.takeIf { date in it }

    fun rowAt(date: LocalDate): DayView? = unitAt(date)?.let { byUnit[it.end] }

    /** I colori di ogni riga dell'intero lavoro, null dove non ci sono ancora. */
    val unitColors: List<List<Int>?> by lazy { units.map { byUnit[it.end]?.colors } }

    /** La prossima riga da lavorare: la prima colorata e non ancora fatta. */
    val nextRow: DayView? = rows.firstOrNull { !it.marked }

    /** Righe ancora da fare, raggruppate quando il colore è lo stesso. */
    val todo: List<WorkRun> by lazy { WorkRun.group(rows.filter { !it.marked }.map { it.date to it.bands }) }

    /** Filo già lavorato, per fascia. */
    val worked: List<Double> by lazy {
        YarnEstimator.worked(
            rows.filter { it.marked }.associate { it.date to it.bands }, scale?.definition?.colors?.size ?: 0, blanket,
        )
    }

    fun stashOf(yarn: BandYarn): Stash {
        val color = scale?.definition?.colors?.getOrNull(yarn.band)
        return Stash.of(stash[color] ?: 0, yarn, worked.getOrElse(yarn.band) { 0.0 }, blanket)
    }

    val unseen: List<LocalDate> =
        rows.filter { it.acquisition?.seen == false }.map { it.date }

    /** Giorni che cambierebbero fascia o colore adottando la scala proposta. */
    fun changesWith(candidate: ResolvedScale): List<ScaleChange> = rows.mapNotNull { day ->
        val value = day.value ?: return@mapNotNull null
        val from = day.band ?: return@mapNotNull null
        val to = candidate.bandOf(day.date, value) ?: return@mapNotNull null
        val fromColor = day.color ?: return@mapNotNull null
        val toColor = candidate.definition.colors[to]
        ScaleChange(day.date, value, from, to, fromColor, toColor).takeIf { from != to || fromColor != toColor }
    }.sortedBy { it.date }
}

data class ScaleChange(
    val date: LocalDate,
    val value: Double,
    val fromBand: Int,
    val toBand: Int,
    val fromColor: Int,
    val toColor: Int,
)

class CalendarRepository(private val db: AppDatabase, private val clock: Clock = Clock.systemUTC()) {
    private val calendars = db.calendars()
    private val weather = db.weather()

    fun observeIds(): Flow<List<Long>> =
        calendars.observeAll().map { list -> list.map { it.calendar.id } }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(calendarId: Long): Flow<CalendarView?> = combine(
        calendars.observe(calendarId),
        calendars.observeScales(calendarId),
    ) { row, scales -> row to scales }.flatMapLatest { (row, scales) ->
        if (row == null) return@flatMapLatest flowOf(null)
        val calendar = row.calendar
        combine(
            resolve(scales.find { it.id == calendar.activeScaleId }, calendar.aggregate),
            resolve(scales.find { it.id == calendar.candidateScaleId }, calendar.aggregate),
            weather.observeDays(calendarId),
            weather.observeStatistics(calendarId),
            combine(
                weather.observeMarks(calendarId), calendars.observeBlanket(calendarId), calendars.observeShades(calendarId),
                calendars.observeStash(calendarId), calendars.observeMemories(calendarId), ::Extras,
            ),
        ) { active, candidate, days, statistics, extras ->
            val saved = extras.blanket?.toSpec() ?: BlanketSizes.default(calendar.period.days)
            // Minima e massima si confrontano con soglie in gradi: rispetto al solito non avrebbero senso.
            val seasonal = active?.definition?.type == ScaleType.SEASONAL_PERCENTILE
            val blanket = if (seasonal && saved.pattern == Pattern.MIN_MAX) saved.copy(pattern = Pattern.ROWS) else saved
            CalendarView(
                calendar, row.location, active, candidate,
                // I giorni fuori periodo restano nel database, nel caso le date tornino quelle di prima.
                buildDays(
                    calendar.aggregate, blanket.pattern, active, days.filter { it.date in calendar.period }, statistics, extras.marks,
                ),
                blanket,
                extras.shades.associateBy { it.color },
                extras.stash.associate { it.color to it.balls },
                extras.memories.associateBy { it.date },
            )
        }
    }

    private class Extras(
        val marks: List<DayMarkEntity>,
        val blanket: BlanketEntity?,
        val shades: List<YarnShadeEntity>,
        val stash: List<YarnStashEntity>,
        val memories: List<DayMemoryEntity>,
    )

    private fun resolve(scale: ScaleEntity?, aggregate: Aggregate): Flow<ResolvedScale?> = when {
        scale == null -> flowOf(null)
        scale.type == ScaleType.ABSOLUTE -> flowOf(ResolvedScale(scale, emptyMap()))
        else -> calendars.observeThresholds(scale.id, aggregate).map { rows ->
            ResolvedScale(scale, rows.associate { it.monthDay to it.thresholds })
        }
    }

    private fun buildDays(
        aggregate: Aggregate,
        pattern: Pattern,
        scale: ResolvedScale?,
        days: List<DayAcquisitionEntity>,
        statistics: List<DayStatisticsEntity>,
        marks: List<DayMarkEntity>,
    ): Map<LocalDate, DayView> {
        val statisticsByDate = statistics.groupBy { it.date }
        val marked = marks.mapTo(HashSet()) { it.date }
        return days.associate { day ->
            val available = statisticsByDate[day.date].orEmpty()
            val current = available.find { it.source == day.source }
            val value = current?.values?.value(aggregate)
            val band = if (day.isColorable && value != null) scale?.bandOf(day.date, value) else null
            val bands = when {
                band == null || scale == null -> emptyList()
                pattern == Pattern.MIN_MAX -> scale.bandsOf(pattern, day.date, value, current?.values?.min, current?.values?.max).orEmpty()
                else -> listOf(band)
            }
            day.date to DayView(
                date = day.date,
                acquisition = day,
                statistics = current,
                superseded = available.find {
                    day.source?.isReanalysis == true && !it.source.isReanalysis && it.values.isComplete
                },
                marked = day.date in marked,
                value = value,
                band = band,
                color = band?.let { scale?.definition?.colors?.get(it) },
                bands = bands,
                colors = bands.mapNotNull { scale?.definition?.colors?.get(it) },
            )
        }
    }

    suspend fun create(
        place: Place,
        period: DateRange,
        aggregate: Aggregate,
        definition: ScaleDefinition,
        name: String = place.name,
        blanket: BlanketSpec? = null,
    ): Long = db.withTransaction {
        definition.problem()?.let { throw IllegalArgumentException(it) }
        val locationId = calendars.findLocation(place.latitude, place.longitude, place.zoneId)?.id
            ?: calendars.insert(
                LocationEntity(
                    name = place.name, area = place.area, country = place.country,
                    latitude = place.latitude, longitude = place.longitude, zoneId = place.zoneId,
                ),
            )
        val id = calendars.insert(
            CalendarEntity(
                name = name, locationId = locationId, startDate = period.start, endDate = period.end,
                aggregate = aggregate, createdAt = clock.instant(),
            ),
        )
        calendars.activateScale(id, insertScale(id, definition, ZoneId.of(place.zoneId)))
        blanket?.let { setBlanket(id, it) }
        id
    }

    private suspend fun insertScale(calendarId: Long, definition: ScaleDefinition, zone: ZoneId): Long {
        val history = if (definition.type == ScaleType.SEASONAL_PERCENTILE) {
            SeasonalPercentiles.historyRange(definition.historyYears, zone, clock.instant())
        } else {
            null
        }
        return calendars.insert(
            ScaleEntity(
                calendarId = calendarId,
                version = calendars.lastScaleVersion(calendarId) + 1,
                type = definition.type,
                boundaries = definition.boundaries,
                colors = definition.colors,
                historyYears = definition.historyYears,
                windowDays = definition.windowDays,
                historyStart = history?.start,
                historyEnd = history?.end,
                historySource = null,
                ready = history == null,
                createdAt = clock.instant(),
            ),
        )
    }

    /** Crea una nuova versione della scala senza applicarla: serve la conferma dell'utente. */
    suspend fun proposeScale(calendarId: Long, definition: ScaleDefinition) = db.withTransaction {
        definition.problem()?.let { throw IllegalArgumentException(it) }
        val calendar = calendars.calendar(calendarId) ?: return@withTransaction
        calendar.candidateScaleId?.let { calendars.deleteScale(it) }
        val zone = calendars.location(calendar.locationId).zone
        calendars.setCandidate(calendarId, insertScale(calendarId, definition, zone))
    }

    suspend fun acceptCandidate(calendarId: Long) = db.withTransaction {
        val candidate = calendars.calendar(calendarId)?.candidateScaleId ?: return@withTransaction
        if (calendars.scale(candidate)?.ready != true) return@withTransaction
        calendars.activateScale(calendarId, candidate)
        // Se la scala precedente non era mai stata calibrata, questi giorni prendono colore adesso.
        weather.claimColored(calendarId, clock.instant())
    }

    suspend fun discardCandidate(calendarId: Long) = db.withTransaction {
        val candidate = calendars.calendar(calendarId)?.candidateScaleId ?: return@withTransaction
        calendars.setCandidate(calendarId, null)
        calendars.deleteScale(candidate)
    }

    suspend fun setAggregate(calendarId: Long, aggregate: Aggregate) = calendars.setAggregate(calendarId, aggregate)

    suspend fun setMonitoring(calendarId: Long, active: Boolean) =
        calendars.setMonitoring(calendarId, if (active) Monitoring.ACTIVE else Monitoring.STOPPED)

    /** Solo i giorni colorati si possono marcare; smarcare è sempre possibile. */
    suspend fun setMarked(calendarId: Long, date: LocalDate, marked: Boolean) = db.withTransaction {
        if (!marked) {
            weather.deleteMark(calendarId, date)
        } else if (weather.day(calendarId, date)?.coloredAt != null) {
            weather.insertMark(DayMarkEntity(calendarId, date, clock.instant()))
        }
    }

    suspend fun setMarked(calendarId: Long, dates: List<LocalDate>, marked: Boolean) = db.withTransaction {
        dates.forEach { setMarked(calendarId, it, marked) }
    }

    /** Segna fatte tutte le righe colorate fino al giorno indicato, compreso. */
    suspend fun markThrough(calendarId: Long, date: LocalDate) {
        val start = calendars.calendar(calendarId)?.startDate ?: return
        weather.markThrough(calendarId, start, date, clock.instant())
    }

    /** Cambia le date. Colori e righe fatte fuori dal nuovo periodo restano da parte, non si cancellano. */
    suspend fun setPeriod(calendarId: Long, period: DateRange) = db.withTransaction {
        calendars.setPeriod(calendarId, period.start, period.end)
        calendars.reopen(calendarId)
    }

    suspend fun setStash(calendarId: Long, color: Int, balls: Int) =
        calendars.upsertStash(YarnStashEntity(calendarId, color, balls.coerceIn(0, 999)))

    /** Un ricordo senza testo né foto non esiste. */
    suspend fun setMemory(calendarId: Long, date: LocalDate, note: String, photo: String?) =
        if (note.isBlank() && photo == null) calendars.deleteMemory(calendarId, date)
        else calendars.upsertMemory(DayMemoryEntity(calendarId, date, note, photo))

    suspend fun setNote(calendarId: Long, date: LocalDate, note: String) = db.withTransaction {
        setMemory(calendarId, date, note, calendars.memory(calendarId, date)?.photo)
    }

    suspend fun setPhoto(calendarId: Long, date: LocalDate, photo: String?) = db.withTransaction {
        setMemory(calendarId, date, calendars.memory(calendarId, date)?.note.orEmpty(), photo)
    }

    suspend fun photos(): Set<String> = calendars.photos().toSet()

    suspend fun setBlanket(calendarId: Long, spec: BlanketSpec) {
        spec.problem()?.let { throw IllegalArgumentException(it) }
        calendars.upsertBlanket(BlanketEntity(calendarId, spec))
    }

    /** Sostituisce tutte le tinte: una coperta si lavora con una sola linea di filato. */
    suspend fun setLine(calendarId: Long, colors: List<Int>, match: LineMatch) = db.withTransaction {
        calendars.deleteShades(calendarId)
        calendars.upsertShades(colors.zip(match.shades) { color, shade -> YarnShadeEntity(calendarId, color, shade) })
    }

    suspend fun setShade(calendarId: Long, color: Int, match: ShadeMatch) =
        calendars.upsertShades(listOf(YarnShadeEntity(calendarId, color, match)))

    suspend fun clearShades(calendarId: Long) = calendars.deleteShades(calendarId)

    /** Stima del filato, aggiornata a ogni nuovo colore, misura o anno di storico. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeYarn(calendarId: Long): Flow<YarnEstimate?> = observe(calendarId).flatMapLatest { view ->
        if (view == null) return@flatMapLatest flowOf(null)
        weather.observeHistory(view.location.id, view.location.archiveSource).map { estimateYarn(view, it) }
    }.flowOn(Dispatchers.Default)

    private fun estimateYarn(view: CalendarView, history: List<HistoryDayEntity>): YarnEstimate? {
        val scale = view.scale ?: return null
        val days = history.associateBy { it.date }
        val years = history.groupingBy { it.date.year }.eachCount().filterValues { it >= MIN_DAYS_IN_YEAR }
            .keys.sorted().takeLast(ESTIMATE_YEARS)
        return YarnEstimator.estimate(
            view.units.map { it.end }, view.rows.associate { it.date to it.bands },
            scale.definition.colors.size, years, view.blanket,
        ) { year, end ->
            val unit = requireNotNull(view.unitAt(end))
            // Una settimana a cavallo di capodanno comincia nell'anno storico precedente, se c'è.
            val same = unit.dates().toList().map {
                days[YarnEstimator.sameDay(it, year - (end.year - it.year))] ?: days[YarnEstimator.sameDay(it, year)]
            }
            fun mean(pick: (HistoryDayEntity) -> Double?): Double? {
                return same.map { day -> day?.let(pick) ?: return null }.average()
            }
            scale.bandsOf(view.blanket.pattern, end, mean { it.value(view.calendar.aggregate) }, mean { it.min }, mean { it.max })
        }
    }

    suspend fun markSeen(calendarId: Long) = weather.markSeen(calendarId)

    suspend fun delete(calendarId: Long) = calendars.delete(calendarId)

    suspend fun hasActive(): Boolean = calendars.activeIds().isNotEmpty()

    companion object {
        /** Anni passati su cui si basa la stima dei giorni futuri. */
        const val ESTIMATE_YEARS = 10
        private const val MIN_DAYS_IN_YEAR = 360
    }
}
