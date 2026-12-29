package io.github.giuliorossetti.temperatureblanket.api

import io.github.giuliorossetti.temperatureblanket.core.CallBudget
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.Language
import io.github.giuliorossetti.temperatureblanket.core.t
import io.github.giuliorossetti.temperatureblanket.data.DataSource
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.DateTimeException
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import org.json.JSONException
import org.json.JSONObject

data class Place(
    val name: String,
    val area: String?,
    val country: String?,
    val latitude: Double,
    val longitude: Double,
    val zoneId: String,
)

/** @property transient vero se ha senso riprovare da soli più tardi. */
class WeatherException(message: String, val transient: Boolean, cause: Throwable? = null) : Exception(message, cause)

/** Le serie associano ogni ora (epoch in secondi, UTC) alla temperatura; le ore mancanti sono assenti. */
interface WeatherApi {
    suspend fun searchPlaces(query: String): List<Place>
    suspend fun zoneOf(latitude: Double, longitude: Double): String
    suspend fun recent(latitude: Double, longitude: Double, pastDays: Int): Map<Long, Double>
    suspend fun archive(latitude: Double, longitude: Double, utcDates: DateRange, source: DataSource): Map<Long, Double>
}

class OpenMeteoClient(private val budget: CallBudget = CallBudget()) : WeatherApi {

    override suspend fun searchPlaces(query: String): List<Place> = OpenMeteoParser.places(
        get("https://geocoding-api.open-meteo.com/v1/search?name=${encode(query)}&count=10&language=${Language.current.tag}&format=json"),
    )

    override suspend fun zoneOf(latitude: Double, longitude: Double): String = OpenMeteoParser.zone(
        get("$FORECAST?${position(latitude, longitude)}&current=temperature_2m&forecast_days=1&timezone=auto"),
    )

    override suspend fun recent(latitude: Double, longitude: Double, pastDays: Int): Map<Long, Double> =
        OpenMeteoParser.hourly(
            get(
                "$FORECAST?${position(latitude, longitude)}&past_days=$pastDays&forecast_days=1&$HOURLY",
                CallBudget.weightOf(pastDays + 1L),
            ),
        )

    override suspend fun archive(
        latitude: Double,
        longitude: Double,
        utcDates: DateRange,
        source: DataSource,
    ): Map<Long, Double> = OpenMeteoParser.hourly(
        get(
            "$ARCHIVE?${position(latitude, longitude)}&start_date=${utcDates.start}&end_date=${utcDates.end}" +
                "&models=${requireNotNull(source.apiModel)}&$HOURLY",
            CallBudget.weightOf(utcDates.days),
        ),
    )

    private suspend fun get(url: String, weight: Double = 1.0): JSONObject {
        while (true) {
            val wait = budget.tryAcquire(weight, System.nanoTime() / 1_000_000)
            if (wait == 0L) break
            delay(wait)
        }
        val (code, body) = try {
            runInterruptible(Dispatchers.IO) { request(url) }
        } catch (e: IOException) {
            throw WeatherException(t("Rete o servizio Open-Meteo non raggiungibile.", "I can't reach Open-Meteo. Check your connection."), transient = true, e)
        }
        return OpenMeteoParser.body(code, body)
    }

    private fun request(url: String): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            connection.setRequestProperty("User-Agent", "TemperatureBlanket/1.0 (Android)")
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            return code to (stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            connection.disconnect()
        }
    }

    private fun position(latitude: Double, longitude: Double) =
        String.format(Locale.ROOT, "latitude=%.4f&longitude=%.4f", latitude, longitude)

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private companion object {
        const val FORECAST = "https://api.open-meteo.com/v1/forecast"
        const val ARCHIVE = "https://archive-api.open-meteo.com/v1/archive"

        /** Istanti Unix in UTC: l'offset fisso restituito dall'API non è affidabile al cambio dell'ora. */
        const val HOURLY = "hourly=temperature_2m&timeformat=unixtime&timezone=GMT&temperature_unit=celsius"
    }
}

object OpenMeteoParser {
    fun body(code: Int, text: String): JSONObject {
        val json = try {
            JSONObject(text)
        } catch (e: JSONException) {
            if (code in 200..299) throw WeatherException(t("Risposta di Open-Meteo non valida.", "Open-Meteo sent an answer I can't read."), transient = true, e)
            null
        }
        if (code in 200..299 && json != null && !json.optBoolean("error")) return json
        val reason = json?.optString("reason").orEmpty()
        throw when {
            code == 429 -> WeatherException(t("Limite di richieste a Open-Meteo raggiunto; riprovo più tardi.", "Too many requests to Open-Meteo for now; I'll try again later."), true)
            code >= 500 || code == 408 -> WeatherException(t("Open-Meteo è temporaneamente indisponibile (HTTP $code).", "Open-Meteo is temporarily unavailable (HTTP $code)."), true)
            else -> WeatherException(t("Open-Meteo ha rifiutato la richiesta (HTTP $code). $reason", "Open-Meteo refused the request (HTTP $code). $reason").trim(), false)
        }
    }

    fun hourly(json: JSONObject): Map<Long, Double> {
        val hourly = json.optJSONObject("hourly") ?: return emptyMap()
        val times = hourly.optJSONArray("time") ?: return emptyMap()
        val values = hourly.optJSONArray("temperature_2m")
            ?: throw WeatherException(t("Risposta di Open-Meteo senza temperature.", "Open-Meteo sent no temperatures."), transient = false)
        return buildMap(times.length()) {
            for (i in 0 until minOf(times.length(), values.length())) {
                if (values.isNull(i)) continue
                val value = values.optDouble(i)
                if (value.isFinite()) put(times.getLong(i), value)
            }
        }
    }

    fun zone(json: JSONObject): String = json.optString("timezone").takeIf(::isZone)
        ?: throw WeatherException(t("Fuso orario della località non riconosciuto.", "I don't recognise this place's time zone."), transient = false)

    fun places(json: JSONObject): List<Place> {
        val results = json.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val item = results.getJSONObject(i)
            val zone = item.optString("timezone")
            if (!isZone(zone)) return@mapNotNull null
            Place(
                name = item.getString("name"),
                area = listOf("admin1", "admin2", "admin3").map(item::optString).filter(String::isNotBlank)
                    .distinct().joinToString(", ").ifEmpty { null },
                country = item.optString("country").ifBlank { null },
                latitude = item.getDouble("latitude"),
                longitude = item.getDouble("longitude"),
                zoneId = zone,
            )
        }
    }

    fun isZone(id: String): Boolean = try {
        id.isNotBlank() && ZoneId.of(id) != null
    } catch (_: DateTimeException) {
        false
    }
}
