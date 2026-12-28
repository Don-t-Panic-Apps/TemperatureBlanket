package io.github.giuliorossetti.temperatureblanket

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.giuliorossetti.temperatureblanket.api.Place
import io.github.giuliorossetti.temperatureblanket.api.WeatherApi
import io.github.giuliorossetti.temperatureblanket.api.WeatherException
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.data.AppDatabase
import io.github.giuliorossetti.temperatureblanket.data.DataSource
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class MutableClock(var now: Instant) : Clock() {
    override fun instant() = now
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId) = this
    fun advanceDays(days: Long) {
        now = now.plus(Duration.ofDays(days))
    }
}

/** Open-Meteo simulato: previsioni comprese nella risposta e rianalisi in ritardo di cinque giorni. */
class FakeWeather(private val clock: Clock) : WeatherApi {
    var forecastTemperature: (Long) -> Double = { 8.0 }
    var archiveTemperature: (Long) -> Double = { 8.0 }
    var missingForecast: (Long) -> Boolean = { false }
    var landAvailable = true
    var failure: WeatherException? = null
    var archiveDelayDays = 5L

    data class ArchiveCall(val dates: DateRange, val source: DataSource)

    val archiveCalls = mutableListOf<ArchiveCall>()
    val recentCalls = mutableListOf<Int>()
    val calls get() = archiveCalls.size + recentCalls.size

    override suspend fun searchPlaces(query: String) = listOf(PISA)
    override suspend fun zoneOf(latitude: Double, longitude: Double) = "Europe/Rome"

    private fun hours(from: LocalDate, to: LocalDate) =
        from.atStartOfDay().toEpochSecond(ZoneOffset.UTC) until to.plusDays(1).atStartOfDay().toEpochSecond(ZoneOffset.UTC) step 3600

    override suspend fun recent(latitude: Double, longitude: Double, pastDays: Int): Map<Long, Double> {
        recentCalls += pastDays
        failure?.let { throw it }
        val today = LocalDate.now(clock)
        return hours(today.minusDays(pastDays.toLong()), today).filterNot(missingForecast).associateWith(forecastTemperature)
    }

    override suspend fun archive(
        latitude: Double,
        longitude: Double,
        utcDates: DateRange,
        source: DataSource,
    ): Map<Long, Double> {
        archiveCalls += ArchiveCall(utcDates, source)
        failure?.let { throw it }
        if (source == DataSource.ERA5_LAND && !landAvailable) return emptyMap()
        val limit = clock.instant().epochSecond - archiveDelayDays * 86_400
        return hours(utcDates.start, utcDates.end).filter { it < limit }.associateWith(archiveTemperature)
    }

    companion object {
        val PISA = Place("Pisa", "Toscana", "Italia", 43.7085, 10.4036, "Europe/Rome")
    }
}

fun inMemoryDatabase(): AppDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries().build()
