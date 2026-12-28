package io.github.giuliorossetti.temperatureblanket

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.giuliorossetti.temperatureblanket.api.OpenMeteoParser
import io.github.giuliorossetti.temperatureblanket.api.WeatherException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OpenMeteoParserTest {

    @Test
    fun `legge le ore e scarta i valori nulli`() {
        val json = OpenMeteoParser.body(
            200,
            """{"utc_offset_seconds":0,"hourly":{"time":[1774656000,1774659600,1774663200],"temperature_2m":[7.5,null,-1]}}""",
        )
        assertEquals(mapOf(1774656000L to 7.5, 1774663200L to -1.0), OpenMeteoParser.hourly(json))
    }

    @Test
    fun `distingue errori temporanei e permanenti`() {
        fun error(code: Int, text: String) = assertThrows(WeatherException::class.java) { OpenMeteoParser.body(code, text) }
        val bad = error(400, """{"error":true,"reason":"Parameter 'start_date' is out of allowed range"}""")
        assertFalse(bad.transient)
        assertTrue(bad.message!!.contains("start_date"))
        assertTrue(error(429, """{"error":true,"reason":"Minutely API request limit exceeded."}""").transient)
        assertTrue(error(503, "<html>").transient)
        assertTrue(error(200, "troncato{").transient)
    }

    @Test
    fun `disambigua le localita e scarta i fusi sconosciuti`() {
        val json = OpenMeteoParser.body(
            200,
            """{"results":[
              {"name":"Pisa","latitude":43.70853,"longitude":10.4036,"timezone":"Europe/Rome","country":"Italia","admin1":"Toscana","admin2":"Pisa"},
              {"name":"Altrove","latitude":1,"longitude":2,"timezone":"Nessun/Fuso","country":"X"}]}""",
        )
        val place = OpenMeteoParser.places(json).single()
        assertEquals("Toscana, Pisa", place.area)
        assertEquals("Italia", place.country)
        assertEquals(emptyList<Any>(), OpenMeteoParser.places(OpenMeteoParser.body(200, """{"generationtime_ms":0.5}""")))
    }
}
