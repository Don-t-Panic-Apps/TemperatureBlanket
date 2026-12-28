package io.github.giuliorossetti.temperatureblanket

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.ColorRamp
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.LocalDays
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.ui.BlanketApp
import io.github.giuliorossetti.temperatureblanket.ui.BlanketTheme
import io.github.giuliorossetti.temperatureblanket.ui.DayDetailContent
import io.github.giuliorossetti.temperatureblanket.ui.shoppingList
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Percorre le schermate con dati simulati e ne salva l'immagine in build/screenshots. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-rIT-w411dp-h1100dp-xhdpi")
class ScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<BlanketApplication>()
    private val clock = MutableClock(Instant.parse("2026-12-28T12:00:00Z"))
    private val api = FakeWeather(clock)
    private val db = inMemoryDatabase()
    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        container = AppContainer(app, db, api, clock)
        app.container = container
        val climate: (Long) -> Double = { t ->
            val day = t / 86_400.0
            15 - 9 * cos(2 * PI * (day - 20) / 365.25) + 4 * sin(2 * PI * (day - 0.375)) +
                3.5 * sin(day / 2.9) + 2.5 * sin(day / 7.3 + 1)
        }
        api.archiveTemperature = climate
        api.forecastTemperature = { climate(it) + 0.3 }
        val hole = LocalDays.expectedTimestamps(LocalDate.of(2026, 12, 25), ZoneId.of("Europe/Rome"))[3]
        api.missingForecast = { it == hole }
    }

    @After
    fun tearDown() = db.close()

    private fun seed(definition: ScaleDefinition): Long = runBlocking {
        val id = container.repository.create(
            FakeWeather.PISA, DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 3, 31)), Aggregate.IQR_MEAN, definition,
        )
        container.engine.sync(id)
        container.repository.markSeen(id)
        for (day in listOf(3, 8, 9, 21)) container.repository.setMarked(id, LocalDate.of(2026, 12, day), true)
        id
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        assertNoTruncatedText(name)
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Nessun testo deve risultare tagliato, neppure sullo schermo stretto con caratteri grandi. */
    private fun assertNoTruncatedText(screen: String) {
        val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        val cut = nodes.fetchSemanticsNodes().mapNotNull { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val layout = layouts.firstOrNull(::isCut) ?: return@mapNotNull null
            "${layout.layoutInput.text}: spazio ${layout.size}, testo ${layout.multiParagraph.width}x${layout.multiParagraph.height}"
        }
        assertEquals("$screen: testi tagliati", emptyList<String>(), cut)
    }

    /** Si misura ogni riga: la larghezza del paragrafo è quella massima concessa, non quella occupata. */
    private fun isCut(layout: TextLayoutResult): Boolean {
        val lines = 0 until layout.lineCount
        return lines.any { layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 1 || layout.isLineEllipsized(it) } ||
            layout.multiParagraph.height > layout.size.height + 1
    }

    private fun waitForText(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun show(calendar: Long? = null) = compose.setContent {
        BlanketTheme { BlanketApp(container, calendar, onRequestHandled = {}) }
    }

    @Test
    fun `elenco e calendario`() {
        seed(ScaleDefinition.absolutePreset)
        show()
        waitForText("Pisa")
        shoot("1-elenco")
        compose.onNodeWithText("Pisa").performClick()
        waitForText("Ultime righe")
        shoot("2-coperta")
        // La riga più vecchia non ancora fatta è la prossima; segnarla fa avanzare il lavoro.
        waitForText("Giovedì 1 gennaio 2026")
        compose.onNodeWithText("Segna come fatta").performScrollTo().performClick()
        waitForText("Venerdì 2 gennaio 2026")
        compose.onNodeWithText("Calendario").performClick()
        waitForText("Dicembre 2026")
        shoot("2-calendario-assoluto")
        compose.onNodeWithContentDescription("Mese precedente").performClick()
        waitForText("Novembre 2026")
    }

    @Test
    fun `calendario percentile`() {
        seed(ScaleDefinition.percentilePreset.copy(historyYears = 5))
        show(1)
        waitForText("Ultime righe")
        compose.onNodeWithText("Calendario").performClick()
        waitForText("Dicembre 2026")
        shoot("3-calendario-percentile")
    }

    @Test
    fun `gomitoli stimati e coperta immaginata`() {
        val id = seed(ScaleDefinition.absolutePreset)
        runBlocking { container.engine.prepareEstimate(id) }
        show(id)
        waitForText("Immagina il resto")
        compose.onNodeWithText("Immagina il resto").performScrollTo().performClick()
        waitForText("I giorni mancanti hanno i colori del 2025.")
        shoot("2b-coperta-immaginata")
        compose.onNodeWithText("Gomitoli").performClick()
        waitForText("Quanto la vuoi grande?")
        waitForText("Condividi la lista")
        shoot("10-gomitoli")
        compose.onNodeWithText("Cerca le tinte").performScrollTo().performClick()
        waitForText("Scegli un filato")
        compose.onNode(hasText("Marca o nome") and hasSetTextAction()).performTextInput("mega ball")
        waitForText("Usa We Love Yarn Mega Ball")
        shoot("11-tinte")
        compose.onNodeWithText("Usa We Love Yarn Mega Ball").performClick()
        waitForText("Confronta i negozi")
        shoot("12-tinte-scelte")
        compose.onNodeWithText("Confronta i negozi").assertIsDisplayed()
        runBlocking {
            val view = container.repository.observe(id).first()!!
            assertEquals(1200, view.blanket.ballMetres)
            assertEquals(view.shades.size, view.shades.values.map { it.shade }.toSet().size)
            val list = shoppingList(view, container.repository.observeYarn(id).first()!!)
            assertTrue(list, list.contains("We Love Yarn Mega Ball: https://") && list.contains(view.shades.values.first().shade))
        }
        compose.onNodeWithContentDescription("Indietro").performClick()
        waitForText("Vedi tinte e negozi")
        compose.onNodeWithText("Matrimoniale").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            runBlocking { container.repository.observe(id).first()!!.blanket.widthCm == 220 }
        }
        compose.onNodeWithText("Condividi la lista").performScrollTo().assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "it-rIT-w360dp-h1400dp-xhdpi", fontScale = 1.3f)
    fun `schermo stretto e caratteri grandi`() {
        seed(ScaleDefinition.percentilePreset.copy(historyYears = 5))
        show(1)
        waitForText("Ultime righe")
        compose.onNodeWithText("Calendario").performClick()
        waitForText("Dicembre 2026")
        shoot("9-stretto")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `calendario scuro`() {
        seed(ScaleDefinition.absolutePreset)
        show(1)
        waitForText("Ultime righe")
        compose.onNodeWithText("Calendario").performClick()
        waitForText("Dicembre 2026")
        shoot("4-calendario-scuro")
    }

    @Test
    fun `dettaglio del giorno`() {
        val id = seed(ScaleDefinition.percentilePreset.copy(historyYears = 5))
        val view = runBlocking { container.repository.observe(id).first()!! }
        compose.setContent {
            BlanketTheme {
                androidx.compose.material3.Surface { DayDetailContent(view, LocalDate.of(2026, 12, 21), clock.now, {}, {}) }
            }
        }
        shoot("5-dettaglio")
    }

    @Test
    fun `creazione di un calendario`() {
        show()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Nuova coperta")).fetchSemanticsNodes().isNotEmpty() }
        shoot("0-vuoto")
        compose.onNodeWithText("Nuova coperta").performClick()
        compose.onNode(hasText("Città") and hasSetTextAction()).performTextInput("Pisa")
        compose.onNodeWithText("Cerca").performClick()
        waitForText("Toscana, Italia")
        compose.onNodeWithText("Toscana, Italia").performClick()
        waitForText("Cambia località")
        compose.onNodeWithText("Media IQR").performScrollTo().performClick()
        compose.onNodeWithText("Percentili locali").performScrollTo().performClick()
        shoot("6-creazione")
        // Le fasce si scelgono già qui: si parte da sette percentili e se ne aggiunge una.
        compose.onNodeWithText("Viridis").performScrollTo().performClick()
        compose.onNodeWithText("Aggiungi fascia più calda").performScrollTo().performClick()
        waitForText("8 fasce")
        compose.onNodeWithContentDescription("Azioni per la fascia 1").performScrollTo().performClick()
        compose.onNodeWithText("Togli fascia").performClick()
        waitForText("7 fasce")
        shoot("6b-creazione-fasce")
        compose.onNodeWithText("Avvia la coperta").performScrollTo().assertIsEnabled()
    }

    @Test
    fun `scala proposta e anteprima`() {
        val id = seed(ScaleDefinition.absolutePreset)
        show(id)
        waitForText("Ultime righe")
        compose.onNodeWithContentDescription("Altre azioni").performClick()
        compose.onNodeWithText("Modifica scala").performClick()
        waitForText("9 fasce")
        shoot("7-editor")
        val wider = ScaleDefinition.absolutePreset.copy(boundaries = listOf(0.0, 4.0, 8.0, 12.0, 18.0, 24.0), colors = ColorRamp.RAINBOW.colors(7))
        runBlocking { container.repository.proposeScale(id, wider) }
        waitForText("Applica la scala")
        shoot("8-anteprima")
        compose.onNodeWithText("Applica la scala").performClick()
        waitForText("Ultime righe")
    }
}
