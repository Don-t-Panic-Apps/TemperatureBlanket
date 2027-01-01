package io.github.giuliorossetti.temperatureblanket

import android.Manifest
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.BlanketSizes
import io.github.giuliorossetti.temperatureblanket.core.BlanketSpec
import io.github.giuliorossetti.temperatureblanket.core.ColorRamp
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.Language
import io.github.giuliorossetti.temperatureblanket.core.LocalDays
import io.github.giuliorossetti.temperatureblanket.core.Model
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.core.t
import io.github.giuliorossetti.temperatureblanket.ui.BlanketApp
import io.github.giuliorossetti.temperatureblanket.ui.BlanketTheme
import io.github.giuliorossetti.temperatureblanket.ui.DayDetailContent
import io.github.giuliorossetti.temperatureblanket.ui.Exporter
import io.github.giuliorossetti.temperatureblanket.ui.NewCalendarViewModel
import io.github.giuliorossetti.temperatureblanket.ui.Opening
import io.github.giuliorossetti.temperatureblanket.ui.Texts
import io.github.giuliorossetti.temperatureblanket.ui.shoppingList
import io.github.giuliorossetti.temperatureblanket.widget.BlanketWidget
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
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
        File("build/screenshots").mkdirs()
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
        // Il Play Store vuole immagini senza trasparenza.
        val opaque = bitmap.copy(Bitmap.Config.ARGB_8888, true).apply { setHasAlpha(false) }
        file.outputStream().use { opaque.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
        waitForText("Gli ultimi giorni")
        shoot("2-coperta")
        // La riga più vecchia non ancora fatta è la prossima; segnarla fa avanzare il lavoro.
        waitForText("Giovedì 1 gennaio 2026")
        compose.onNodeWithText("Riga fatta!").performScrollTo().performClick()
        waitForText("Venerdì 2 gennaio 2026")
        compose.onNodeWithText("Diario").performClick()
        waitForText("Dicembre 2026")
        shoot("2-calendario-assoluto")
        compose.onNodeWithContentDescription("Mese precedente").performClick()
        waitForText("Novembre 2026")
    }

    @Test
    fun `calendario percentile`() {
        seed(ScaleDefinition.percentilePreset.copy(historyYears = 5))
        show(1)
        waitForText("Gli ultimi giorni")
        compose.onNodeWithText("Diario").performClick()
        waitForText("Dicembre 2026")
        shoot("3-calendario-percentile")
    }

    @Test
    fun `gomitoli stimati e coperta immaginata`() {
        val id = seed(ScaleDefinition.absolutePreset)
        runBlocking { container.engine.prepareEstimate(id) }
        show(id)
        waitForText("Immagina come sarà")
        compose.onNodeWithText("Immagina come sarà").performScrollTo().performClick()
        waitForText("Il resto ha i colori del 2025, tanto per sognare un po'.")
        shoot("2b-coperta-immaginata")
        compose.onNodeWithText("Cestino").performClick()
        waitForText("Quanto grande?")
        waitForText("Condividi la lista della spesa")
        shoot("10-gomitoli")
        compose.onNodeWithText("Cerca la lana").performScrollTo().performClick()
        waitForText("Scegli un filato")
        compose.onNode(hasText("Marca o nome") and hasSetTextAction()).performTextInput("mega ball")
        waitForText("Usa We Love Yarn Mega Ball")
        shoot("11-tinte")
        compose.onNodeWithText("Usa We Love Yarn Mega Ball").performClick()
        waitForText("Cerca nei negozi")
        shoot("12-tinte-scelte")
        compose.onNodeWithText("Cerca nei negozi").assertIsDisplayed()
        runBlocking {
            val view = container.repository.observe(id).first()!!
            assertEquals(1200, view.blanket.ballMetres)
            assertEquals(view.shades.size, view.shades.values.map { it.shade }.toSet().size)
            val list = shoppingList(view, container.repository.observeYarn(id).first()!!)
            assertTrue(list, list.contains("We Love Yarn Mega Ball: https://") && list.contains(view.shades.values.first().shade))
        }
        compose.onNodeWithContentDescription("Indietro").performClick()
        waitForText("Tinte e negozi")
        // Prima in verticale: la scheda sta in una fila che scorre di lato.
        compose.onNodeWithText("Scelgo io le misure").performScrollTo()
        compose.onNodeWithText("Letto singolo").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            runBlocking { container.repository.observe(id).first()!!.blanket.widthCm == 150 }
        }
        compose.onNodeWithText("Condividi la lista della spesa").performScrollTo().assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "it-rIT-w360dp-h1400dp-xhdpi", fontScale = 1.3f)
    fun `schermo stretto e caratteri grandi`() {
        seed(ScaleDefinition.percentilePreset.copy(historyYears = 5))
        show(1)
        waitForText("Gli ultimi giorni")
        compose.onNodeWithText("Diario").performClick()
        waitForText("Dicembre 2026")
        shoot("9-stretto")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `calendario scuro`() {
        seed(ScaleDefinition.absolutePreset)
        show(1)
        waitForText("Gli ultimi giorni")
        compose.onNodeWithText("Diario").performClick()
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
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Nuovo lavoro")).fetchSemanticsNodes().isNotEmpty() }
        shoot("0-vuoto")
        compose.onNodeWithText("Nuovo lavoro").performClick()
        compose.onNode(hasText("Città") and hasSetTextAction()).performTextInput("Pisa")
        compose.onNodeWithText("Cerca").performClick()
        waitForText("Toscana, Italia")
        compose.onNodeWithText("Toscana, Italia").performClick()
        waitForText("Cambia posto")
        shoot("6-luogo")
        compose.onNodeWithText("Avanti").performClick()
        compose.onNodeWithText("L'anno che verrà, il 2027").performClick()
        shoot("6b-periodo")
        compose.onNodeWithText("Avanti").performClick()
        compose.onNodeWithText("Cappellino").performScrollTo().performClick()
        waitForText("Un giro a settimana, circa 88 punti per giro.")
        shoot("6e-modello")
        compose.onNodeWithText("Avanti").performClick()
        compose.onNodeWithText("Rispetto al solito").performScrollTo().performClick()
        compose.onNodeWithText("Bosco e lago").performScrollTo().performClick()
        shoot("6c-colori")
        // I colori si regolano già qui: se ne aggiunge uno e se ne toglie un altro.
        compose.onNodeWithText("Regola i colori uno per uno").performScrollTo().performClick()
        waitForText("7 colori")
        compose.onNodeWithText("Aggiungi un colore più caldo").performScrollTo().performClick()
        waitForText("8 colori")
        compose.onNodeWithContentDescription("Altro su mora").performScrollTo().performClick()
        compose.onNodeWithText("Togli").performClick()
        waitForText("7 colori")
        shoot("6d-regolazioni")
        compose.onNodeWithText("Come riassumo una giornata").performScrollTo().performClick()
        compose.onNodeWithText("Media IQR").performScrollTo().performClick()
        compose.onNodeWithText("Cominciamo").assertIsEnabled()
        // Tornare indietro conserva le scelte.
        compose.onNodeWithContentDescription("Indietro").performClick()
        waitForText("Un giro a settimana, circa 88 punti per giro.")
    }

    @Test
    fun `al lavoro con i ferri in mano`() {
        val id = seed(ScaleDefinition.absolutePreset)
        show(id)
        waitForText("Mi metto a lavorare")
        compose.onNodeWithText("Mi metto a lavorare").performScrollTo().performClick()
        waitForText("Al lavoro")
        // Si comincia: quanti punti avviare e a che punto si è.
        waitForText("Si comincia! Avvia 216 punti.")
        shoot("13-lavoro")
        fun done() = runBlocking { container.repository.observe(id).first()!! }.rows.count { it.marked }
        val before = done()
        compose.onNode(hasText("Fatto!") or hasText("Un giorno fatto!")).performClick()
        waitForText("Ops, torna indietro")
        compose.waitUntil(10_000) { done() == before + 1 }
        compose.onNodeWithText("Ops, torna indietro").performScrollTo().performClick()
        compose.waitUntil(10_000) { done() == before }
    }

    @Test
    fun `ogni disegno si vede e si puo scegliere`() {
        val id = seed(ScaleDefinition.absolutePreset)
        show(id)
        for (pattern in Pattern.entries.reversed()) {
            compose.onNodeWithText("Cestino").performClick()
            waitForText("Che disegno ti piace?")
            // Prima in verticale: lo scorrimento successivo muove solo la fila dei disegni.
            compose.onNodeWithText("Quanto grande?").performScrollTo()
            compose.onNodeWithText(pattern.label).performScrollTo().performClick()
            compose.waitUntil(10_000) { runBlocking { container.repository.observe(id).first()!!.blanket.pattern } == pattern }
            compose.onNodeWithText("Lavoro").performClick()
            waitForText("Gli ultimi giorni")
            shoot("14-${pattern.name.lowercase()}")
        }
    }

    @Test
    fun `ogni modello si sceglie e si lavora`() {
        val id = seed(ScaleDefinition.absolutePreset)
        fun blanket() = runBlocking { container.repository.observe(id).first()!! }.blanket
        show(id)
        for (model in listOf(Model.CUSTOM, Model.HAT, Model.SCARF)) {
            compose.onNodeWithText("Cestino").performClick()
            waitForText("Che cosa fai?")
            compose.onNodeWithText("Che disegno ti piace?").performScrollTo()
            compose.onNodeWithText(model.label).performScrollTo().performClick()
            compose.waitUntil(10_000) { blanket().model == model }
            shoot("20-${model.name.lowercase()}-misure")
            compose.onNodeWithText("Lavoro").performClick()
            waitForText("Gli ultimi giorni")
            shoot("20-${model.name.lowercase()}")
        }
        compose.onNodeWithText("Mi metto a lavorare").performScrollTo().performClick()
        waitForText("Si comincia! Avvia ${blanket().stitches} punti.")
        shoot("21-lavoro-sciarpa")
    }

    @Test
    @Config(qualifiers = "it-rIT-w360dp-h1400dp-xhdpi", fontScale = 1.3f)
    fun `campione e misure libere sullo schermo stretto`() {
        val id = seed(ScaleDefinition.absolutePreset)
        fun blanket() = runBlocking { container.repository.observe(id).first()!! }.blanket
        show(id)
        waitForText("Cestino")
        compose.onNodeWithText("Cestino").performClick()
        waitForText("Scelgo io le misure")
        compose.onNodeWithText("Scelgo io le misure").performScrollTo().performClick()
        compose.onNode(hasText("Lunghezza che vorresti") and hasSetTextAction()).performScrollTo().performTextInput("380")
        compose.waitUntil(10_000) { blanket().rowsPerDay == 2 }
        shoot("22-misure-libere")
        compose.onNodeWithText("Filato, punto e campione").performScrollTo().performClick()
        compose.onNode(hasText("Punti in 10 cm") and hasSetTextAction()).performScrollTo().performTextInput("20")
        compose.waitUntil(10_000) { blanket().swatchStitches == 20.0 }
        assertEquals(blanket().widthCm * 2, blanket().stitches)
        shoot("23-campione")
    }

    @Test
    fun `scorta e ricordi`() {
        val id = seed(ScaleDefinition.absolutePreset)
        runBlocking {
            container.engine.prepareEstimate(id)
            container.repository.setMemory(id, LocalDate.of(2026, 12, 8), "Prima neve sulla torre", null)
        }
        show(id)
        waitForText("Diario")
        compose.onNodeWithText("Diario").performClick()
        waitForText("Prima neve sulla torre")
        shoot("15-ricordi")
        compose.onNodeWithText("Cestino").performClick()
        waitForText("Che disegno ti piace?")
        compose.onNodeWithContentDescription("Aggiungi: gomitoli di burro").performScrollTo().performClick()
        waitForText("Con + e − segna i gomitoli che hai comprato per questo lavoro, anche quelli già finiti.")
        compose.waitUntil(10_000) { runBlocking { container.repository.observe(id).first()!!.stash.values.sum() } == 1 }
        shoot("16-scorta")
    }

    @Test
    fun `impostazioni e promemoria`() {
        show()
        compose.onNodeWithContentDescription("Impostazioni").performClick()
        waitForText("Metti al sicuro il lavoro")
        compose.onNodeWithText("Ogni settimana").performClick()
        waitForText("Alle 21:00")
        shoot("17-impostazioni")
        assertTrue(container.reminders.current.enabled)
        compose.onNodeWithText("Mai").performClick()
        compose.waitForIdle()
        assertTrue(!container.reminders.current.enabled)
    }

    @Test
    fun `il sipario all'apertura si alza da solo`() {
        var ended = 0
        compose.mainClock.autoAdvance = false
        compose.setContent { BlanketTheme { Opening { ended++ } } }
        var last = 0L
        for (moment in listOf(400L, 800L, 1350L, 1700L, 2200L)) {
            compose.mainClock.advanceTimeBy(moment - last)
            last = moment
            shoot("40-apertura-$moment")
        }
        assertEquals(0, ended)
        compose.mainClock.advanceTimeBy(400)
        assertEquals(1, ended)
    }

    @Test
    fun `un tocco salta l'apertura`() {
        var ended = 0
        compose.mainClock.autoAdvance = false
        compose.setContent { BlanketTheme { Opening { ended++ } } }
        compose.mainClock.advanceTimeBy(300)
        compose.onRoot().performTouchInput { click() }
        compose.mainClock.advanceTimeBy(600)
        assertEquals(1, ended)
    }

    @Test
    fun `si cambia lingua dalle impostazioni`() {
        var changed = 0
        compose.setContent { BlanketTheme { BlanketApp(container, null, onRequestHandled = {}, onLanguageChanged = { changed++ }) } }
        compose.onNodeWithContentDescription("Impostazioni").performClick()
        compose.onNodeWithText("English").performScrollTo().performClick()
        compose.waitUntil(10_000) { changed == 1 }
        assertEquals(Language.ENGLISH, Language.current)
        assertEquals(Language.ENGLISH, AppLanguage.chosen(app))
        // La schermata rinasce nella lingua scelta, anche per i componenti di sistema.
        val activity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertEquals("en", activity.resources.configuration.locales[0].language)
        AppLanguage.choose(app, null)
        assertEquals(Language.ITALIAN, Language.current)
        AppLanguage.apply(app, Configuration().apply { setLocale(Locale.FRENCH) })
        assertEquals(Language.ENGLISH, Language.current)
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h1400dp-xhdpi", fontScale = 1.3f)
    fun `inglese sullo schermo stretto`() {
        val id = seed(ScaleDefinition.absolutePreset)
        runBlocking { container.engine.prepareEstimate(id) }
        show(id)
        waitForText("The last few days")
        shoot("30-en-project")
        compose.onNodeWithText("Diary").performClick()
        waitForText("December 2026")
        shoot("31-en-diary")
        compose.onNodeWithText("Basket").performClick()
        waitForText("Share the shopping list")
        shoot("32-en-basket")
        compose.onNodeWithText("Which design do you like?").performScrollTo()
        compose.onNodeWithText("Hat").performScrollTo().performClick()
        compose.waitUntil(10_000) { runBlocking { container.repository.observe(id).first()!!.blanket.model } == Model.HAT }
        waitForText("Yarn, stitch and swatch")
        compose.onNodeWithText("Yarn, stitch and swatch").performScrollTo().performClick()
        shoot("33-en-basket-open")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Settings").performClick()
        waitForText("Which language shall we speak?")
        shoot("34-en-settings")
    }

    @Test
    @Config(qualifiers = "it-rIT-w432dp-h768dp-400dpi")
    fun `schermate italiane per il sito`() = siteScreens("it")

    @Test
    @Config(qualifiers = "en-rGB-w432dp-h768dp-400dpi")
    fun `schermate inglesi per il sito`() = siteScreens("en")

    @Test
    @Config(qualifiers = "it-rIT-w612dp-h1088dp-xhdpi")
    fun `schermate italiane per tablet da 7 pollici`() = siteScreens("it", "tablet7")

    @Test
    @Config(qualifiers = "en-rGB-w612dp-h1088dp-xhdpi")
    fun `schermate inglesi per tablet da 7 pollici`() = siteScreens("en", "tablet7")

    @Test
    @Config(qualifiers = "it-rIT-w810dp-h1440dp-xhdpi")
    fun `schermate italiane per tablet da 10 pollici`() = siteScreens("it", "tablet10")

    @Test
    @Config(qualifiers = "en-rGB-w810dp-h1440dp-xhdpi")
    fun `schermate inglesi per tablet da 10 pollici`() = siteScreens("en", "tablet10")

    /** Le immagini del sito e del Play Store: vengono dall'app vera, così non invecchiano. */
    private fun siteScreens(language: String, folder: String = "sito") {
        assertEquals(language, Language.current.tag)
        val year = DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
        val name = t("Il nostro 2026", "Our 2026")
        val id = runBlocking {
            val repository = container.repository
            val id = repository.create(FakeWeather.PISA, year, Aggregate.MEAN, ScaleDefinition.absolutePreset, name)
            val hat = repository.create(
                FakeWeather.PISA, year, Aggregate.MEAN, ScaleDefinition.absolutePreset, t("Berretto di Nina", "Nina's hat"),
                BlanketSizes.default(365, Model.HAT),
            )
            for (project in listOf(id, hat)) {
                container.engine.sync(project)
                repository.markSeen(project)
            }
            repository.markThrough(id, LocalDate.of(2026, 12, 23))
            repository.markThrough(hat, LocalDate.of(2026, 11, 20))
            repository.setMemory(id, LocalDate.of(2026, 12, 8), t("Prima neve sulla torre", "First snow on the tower"), null)
            container.engine.prepareEstimate(id)
            id
        }
        fun save(screen: String) = shoot("$folder/$language/$screen")
        fun back() = compose.onNodeWithContentDescription(t("Indietro", "Back")).performClick()
        show()
        waitForText(name)
        save("casa")
        compose.onNodeWithText(t("Nuovo lavoro", "New project")).performClick()
        compose.onNode(hasText(t("Città", "Town")) and hasSetTextAction()).performTextInput("Pisa")
        compose.onNodeWithText(t("Cerca", "Search")).performClick()
        waitForText("Toscana, Italia")
        compose.onNodeWithText("Toscana, Italia").performClick()
        repeat(2) { compose.onNodeWithText(t("Avanti", "Next")).performClick() }
        waitForText(t("Che cosa ne facciamo?", "What shall we make?"))
        save("modelli")
        repeat(3) { back() }
        waitForText(name)
        compose.onNodeWithText(name).performClick()
        waitForText(t("Gli ultimi giorni", "The last few days"))
        save("coperta")
        compose.onNodeWithText(t("Mi metto a lavorare", "Let's get stitching")).performScrollTo().performClick()
        waitForText(t("Al lavoro", "Stitching time"))
        save("lavoro")
        back()
        compose.onNodeWithText(t("Diario", "Diary")).performClick()
        waitForText(t("Dicembre 2026", "December 2026"))
        save("diario")
        compose.onNodeWithText(t("Cestino", "Basket")).performClick()
        waitForText(t("Condividi la lista della spesa", "Share the shopping list"))
        save("cestino")
        compose.onNodeWithText(t("Cerca la lana", "Find the yarn")).performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(t("Usa ", "Use "), substring = true)).fetchSemanticsNodes().isNotEmpty() }
        save("lana")
        assertTrue(runBlocking { container.repository.observe(id).first()!! }.rows.size > 350)
    }

    @Test
    fun `la posizione del telefono si arrotonda prima di partire`() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val manager = app.getSystemService(LocationManager::class.java)
        shadowOf(manager).setLocationEnabled(true)
        shadowOf(manager).simulateLocation(
            Location(LocationManager.GPS_PROVIDER).apply {
                latitude = 43.71234
                longitude = 10.40567
                accuracy = 5f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        val model = NewCalendarViewModel(container)
        model.useDevice()
        compose.waitUntil(10_000) { model.place != null }
        assertEquals(43.71, model.place!!.latitude, 1e-9)
        assertEquals(10.41, model.place!!.longitude, 1e-9)
    }

    @Test
    fun `date nuove dal menu`() {
        val id = seed(ScaleDefinition.absolutePreset)
        show(id)
        waitForText("Gli ultimi giorni")
        compose.onNodeWithContentDescription("Altre azioni").performClick()
        compose.onNodeWithText("Cambia le date").performClick()
        waitForText("Dal 1 gen 2026")
        compose.onNodeWithText("Cambia").performClick()
        waitForText("Gli ultimi giorni")
    }

    @Test
    fun `immagine schema e widget`() {
        val id = seed(ScaleDefinition.absolutePreset)
        runBlocking {
            for (pattern in Pattern.entries) {
                container.repository.setBlanket(id, BlanketSpec(120, 1, pattern = pattern))
                val view = container.repository.observe(id).first()!!
                val image = container.exporter.image(view)
                image.copyTo(File("build/screenshots/18-immagine-${pattern.name.lowercase()}.png"), overwrite = true)
                val bitmap = BitmapFactory.decodeFile(image.path)
                assertEquals(1080, bitmap.width)
                assertTrue((0 until 1080 step 20).map { bitmap.getPixel(it, 700) }.toSet().size > 2)
            }
            for (model in Model.entries) {
                container.repository.setBlanket(id, BlanketSizes.default(455, model))
                container.exporter.image(container.repository.observe(id).first()!!)
                    .copyTo(File("build/screenshots/18-immagine-${model.name.lowercase()}.png"), overwrite = true)
            }
            container.repository.setBlanket(id, BlanketSpec(120, 1))
            val view = container.repository.observe(id).first()!!
            // Robolectric non crea PDF: si controlla l'impaginazione su immagini della stessa misura.
            val pages = mutableListOf<Bitmap>()
            var open = 0
            container.exporter.layout(
                view, container.repository.observeYarn(id).first(),
                { number ->
                    assertEquals(pages.size + 1, number)
                    open++
                    val page = Bitmap.createBitmap(Exporter.A4_WIDTH, Exporter.A4_HEIGHT, Bitmap.Config.ARGB_8888)
                    pages += page
                    Canvas(page).apply { drawColor(android.graphics.Color.WHITE) }
                },
                { open-- },
            )
            assertEquals(0, open)
            assertTrue("${pages.size} pagine", pages.size in 2..20)
            pages.take(2).forEachIndexed { i, page ->
                File("build/screenshots/19-schema-${i + 1}.png").outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }

            val widget = BlanketWidget.render(app, container.repository).apply(app, FrameLayout(app))
            assertEquals("Giovedì 1 gennaio 2026", Texts.longDate(view.nextRow!!.date))
            assertTrue(widget.findViewById<TextView>(R.id.widget_text).text.contains("gio 1 gen"))
        }
    }

    @Test
    fun `scala proposta e anteprima`() {
        val id = seed(ScaleDefinition.absolutePreset)
        show(id)
        waitForText("Gli ultimi giorni")
        compose.onNodeWithContentDescription("Altre azioni").performClick()
        compose.onNodeWithText("Cambia i colori").performClick()
        waitForText("9 colori")
        shoot("7-editor")
        val wider = ScaleDefinition.absolutePreset.copy(boundaries = listOf(0.0, 4.0, 8.0, 12.0, 18.0, 24.0), colors = ColorRamp.RAINBOW.colors(7))
        runBlocking { container.repository.proposeScale(id, wider) }
        waitForText("Mi piace, usa questi")
        shoot("8-anteprima")
        compose.onNodeWithText("Mi piace, usa questi").performClick()
        waitForText("Gli ultimi giorni")
    }
}
