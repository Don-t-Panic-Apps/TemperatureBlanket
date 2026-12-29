package io.github.giuliorossetti.temperatureblanket.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.BlanketSpec
import io.github.giuliorossetti.temperatureblanket.core.Cadence
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.DayProgress
import io.github.giuliorossetti.temperatureblanket.core.DayStatistics
import io.github.giuliorossetti.temperatureblanket.core.Model
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
import io.github.giuliorossetti.temperatureblanket.core.ShadeMatch
import io.github.giuliorossetti.temperatureblanket.core.Technique
import io.github.giuliorossetti.temperatureblanket.core.YarnWeight
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Provenienza di una serie oraria. [apiModel] è il valore del parametro `models`. */
enum class DataSource(val label: String, val apiModel: String?) {
    FORECAST("Open-Meteo Forecast API (past_days)", null),
    ERA5_LAND("ERA5-Land, Open-Meteo Historical Weather API", "era5_land"),
    ERA5("ERA5, Open-Meteo Historical Weather API", "era5"),
    ;

    val isReanalysis: Boolean get() = apiModel != null
}

enum class Monitoring { ACTIVE, STOPPED, COMPLETED }

@Entity(
    tableName = "location",
    indices = [Index(value = ["latitude", "longitude", "zoneId"], unique = true)],
)
data class LocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val area: String?,
    val country: String?,
    val latitude: Double,
    val longitude: Double,
    val zoneId: String,
    /** ERA5-Land, salvo le celle in cui non ha dati (piccole isole, mare). */
    val archiveSource: DataSource = DataSource.ERA5_LAND,
) {
    val zone: ZoneId get() = ZoneId.of(zoneId)
}

@Entity(
    tableName = "calendar",
    foreignKeys = [ForeignKey(LocationEntity::class, ["id"], ["locationId"])],
    indices = [Index("locationId")],
)
data class CalendarEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val locationId: Long,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val aggregate: Aggregate,
    val activeScaleId: Long? = null,
    /** Scala proposta, in attesa che l'utente ne confermi gli effetti. */
    val candidateScaleId: Long? = null,
    val monitoring: Monitoring = Monitoring.ACTIVE,
    val createdAt: Instant,
    val lastSyncAt: Instant? = null,
    val lastProblem: String? = null,
) {
    val period: DateRange get() = DateRange(startDate, endDate)
}

