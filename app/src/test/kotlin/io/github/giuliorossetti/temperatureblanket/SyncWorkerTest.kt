package io.github.giuliorossetti.temperatureblanket

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker.Result
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.giuliorossetti.temperatureblanket.api.WeatherException
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.Language
import io.github.giuliorossetti.temperatureblanket.core.Reminder
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.sync.ReminderWorker
import io.github.giuliorossetti.temperatureblanket.sync.SyncWorker
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class SyncWorkerTest {
    private val app = ApplicationProvider.getApplicationContext<BlanketApplication>()
    private val clock = MutableClock(Instant.parse("2026-12-28T12:00:00Z"))
    private val api = FakeWeather(clock)
    private val db = inMemoryDatabase()
    private val manager = app.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Language.current = Language.ITALIAN
        app.container = AppContainer(app, db, api, clock)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun create() = app.container.repository.create(
        FakeWeather.PISA, DateRange(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 31)),
        Aggregate.MEAN, ScaleDefinition.absolutePreset,
    )

    private suspend fun work() = TestListenableWorkerBuilder<SyncWorker>(app).build().doWork()

    private fun takeTexts() = shadowOf(manager).allNotifications
        .map { it.extras.getCharSequence(Notification.EXTRA_TEXT).toString() }.also { manager.cancelAll() }

    @Test
    fun `una notifica riepilogativa al primo carico poi una sola per giorno`() = runBlocking {
        create()
        assertEquals(Result.success(), work())
        assertTrue(takeTexts().single().startsWith("27 colori nuovi"))

        work()
        assertEquals(emptyList<String>(), takeTexts())

        clock.advanceDays(1)
        work()
        assertEquals("Lunedì 28 dicembre 2026, 8 gradi: tocca a carta da zucchero.", takeTexts().single())

        // Arriva il consolidato del 28: colore eventualmente rivisto, nessuna seconda notifica per quel giorno.
        clock.advanceDays(1)
        work()
        assertTrue(takeTexts().single().startsWith("Martedì 29 dicembre 2026"))
    }

    @Test
    fun `senza permesso l'app aggiorna comunque e segnala al suo interno`() = runBlocking {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val id = create()
        assertEquals(Result.success(), work())
        assertEquals(emptyList<String>(), takeTexts())
        assertEquals(27, app.container.repository.observe(id).first()!!.unseen.size)
        app.container.repository.markSeen(id)
        assertEquals(0, app.container.repository.observe(id).first()!!.unseen.size)
    }

    @Test
    fun `gli errori temporanei chiedono un nuovo tentativo e quelli permanenti no`() = runBlocking {
        create()
        api.failure = WeatherException("Servizio non disponibile.", transient = true)
        assertEquals(Result.retry(), work())
        api.failure = WeatherException("Richiesta rifiutata.", transient = false)
        assertEquals(Result.success(), work())
    }

    @Test
    fun `il promemoria invita solo se c'e qualcosa da fare`() = runBlocking {
        suspend fun remind() = TestListenableWorkerBuilder<ReminderWorker>(app).build().doWork()
        val id = create()
        work()
        takeTexts()
        remind()
        assertEquals("spento non disturba", emptyList<String>(), takeTexts())

        app.container.reminders.current = Reminder(true, LocalTime.of(21, 0), null)
        remind()
        assertEquals("Quando hai voglia ci sono 162 righe di carta da zucchero.", takeTexts().single())

        app.container.repository.markThrough(id, LocalDate.of(2026, 12, 27))
        remind()
        assertEquals("in pari non disturba", emptyList<String>(), takeTexts())
    }

    @Test
    fun `la notifica parla la lingua scelta`() = runBlocking {
        create()
        work()
        takeTexts()
        Language.current = Language.ENGLISH
        clock.advanceDays(1)
        work()
        assertEquals("Monday 28 December 2026, 8 degrees: it's time for dusty blue.", takeTexts().single())
    }
}
