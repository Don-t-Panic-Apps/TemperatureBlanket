package io.github.giuliorossetti.temperatureblanket.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

data class CalendarWithLocation(
    @Embedded val calendar: CalendarEntity,
    @Relation(parentColumn = "locationId", entityColumn = "id") val location: LocationEntity,
)

@Dao
interface CalendarDao {
    @Insert suspend fun insert(location: LocationEntity): Long
    @Update suspend fun update(location: LocationEntity)

    @Query("SELECT * FROM location WHERE latitude = :latitude AND longitude = :longitude AND zoneId = :zoneId")
    suspend fun findLocation(latitude: Double, longitude: Double, zoneId: String): LocationEntity?

    @Query("SELECT * FROM location WHERE id = :id")
    suspend fun location(id: Long): LocationEntity

    @Insert suspend fun insert(calendar: CalendarEntity): Long

    @Query("SELECT * FROM calendar WHERE id = :id")
    suspend fun calendar(id: Long): CalendarEntity?

    @Query("SELECT id FROM calendar WHERE monitoring = 'ACTIVE' ORDER BY id")
    suspend fun activeIds(): List<Long>

    @Transaction
    @Query("SELECT * FROM calendar ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<CalendarWithLocation>>

    @Transaction
    @Query("SELECT * FROM calendar WHERE id = :id")
    fun observe(id: Long): Flow<CalendarWithLocation?>

    @Query("DELETE FROM calendar WHERE id = :id")
    suspend fun delete(id: Long)

    // Aggiornamenti mirati: la sincronizzazione non deve sovrascrivere scelte fatte nel frattempo.
    @Query("UPDATE calendar SET aggregate = :aggregate WHERE id = :id")
    suspend fun setAggregate(id: Long, aggregate: Aggregate)

    @Query("UPDATE calendar SET monitoring = :monitoring WHERE id = :id")
    suspend fun setMonitoring(id: Long, monitoring: Monitoring)

    @Query("UPDATE calendar SET monitoring = 'COMPLETED' WHERE id = :id AND monitoring = 'ACTIVE'")
    suspend fun completeIfActive(id: Long): Int

    @Query("UPDATE calendar SET lastSyncAt = COALESCE(:syncedAt, lastSyncAt), lastProblem = :problem WHERE id = :id")
    suspend fun setSyncOutcome(id: Long, syncedAt: Instant?, problem: String?)

    @Query("UPDATE calendar SET activeScaleId = :scaleId, candidateScaleId = NULL WHERE id = :id")
    suspend fun activateScale(id: Long, scaleId: Long)

    @Query("UPDATE calendar SET candidateScaleId = :scaleId WHERE id = :id")
    suspend fun setCandidate(id: Long, scaleId: Long?)

    @Insert suspend fun insert(scale: ScaleEntity): Long

    @Query("SELECT * FROM scale WHERE id = :id")
    suspend fun scale(id: Long): ScaleEntity?

    @Query("SELECT * FROM scale WHERE calendarId = :calendarId")
    fun observeScales(calendarId: Long): Flow<List<ScaleEntity>>

    @Query("SELECT COALESCE(MAX(version), 0) FROM scale WHERE calendarId = :calendarId")
    suspend fun lastScaleVersion(calendarId: Long): Int

    @Query("UPDATE scale SET ready = 1, historySource = :source WHERE id = :id")
    suspend fun markScaleReady(id: Long, source: DataSource)

    @Query("DELETE FROM scale WHERE id = :id")
    suspend fun deleteScale(id: Long)

    @Query("UPDATE calendar SET startDate = :start, endDate = :end WHERE id = :id")
    suspend fun setPeriod(id: Long, start: LocalDate, end: LocalDate)

    @Query("UPDATE calendar SET monitoring = 'ACTIVE' WHERE id = :id AND monitoring = 'COMPLETED'")
    suspend fun reopen(id: Long)

    // Letture complete, per controllare una copia di sicurezza prima di accettarla.
    @Query("SELECT * FROM location") suspend fun allLocations(): List<LocationEntity>
    @Query("SELECT * FROM calendar") suspend fun allCalendars(): List<CalendarEntity>
    @Query("SELECT * FROM scale") suspend fun allScales(): List<ScaleEntity>
    @Query("SELECT * FROM scale_threshold") suspend fun allThresholds(): List<ScaleThresholdEntity>
    @Query("SELECT * FROM blanket") suspend fun allBlankets(): List<BlanketEntity>
    @Query("SELECT * FROM day_acquisition") suspend fun allDays(): List<DayAcquisitionEntity>
    @Query("SELECT * FROM day_statistics") suspend fun allStatistics(): List<DayStatisticsEntity>

    @Upsert suspend fun upsertStash(stash: YarnStashEntity)

    @Query("SELECT * FROM yarn_stash WHERE calendarId = :calendarId")
    fun observeStash(calendarId: Long): Flow<List<YarnStashEntity>>

    @Upsert suspend fun upsertMemory(memory: DayMemoryEntity)

    @Query("DELETE FROM day_memory WHERE calendarId = :calendarId AND date = :date")
    suspend fun deleteMemory(calendarId: Long, date: LocalDate)

    @Query("SELECT * FROM day_memory WHERE calendarId = :calendarId")
    fun observeMemories(calendarId: Long): Flow<List<DayMemoryEntity>>

    @Query("SELECT * FROM day_memory WHERE calendarId = :calendarId AND date = :date")
    suspend fun memory(calendarId: Long, date: LocalDate): DayMemoryEntity?

    @Query("SELECT DISTINCT photo FROM day_memory WHERE photo IS NOT NULL")
    suspend fun photos(): List<String>

    @Upsert suspend fun upsertShades(shades: List<YarnShadeEntity>)

    @Query("DELETE FROM yarn_shade WHERE calendarId = :calendarId")
    suspend fun deleteShades(calendarId: Long)

    @Query("SELECT * FROM yarn_shade WHERE calendarId = :calendarId")
    fun observeShades(calendarId: Long): Flow<List<YarnShadeEntity>>

    @Upsert suspend fun upsertBlanket(blanket: BlanketEntity)

    @Query("SELECT * FROM blanket WHERE calendarId = :calendarId")
    fun observeBlanket(calendarId: Long): Flow<BlanketEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertThresholds(rows: List<ScaleThresholdEntity>)

    @Query("SELECT * FROM scale_threshold WHERE scaleId = :scaleId AND aggregate = :aggregate")
    fun observeThresholds(scaleId: Long, aggregate: Aggregate): Flow<List<ScaleThresholdEntity>>
}

@Dao
interface WeatherDao {
    @Upsert suspend fun upsertHourly(rows: List<HourlyEntity>)

