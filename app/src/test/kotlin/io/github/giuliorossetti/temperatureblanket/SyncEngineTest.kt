package io.github.giuliorossetti.temperatureblanket

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.giuliorossetti.temperatureblanket.api.WeatherException
import io.github.giuliorossetti.temperatureblanket.core.AcquisitionStatus
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.BlanketSpec
import io.github.giuliorossetti.temperatureblanket.core.Cadence
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.Language
import io.github.giuliorossetti.temperatureblanket.core.LocalDays
import io.github.giuliorossetti.temperatureblanket.core.Model
import io.github.giuliorossetti.temperatureblanket.core.Palette
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.data.AppDatabase
import io.github.giuliorossetti.temperatureblanket.data.CalendarRepository
import io.github.giuliorossetti.temperatureblanket.data.DataSource
import io.github.giuliorossetti.temperatureblanket.data.Monitoring
import io.github.giuliorossetti.temperatureblanket.sync.SyncEngine
import io.github.giuliorossetti.temperatureblanket.ui.Texts
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncEngineTest {
    private val rome = ZoneId.of("Europe/Rome")
    private val clock = MutableClock(Instant.parse("2026-12-28T12:00:00Z"))
    private val api = FakeWeather(clock)
    private val db = inMemoryDatabase()
    private val repository = CalendarRepository(db, clock)
    private val engine = SyncEngine(db, api, clock)

    private fun d(text: String) = LocalDate.parse(text)

    @After
    fun close() = db.close()

    private suspend fun create(
        from: String,
        to: String,
        definition: ScaleDefinition = ScaleDefinition.absolutePreset,
        aggregate: Aggregate = Aggregate.IQR_MEAN,
    ) = repository.create(FakeWeather.PISA, DateRange(d(from), d(to)), aggregate, definition)

    private suspend fun view(id: Long) = repository.observe(id).first()!!

    @Test
    fun `scenario di accettazione`() = runBlocking {
        val wave: (Long) -> Double = { 10 + 8 * sin(it / 500_000.0) + 3 * sin(it / 13_000.0) }
        api.archiveTemperature = wave
        api.forecastTemperature = { wave(it) + 0.2 }
        val id = create("2026-12-01", "2027-01-05", ScaleDefinition.percentilePreset.copy(historyYears = 3))

        val first = engine.sync(id)
        assertNull(first.problem)
        assertEquals(DateRange(d("2026-12-01"), d("2026-12-27")).dates().toList(), first.newlyColored)
        var view = view(id)
        assertEquals(AcquisitionStatus.CONSOLIDATED, view.days.getValue(d("2026-12-22")).acquisition!!.status)
        assertEquals(AcquisitionStatus.PROVISIONAL, view.days.getValue(d("2026-12-27")).acquisition!!.status)
        assertNull("oggi non si colora", view.days[d("2026-12-28")])
        assertEquals(d("2023-01-01"), view.scale!!.scale.historyStart)
        assertEquals(DataSource.ERA5_LAND, view.scale.scale.historySource)
        assertEquals(366, view.scale.seasonalThresholds.size)

        repository.setMarked(id, d("2026-12-10"), true)
        repository.setMarked(id, d("2026-12-27"), true)

        clock.advanceDays(1)
        assertEquals(listOf(d("2026-12-28")), engine.sync(id).newlyColored)
        assertEquals(emptyList<LocalDate>(), engine.sync(id).newlyColored)

        // Telefono spento per quattro giorni: si recupera tutto in una volta.
        clock.advanceDays(4)
        assertEquals(
            DateRange(d("2026-12-29"), d("2027-01-01")).dates().toList(), engine.sync(id).newlyColored,
        )
        assertEquals(Monitoring.ACTIVE, view(id).calendar.monitoring)

        clock.advanceDays(12)
        assertEquals(4, engine.sync(id).newlyColored.size)
        view = view(id)
        assertEquals(Monitoring.COMPLETED, view.calendar.monitoring)
        assertEquals(36, view.days.size)
        assertTrue(view.days.values.all { it.acquisition!!.status == AcquisitionStatus.CONSOLIDATED && it.band != null })
        assertEquals(setOf(d("2026-12-10"), d("2026-12-27")), view.days.values.filter { it.marked }.map { it.date }.toSet())

        val calls = api.calls
        clock.advanceDays(1)
        engine.sync(id)
        assertEquals("a calendario concluso non si chiama più l'API", calls, api.calls)
    }

    @Test
    fun `ripetere l'aggiornamento non duplica nulla`() = runBlocking {
        val id = create("2026-12-10", "2026-12-31")
        engine.sync(id)
        val before = view(id)
        val again = engine.sync(id, force = true)
        val after = view(id)
        assertEquals(emptyList<LocalDate>(), again.newlyColored)
        assertEquals(before.days.keys, after.days.keys)
        assertEquals(
            before.days.mapValues { it.value.acquisition!!.revision },
            after.days.mapValues { it.value.acquisition!!.revision },
        )
        assertEquals(before.days.mapValues { it.value.value }, after.days.mapValues { it.value.value })
    }

    @Test
    fun `la revisione cambia valore e colore ma non la marcatura e non notifica`() = runBlocking {
        api.forecastTemperature = { 4.0 }
        api.archiveTemperature = { 6.0 }
        val id = create("2026-12-27", "2026-12-27")
        assertEquals(1, engine.sync(id).newlyColored.size)
        repository.setMarked(id, d("2026-12-27"), true)
        val provisional = view(id).days.getValue(d("2026-12-27"))
        assertEquals(1, provisional.band)
        assertEquals(1, provisional.acquisition!!.revision)

        clock.advanceDays(7)
        assertEquals(emptyList<LocalDate>(), engine.sync(id).newlyColored)
        val revised = view(id).days.getValue(d("2026-12-27"))
        assertEquals(6.0, revised.value!!, 1e-9)
        assertEquals(2, revised.band)
        assertNotEquals(provisional.color, revised.color)
        assertEquals(2, revised.acquisition!!.revision)
        assertEquals(4.0, revised.superseded!!.values.mean, 1e-9)
        assertTrue(revised.marked)
        assertEquals(Monitoring.COMPLETED, view(id).calendar.monitoring)
    }

    @Test
    fun `un giorno incompleto non si colora finche non arrivano tutte le ore`() = runBlocking {
        val date = d("2026-12-27")
        val hole = LocalDays.expectedTimestamps(date, rome)[5]
        api.missingForecast = { it == hole }
        val id = create("2026-12-27", "2027-01-31")
        assertEquals(emptyList<LocalDate>(), engine.sync(id).newlyColored)
        val partial = view(id).days.getValue(date)
        assertEquals(AcquisitionStatus.INCOMPLETE, partial.acquisition!!.status)
        assertEquals(23, partial.statistics!!.values.validHours)
        assertNull(partial.color)
        repository.setMarked(id, date, true)
        assertFalse("si marcano solo i giorni colorati", view(id).days.getValue(date).marked)

        api.missingForecast = { false }
        assertEquals(listOf(date), engine.sync(id).newlyColored)
    }

    @Test
    fun `gli errori temporanei si recuperano da soli`() = runBlocking {
        val id = create("2026-12-01", "2026-12-31")
        api.failure = WeatherException("Rete assente.", transient = true)
        val failed = engine.sync(id)
        assertTrue(failed.retry)
        assertEquals("Rete assente.", view(id).calendar.lastProblem)
        assertNull(view(id).calendar.lastSyncAt)
        assertEquals(AcquisitionStatus.ERROR, view(id).days.getValue(d("2026-12-27")).acquisition!!.status)

        api.failure = null
        val recovered = engine.sync(id)
        assertFalse(recovered.retry)
        assertEquals(27, recovered.newlyColored.size)
        assertNull(view(id).calendar.lastProblem)
        assertNotNull(view(id).calendar.lastSyncAt)
    }

    @Test
    fun `cambiare aggregato ricolora senza scaricare`() = runBlocking {
        // Quattro ore molto calde: la media sale, mediana e media IQR restano basse.
        api.archiveTemperature = { if (it / 3600 % 24 in 11..14) 40.0 else 8.0 }
        val id = create("2026-12-01", "2026-12-10", ScaleDefinition.absolutePreset, Aggregate.IQR_MEAN)
        engine.sync(id)
        val calls = api.calls
        assertEquals(2, view(id).days.getValue(d("2026-12-05")).band)
        repository.setAggregate(id, Aggregate.MEAN)
        assertEquals(3, view(id).days.getValue(d("2026-12-05")).band)
        assertEquals(calls, api.calls)
    }

    @Test
    fun `una nuova scala si applica solo dopo conferma`() = runBlocking {
        val id = create("2026-12-01", "2026-12-20")
        engine.sync(id)
        val active = view(id).scale!!.scale.id
        val wider = ScaleDefinition.absolutePreset.copy(boundaries = listOf(-20.0, -10.0, 0.0, 7.0, 20.0, 25.0), colors = Palette.coldToWarm(7))
        repository.proposeScale(id, wider)
        var view = view(id)
        assertEquals(active, view.scale!!.scale.id)
        assertEquals(20, view.changesWith(view.candidate!!).size)

        repository.discardCandidate(id)
        assertNull(view(id).candidate)

        repository.proposeScale(id, wider)
        repository.acceptCandidate(id)
        view = view(id)
        assertNull(view.candidate)
        assertEquals(2, view.scale!!.scale.version)
        assertEquals(4, view.days.getValue(d("2026-12-05")).band)
    }

    @Test
    fun `la scala percentile resta congelata finche non si ricalibra`() = runBlocking {
        val percentile = ScaleDefinition.percentilePreset.copy(historyYears = 2)
        val id = create("2026-12-01", "2027-02-10", percentile)
        engine.sync(id)
        val frozen = view(id).scale!!
        clock.now = Instant.parse("2027-01-20T12:00:00Z")
        engine.sync(id)
        assertEquals(frozen, view(id).scale)

        repository.proposeScale(id, percentile)
        assertFalse(view(id).candidate!!.scale.ready)
        repository.acceptCandidate(id)
        assertEquals("una scala non calibrata non si può applicare", frozen, view(id).scale)
        val before = api.archiveCalls.size
        engine.sync(id)
        val candidate = view(id).candidate!!.scale
        assertTrue(candidate.ready)
        assertEquals(d("2026-12-31"), candidate.historyEnd)
        // Il 2025 era già salvato: si scarica soltanto il 2026.
        assertEquals(1, api.archiveCalls.drop(before).count { it.dates.days > 300 })
    }

    @Test
    fun `se la calibrazione fallisce una scala assoluta sblocca i giorni gia acquisiti`() = runBlocking {
        val id = create("2026-12-20", "2027-01-31", ScaleDefinition.percentilePreset.copy(historyYears = 1))
        val broken = api.archiveTemperature
        api.archiveTemperature = { if (it < Instant.parse("2026-01-01T00:00:00Z").epochSecond) throw WeatherException("Rifiutata.", false) else broken(it) }
        val result = engine.sync(id)
        assertEquals(emptyList<LocalDate>(), result.newlyColored)
        assertEquals("Rifiutata.", result.problem)
        assertEquals(8, view(id).days.values.count { it.acquisition!!.isColorable })

        repository.proposeScale(id, ScaleDefinition.absolutePreset)
        repository.acceptCandidate(id)
        assertEquals(8, view(id).days.values.count { it.band != null })
        repository.setMarked(id, d("2026-12-21"), true)
        assertTrue(view(id).days.getValue(d("2026-12-21")).marked)
    }

    @Test
    fun `il giorno del ritorno all'ora solare usa venticinque ore`() = runBlocking {
        val id = create("2026-10-24", "2026-10-26")
        engine.sync(id)
        val hours = view(id).days.mapValues { it.value.statistics!!.values.validHours }
        assertEquals(mapOf(d("2026-10-24") to 24, d("2026-10-25") to 25, d("2026-10-26") to 24), hours)
        assertTrue(view(id).days.values.all { it.band != null })
    }

    @Test
    fun `il monitoraggio interrotto conserva i dati e non scarica altro`() = runBlocking {
        val id = create("2026-12-01", "2027-01-31")
        engine.sync(id)
        repository.setMonitoring(id, false)
        val calls = api.calls
        clock.advanceDays(3)
        engine.sync(id)
        assertEquals(calls, api.calls)
        assertEquals(27, view(id).days.values.count { it.band != null })
        assertEquals(3, engine.sync(id, force = true).newlyColored.size)
        assertEquals(Monitoring.STOPPED, view(id).calendar.monitoring)
    }

    @Test
    fun `dove ERA5-Land non copre si usa ERA5 per dati e scala`() = runBlocking {
        api.landAvailable = false
        val id = create("2026-11-01", "2026-11-30", ScaleDefinition.percentilePreset.copy(historyYears = 2))
        assertEquals(30, engine.sync(id).newlyColored.size)
        val view = view(id)
        assertEquals(DataSource.ERA5, view.scale!!.scale.historySource)
        assertTrue(view.days.values.all { it.acquisition!!.source == DataSource.ERA5 })
    }

    @Test
    fun `due calendari della stessa localita condividono i dati`() = runBlocking {
        engine.sync(create("2026-11-01", "2026-11-30"))
        val calls = api.calls
        assertEquals(30, engine.sync(create("2026-11-01", "2026-11-30")).newlyColored.size)
        assertEquals(calls, api.calls)
    }

    @Test
    fun `la stima dei gomitoli usa lo storico e lo scarica una volta sola`() = runBlocking {
        val id = create("2026-12-01", "2027-11-30")
        engine.sync(id)
        val partial = repository.observeYarn(id).first()!!
        assertEquals(365 - 27, partial.missingDays)
        assertFalse(engine.prepareEstimate(id))
        val full = repository.observeYarn(id).first()!!
        assertEquals(0, full.missingDays)
        assertEquals((2016..2025).toList(), full.years)
        // Sempre 8 °C: tutto nella fascia 5–10. 365 righe da 1,2 m × 4,1 più una codina, più il 10%.
        assertEquals(365.0, full.bands[2].expectedDays, 1e-9)
        assertEquals(365 * 4.92 + 0.3, full.bands[2].expectedMetres, 1e-6)
        assertEquals(24, full.balls)
        val calls = api.calls
        engine.prepareEstimate(id)
        assertEquals(calls, api.calls)

        repository.setBlanket(id, view(id).blanket.copy(rowsPerDay = 2))
        assertEquals(47, repository.observeYarn(id).first()!!.balls)
    }

    @Test
    fun `minima e massima colorano due volte ogni giorno anche nella stima`() = runBlocking {
        api.archiveTemperature = { if (it / 3600 % 24 < 12) 2.0 else 12.0 }
        api.forecastTemperature = api.archiveTemperature
        val id = create("2026-12-01", "2027-01-31")
        engine.sync(id)
        repository.setBlanket(id, view(id).blanket.copy(pattern = Pattern.MIN_MAX))
        assertEquals(listOf(1, 3), view(id).rows.first().bands)
        engine.prepareEstimate(id)
        val yarn = repository.observeYarn(id).first()!!
        assertEquals(0, yarn.missingDays)
        assertEquals(listOf(62.0, 62.0), listOf(1, 3).map { yarn.bands[it].expectedDays })
        assertEquals(listOf(1, 3), yarn.sample.values.first())

        repository.proposeScale(id, ScaleDefinition.percentilePreset.copy(historyYears = 2))
        engine.sync(id)
        repository.acceptCandidate(id)
        assertEquals("rispetto al solito vale un colore solo", 1, view(id).rows.first().bands.size)
    }

    @Test
    fun `una riga a settimana arriva quando la settimana e completa`() = runBlocking {
        api.archiveTemperature = { 12.0 }
        api.forecastTemperature = { 12.0 }
        val id = create("2026-12-07", "2027-01-10")
        repository.setBlanket(id, BlanketSpec(50, 1, model = Model.HAT, cadence = Cadence.WEEK))
        engine.sync(id)
        val view = view(id)
        // Il 28 comincia la quarta settimana: tre sono complete, le altre due no.
        assertEquals(5, view.units.size)
        assertEquals(listOf(d("2026-12-13"), d("2026-12-20"), d("2026-12-27")), view.rows.map { it.date })
        assertEquals(12.0, view.rows.first().value!!, 1e-9)
        assertEquals(view.rows.first(), view.rowAt(d("2026-12-09")))
        assertNull(view.rowAt(d("2026-12-28")))

        engine.prepareEstimate(id)
        val yarn = repository.observeYarn(id).first()!!
        assertEquals(0, yarn.missingDays)
        assertEquals(5.0, yarn.bands.sumOf { it.expectedDays }, 1e-9)
    }

    @Test
    fun `lo schema proprio si ferma alle sue righe`() = runBlocking {
        val id = create("2026-12-01", "2026-12-20")
        repository.setBlanket(id, BlanketSpec(50, 2, model = Model.CUSTOM, customStitches = 90, customRows = 9))
        engine.sync(id)
        assertEquals(5, view(id).rows.size)
        assertNull(view(id).unitAt(d("2026-12-06")))
        Language.current = Language.ITALIAN
        assertEquals("Righe da 1 a 9, di 9", Texts.position(view(id), d("2026-12-01"), d("2026-12-05")))
    }

    @Test
    fun `la versione precedente del database si aggiorna senza perdere misure`() {
        val app = ApplicationProvider.getApplicationContext<BlanketApplication>()
        app.deleteDatabase(AppDatabase.NAME)
        AppDatabase.open(app).apply { openHelper.writableDatabase }.close()
        app.openOrCreateDatabase(AppDatabase.NAME, 0, null).use { old ->
            old.execSQL("DROP TABLE blanket")
            old.execSQL(
                "CREATE TABLE `blanket` (`calendarId` INTEGER NOT NULL, `widthCm` INTEGER NOT NULL, `rowsPerDay` INTEGER NOT NULL, " +
                    "`weight` TEXT NOT NULL, `technique` TEXT NOT NULL, `ballMetres` INTEGER NOT NULL, `sampleRowMetres` REAL, " +
                    "`pattern` TEXT NOT NULL DEFAULT 'ROWS', `squareCm` INTEGER NOT NULL DEFAULT 10, PRIMARY KEY(`calendarId`), " +
                    "FOREIGN KEY(`calendarId`) REFERENCES `calendar`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            old.execSQL("INSERT INTO blanket VALUES (7, 140, 2, 'DK', 'GARTER', 115, NULL, 'ZIGZAG', 10)")
            old.version = 4
        }
        val upgraded = AppDatabase.open(app)
        try {
            upgraded.openHelper.writableDatabase.query("SELECT widthCm, pattern, model, cadence, customRows FROM blanket").use {
                assertTrue(it.moveToFirst())
                assertEquals(listOf("140", "ZIGZAG", "BLANKET", "DAY", null), (0..4).map(it::getString))
            }
        } finally {
            upgraded.close()
            app.deleteDatabase(AppDatabase.NAME)
        }
    }

    @Test
    fun `cambiare le date riapre la coperta e non perde le righe fatte`() = runBlocking {
        val id = create("2026-12-01", "2026-12-10")
        engine.sync(id)
        repository.markThrough(id, d("2026-12-05"))
        assertEquals(Monitoring.COMPLETED, view(id).calendar.monitoring)

        repository.setPeriod(id, DateRange(d("2026-12-04"), d("2026-12-20")))
        assertEquals(Monitoring.ACTIVE, view(id).calendar.monitoring)
        assertEquals(d("2026-12-04"), view(id).rows.first().date)
        assertEquals(10, engine.sync(id).newlyColored.size)

        repository.setPeriod(id, DateRange(d("2026-12-01"), d("2026-12-20")))
        assertEquals(20, view(id).rows.size)
        assertEquals(5, view(id).rows.count { it.marked })
    }

    @Test
    fun `scorta e righe raggruppate`() = runBlocking {
        val id = create("2026-12-01", "2026-12-20")
        engine.sync(id)
        repository.setBlanket(id, BlanketSpec(120, 1))
        assertEquals(listOf(20), view(id).todo.map { it.dates.size })
        val color = view(id).rows.first().color!!
        repository.setStash(id, color, 1)
        val yarn = repository.observeYarn(id).first()!!
        val before = view(id).stashOf(yarn.bands[2])
        assertEquals(1, before.owned)
        assertEquals(yarn.bands[2].balls - 1, before.toBuy)
        repository.markThrough(id, d("2026-12-12"))
        val after = view(id).stashOf(yarn.bands[2])
        assertEquals(before.daysLeft - 12, after.daysLeft)
        assertTrue(after.low)
    }

    @Test
    fun `si segnano fatte tutte le righe fino a un giorno`() = runBlocking {
        val id = create("2026-12-01", "2026-12-31")
        engine.sync(id)
        assertEquals(d("2026-12-01"), view(id).nextRow!!.date)
        repository.markThrough(id, d("2026-12-10"))
        repository.markThrough(id, d("2026-12-10"))
        assertEquals(d("2026-12-11"), view(id).nextRow!!.date)
        assertEquals(10, view(id).rows.count { it.marked })
    }

    @Test
    fun `l'aggiornamento dalla versione 1 conserva i calendari`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<BlanketApplication>()
        context.deleteDatabase(AppDatabase.NAME)
        val first = AppDatabase.open(context)
        val id = CalendarRepository(first, clock).create(
            FakeWeather.PISA, DateRange(d("2026-12-01"), d("2026-12-31")), Aggregate.MEAN, ScaleDefinition.absolutePreset,
        )
        first.close()
        // La versione 1 è senza misure, tinte, scorta, ricordi ed estremi dello storico.
        context.openOrCreateDatabase(AppDatabase.NAME, 0, null).use {
            it.execSQL("DROP TABLE blanket")
            for (table in listOf("yarn_shade", "yarn_stash", "day_memory", "history_day")) it.execSQL("DROP TABLE $table")
            it.execSQL(
                "CREATE TABLE `history_day` (`locationId` INTEGER NOT NULL, `source` TEXT NOT NULL, `date` INTEGER NOT NULL, " +
                    "`mean` REAL, `median` REAL, `iqrMean` REAL, `complete` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`locationId`, `source`, `date`))",
            )
            it.version = 1
        }
        val upgraded = AppDatabase.open(context)
        val repository = CalendarRepository(upgraded, clock)
        assertEquals("Pisa", repository.observe(id).first()!!.calendar.name)
        repository.setBlanket(id, repository.observe(id).first()!!.blanket.copy(widthCm = 90))
        assertEquals(90, repository.observe(id).first()!!.blanket.widthCm)
        upgraded.close()
    }

    @Test
    fun `un periodo di anni si scarica a lotti e mai con previsioni future`() = runBlocking {
        val id = create("2023-01-01", "2027-12-31")
        val result = engine.sync(id)
        assertEquals(DateRange(d("2023-01-01"), d("2026-12-27")).days.toInt(), result.newlyColored.size)
        assertEquals(4, api.archiveCalls.size)
        assertEquals(1, api.recentCalls.size)
        val location = view(id).location
        val future = db.weather().hourly(
            location.id, DataSource.FORECAST, LocalDays.startOf(d("2026-12-28"), rome).epochSecond, Long.MAX_VALUE,
        )
        assertTrue(future.isEmpty())
    }

    @Test
    fun `se il consolidato non arriva mai il monitoraggio si conclude comunque`() = runBlocking {
        api.archiveDelayDays = 10_000
        val id = create("2026-12-26", "2026-12-27")
        engine.sync(id)
        repeat(40) {
            clock.advanceDays(1)
            engine.sync(id)
        }
        assertEquals(Monitoring.COMPLETED, view(id).calendar.monitoring)
        assertTrue(view(id).days.values.all { it.acquisition!!.status == AcquisitionStatus.PROVISIONAL && it.band != null })
    }
}