/** Versione immutabile della scala di un calendario; ogni modifica ne crea una nuova. */
@Entity(
    tableName = "scale",
    foreignKeys = [ForeignKey(CalendarEntity::class, ["id"], ["calendarId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("calendarId")],
)
data class ScaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val calendarId: Long,
    val version: Int,
    val type: ScaleType,
    val boundaries: List<Double>,
    val colors: List<Int>,
    val historyYears: Int,
    val windowDays: Int,
    val historyStart: LocalDate?,
    val historyEnd: LocalDate?,
    val historySource: DataSource?,
    /** Falso finché le soglie percentili non sono state calcolate. */
    val ready: Boolean,
    val createdAt: Instant,
) {
    val definition: ScaleDefinition
        get() = ScaleDefinition(type, boundaries, colors, historyYears, windowDays)
}

/** Soglie in °C congelate, per giorno di calendario (mese × 100 + giorno) e per aggregato. */
@Entity(
    tableName = "scale_threshold",
    primaryKeys = ["scaleId", "aggregate", "monthDay"],
    foreignKeys = [ForeignKey(ScaleEntity::class, ["id"], ["scaleId"], onDelete = ForeignKey.CASCADE)],
)
data class ScaleThresholdEntity(
    val scaleId: Long,
    val aggregate: Aggregate,
    val monthDay: Int,
    val thresholds: List<Double>,
)

/** Aggregati giornalieri dello storico: le ore non servono più dopo il calcolo. */
@Entity(tableName = "history_day", primaryKeys = ["locationId", "source", "date"])
data class HistoryDayEntity(
    val locationId: Long,
    val source: DataSource,
    val date: LocalDate,
    val mean: Double?,
    val median: Double?,
    val iqrMean: Double?,
    val complete: Boolean,
    /** Assenti nello storico scaricato prima che esistesse il disegno a minima e massima. */
    val min: Double?,
    val max: Double?,
) {
    fun value(aggregate: Aggregate): Double? = when (aggregate) {
        Aggregate.MEAN -> mean
        Aggregate.MEDIAN -> median
        Aggregate.IQR_MEAN -> iqrMean
    }
}

@Entity(tableName = "hourly", primaryKeys = ["locationId", "source", "epochSecond"])
data class HourlyEntity(
    val locationId: Long,
    val source: DataSource,
    val epochSecond: Long,
    val temperature: Double,
    val fetchedAt: Instant,
)

/** Stato di acquisizione di un giorno; l'assenza della riga equivale a [AcquisitionStatus.NONE]. */
@Entity(
    tableName = "day_acquisition",
    primaryKeys = ["calendarId", "date"],
    foreignKeys = [ForeignKey(CalendarEntity::class, ["id"], ["calendarId"], onDelete = ForeignKey.CASCADE)],
)
data class DayAcquisitionEntity(
    val calendarId: Long,
    val date: LocalDate,
    val status: AcquisitionStatus = AcquisitionStatus.NONE,
    val source: DataSource? = null,
    /** 1 al primo dato completo, +1 a ogni sostituzione con una fonte successiva. */
    val revision: Int = 0,
    val fetchedAt: Instant? = null,
    val archiveAttempts: Int = 0,
    val lastArchiveAttempt: Instant? = null,
    val problem: String? = null,
    /** Impostato una sola volta: è anche la prenotazione dell'unica notifica. */
    val coloredAt: Instant? = null,
    val seen: Boolean = true,
) {
    val isColorable: Boolean
        get() = status == AcquisitionStatus.PROVISIONAL || status == AcquisitionStatus.CONSOLIDATED

    fun progress() = DayProgress(date, status, archiveAttempts, lastArchiveAttempt)
}

/** Statistiche per fonte: provvisorie e consolidate convivono, così la revisione resta visibile. */
@Entity(
    tableName = "day_statistics",
    primaryKeys = ["calendarId", "date", "source"],
    foreignKeys = [ForeignKey(CalendarEntity::class, ["id"], ["calendarId"], onDelete = ForeignKey.CASCADE)],
)
data class DayStatisticsEntity(
    val calendarId: Long,
    val date: LocalDate,
    val source: DataSource,
    @Embedded val values: DayStatistics,
    val computedAt: Instant,
)

/** Marcatura manuale: la riga esiste solo per i giorni marcati e nessun aggiornamento la tocca. */
@Entity(
    tableName = "day_mark",
    primaryKeys = ["calendarId", "date"],
    foreignKeys = [ForeignKey(CalendarEntity::class, ["id"], ["calendarId"], onDelete = ForeignKey.CASCADE)],
)
data class DayMarkEntity(val calendarId: Long, val date: LocalDate, val markedAt: Instant)

/** Misure e filato scelti dall'utente; senza riga vale la proposta predefinita. */
@Entity(
    tableName = "blanket",
    foreignKeys = [ForeignKey(CalendarEntity::class, ["id"], ["calendarId"], onDelete = ForeignKey.CASCADE)],
)
data class BlanketEntity(
    @PrimaryKey val calendarId: Long,
    val widthCm: Int,
    val rowsPerDay: Int,
    val weight: YarnWeight,
    val technique: Technique,
    val ballMetres: Int,
    val sampleRowMetres: Double?,
    @ColumnInfo(defaultValue = "ROWS") val pattern: Pattern,
    @ColumnInfo(defaultValue = "10") val squareCm: Int,
    @ColumnInfo(defaultValue = "BLANKET") val model: Model,
    @ColumnInfo(defaultValue = "DAY") val cadence: Cadence,
    val swatchStitches: Double?,
    val swatchRows: Double?,
    val customStitches: Int?,
    val customRows: Int?,
) {
    constructor(calendarId: Long, spec: BlanketSpec) : this(
        calendarId, spec.widthCm, spec.rowsPerDay, spec.weight, spec.technique, spec.ballMetres, spec.sampleRowMetres,
        spec.pattern, spec.squareCm, spec.model, spec.cadence, spec.swatchStitches, spec.swatchRows,
        spec.customStitches, spec.customRows,
    )

    fun toSpec() = BlanketSpec(
        widthCm, rowsPerDay, weight, technique, ballMetres, sampleRowMetres, pattern, squareCm,
        model, cadence, swatchStitches, swatchRows, customStitches, customRows,
    )
}

/**
 * Tinta reale scelta per un colore della scala. La chiave è il colore, non la fascia: spostando le
 * soglie le tinte restano, cambiando un colore va scelta di nuovo.
 */
@Entity(
    tableName = "yarn_shade",
    primaryKeys = ["calendarId", "color"],
    foreignKeys = [ForeignKey(CalendarEntity::class, ["id"], ["calendarId"], onDelete = ForeignKey.CASCADE)],
)
data class YarnShadeEntity(
    val calendarId: Long,
    val color: Int,
    val brand: String,
    val line: String,
    val shade: String,
    val shadeColor: Int,
    val url: String,
) {
    constructor(calendarId: Long, color: Int, match: ShadeMatch) : this(
        calendarId, color, match.line.brand, match.line.name, match.shade.name, match.shade.color, match.line.url,
    )

    val lineName: String get() = "$brand $line"
}

/** Gomitoli comprati in tutto per un colore, compresi quelli già lavorati. */
@Entity(
    tableName = "yarn_stash",
    primaryKeys = ["calendarId", "color"],
    foreignKeys = [ForeignKey(CalendarEntity::class, ["id"], ["calendarId"], onDelete = ForeignKey.CASCADE)],
)
data class YarnStashEntity(val calendarId: Long, val color: Int, val balls: Int)

/** Un ricordo legato a un giorno. [photo] è il nome del file nella cartella delle foto. */
@Entity(
    tableName = "day_memory",
    primaryKeys = ["calendarId", "date"],
    foreignKeys = [ForeignKey(CalendarEntity::class, ["id"], ["calendarId"], onDelete = ForeignKey.CASCADE)],
)
data class DayMemoryEntity(val calendarId: Long, val date: LocalDate, val note: String, val photo: String?)