    @Query(
        "SELECT * FROM hourly WHERE locationId = :locationId AND source = :source " +
            "AND epochSecond >= :from AND epochSecond < :to",
    )
    suspend fun hourly(locationId: Long, source: DataSource, from: Long, to: Long): List<HourlyEntity>

    @Upsert suspend fun upsertHistory(rows: List<HistoryDayEntity>)

    @Query("SELECT * FROM history_day WHERE locationId = :locationId AND source = :source AND date BETWEEN :from AND :to")
    suspend fun history(locationId: Long, source: DataSource, from: LocalDate, to: LocalDate): List<HistoryDayEntity>

    @Query("SELECT * FROM history_day WHERE locationId = :locationId AND source = :source AND complete = 1")
    fun observeHistory(locationId: Long, source: DataSource): Flow<List<HistoryDayEntity>>

    @Query("SELECT * FROM day_acquisition WHERE calendarId = :calendarId")
    suspend fun days(calendarId: Long): List<DayAcquisitionEntity>

    @Query("SELECT * FROM day_acquisition WHERE calendarId = :calendarId")
    fun observeDays(calendarId: Long): Flow<List<DayAcquisitionEntity>>

    @Query("SELECT * FROM day_acquisition WHERE calendarId = :calendarId AND date = :date")
    suspend fun day(calendarId: Long, date: LocalDate): DayAcquisitionEntity?

    @Upsert suspend fun upsertDay(day: DayAcquisitionEntity)
    @Upsert suspend fun upsertStatistics(row: DayStatisticsEntity)

    @Query("SELECT * FROM day_statistics WHERE calendarId = :calendarId")
    fun observeStatistics(calendarId: Long): Flow<List<DayStatisticsEntity>>

    @Query(
        "SELECT date FROM day_acquisition WHERE calendarId = :calendarId AND coloredAt IS NULL " +
            "AND status IN ('PROVISIONAL', 'CONSOLIDATED') ORDER BY date",
    )
    suspend fun datesToColor(calendarId: Long): List<LocalDate>

    @Query(
        "UPDATE day_acquisition SET coloredAt = :at, seen = 0 WHERE calendarId = :calendarId " +
            "AND coloredAt IS NULL AND status IN ('PROVISIONAL', 'CONSOLIDATED')",
    )
    suspend fun claimColored(calendarId: Long, at: Instant)

    @Query("UPDATE day_acquisition SET seen = 1 WHERE calendarId = :calendarId")
    suspend fun markSeen(calendarId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMark(mark: DayMarkEntity)

    @Query(
        "INSERT OR IGNORE INTO day_mark (calendarId, date, markedAt) SELECT calendarId, date, :at FROM day_acquisition " +
            "WHERE calendarId = :calendarId AND date BETWEEN :from AND :date AND coloredAt IS NOT NULL",
    )
    suspend fun markThrough(calendarId: Long, from: LocalDate, date: LocalDate, at: Instant)

    @Query("DELETE FROM day_mark WHERE calendarId = :calendarId AND date = :date")
    suspend fun deleteMark(calendarId: Long, date: LocalDate)

    @Query("SELECT * FROM day_mark WHERE calendarId = :calendarId")
    fun observeMarks(calendarId: Long): Flow<List<DayMarkEntity>>
}
