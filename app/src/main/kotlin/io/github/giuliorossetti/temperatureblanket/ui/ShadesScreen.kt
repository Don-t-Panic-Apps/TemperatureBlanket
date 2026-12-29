package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import io.github.giuliorossetti.temperatureblanket.core.Lab
import io.github.giuliorossetti.temperatureblanket.core.Language
import io.github.giuliorossetti.temperatureblanket.core.LineMatch
import io.github.giuliorossetti.temperatureblanket.core.ShadeMatch
import io.github.giuliorossetti.temperatureblanket.core.t
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.data.YarnShadeEntity

/** Pagine di vendita. Nessun collegamento è affiliato. */
object Shops {
    /** Rivenditori verificati che spediscono in Italia, per filato. */
    private val retailers = mapOf(
        "Scheepjes Colour Crafter" to listOf(
            "Fun to Come" to "https://www.funtocome.it/colore-crafter-100-gr-scheepjes",
            "Colori di Lana" to "https://www.coloridilana.it/Scheepjes-Color-Crafter",
        ),
    )

    fun retailersOf(line: String): List<Pair<String, String>> =
        if (Language.current == Language.ITALIAN) retailers[line].orEmpty() else emptyList()

    /** Ricerca fra i negozi: copre tutti i filati senza dipendere da un rivenditore. */
    fun search(line: String, shade: String? = null): String =
        "https://www.google.com/search".toUri().buildUpon()
            .appendQueryParameter("tbm", "shop").appendQueryParameter("hl", Language.current.tag)
            .apply { if (Language.current == Language.ITALIAN) appendQueryParameter("gl", "it") }
            .appendQueryParameter("q", listOfNotNull(line, shade).joinToString(" ")).build().toString()
}

private fun closeness(difference: Double): String = when {
    difference < 4 -> t("quasi uguale", "almost identical")
    difference < 9 -> t("simile", "close")
    difference < 16 -> t("un po' diversa", "slightly different")
    else -> t("diversa", "different")
}

/** Condivide il modello con la schermata della coperta, così misure e tinte restano allineate. */
@Composable
fun ShadesScreen(container: AppContainer, calendarId: Long, onBack: () -> Unit) {
    val model = viewModel(key = "calendar-$calendarId") { CalendarViewModel(container, calendarId) }
    val current by model.view.collectAsStateWithLifecycle()
    val lines by model.lines.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    var editing by remember { mutableStateOf<YarnShadeEntity?>(null) }

    Scaffold(topBar = { BackBar(t("La lana giusta", "The right yarn"), onBack) }) { padding ->
        val view = current ?: return@Scaffold
        // Il riepilogo compare in cima: ci si va solo dopo che è stato inserito, altrimenti resta fuori vista.
        val chosen = view.shades.values.firstOrNull()?.lineName
        var shown by rememberSaveable { mutableStateOf(chosen) }
        LaunchedEffect(chosen) {
            if (chosen != null && chosen != shown) list.animateScrollToItem(0)
            shown = chosen
        }
        LazyColumn(
            Modifier.padding(padding).imePadding(),
            state = list,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (view.shades.isNotEmpty()) {
                item(key = "chosen") { ChosenYarn(view, onEdit = { editing = it }, onClear = model::clearShades) }
            }
            item(key = "search") {
                Section(if (view.shades.isEmpty()) t("Scegli un filato", "Choose a yarn") else t("Cambia filato", "Change yarn")) {
                    Muted(
                        t("Sopra i tuoi colori, sotto quelli dei gomitoli veri. I più somiglianti sono in cima.", "Your colours on top, the real yarns below. The closest matches come first."),
                    )
                    SoftField(query, { query = it }, t("Marca o nome", "Brand or name"), Modifier.fillMaxWidth())
                }
            }
            val found = lines?.filter { it.line.fullName.contains(query.trim(), ignoreCase = true) }
            when {
                found == null -> item { Muted(t("Tiro fuori le cartelle colori…", "Getting out the shade cards…")) }
                found.isEmpty() -> item { Muted(t("Non ne trovo. Prova un altro nome, o un altro filato nel Cestino.", "I can't find any. Try another name, or another yarn in the Basket.")) }
                else -> items(found, key = { it.line.fullName }) { LineRow(it, view) { model.useLine(it) } }
            }
            item(key = "credits") {
                Muted(
                    t("I colori a schermo sono approssimati: prima di comprare guarda la cartella del produttore. ", "Colours on screen are approximate: check the maker's shade card before you buy. ") +
                        t("Tinte da temperature-blanket.com, licenza CC BY 4.0. I collegamenti non sono affiliati.", "Shades from temperature-blanket.com, CC BY 4.0 licence. Links are not affiliated."),
                )
            }
        }
        editing?.let { shade ->
            ShadeDialog(shade, model, onDismiss = { editing = null }) {
                model.setShade(shade.color, it)
                editing = null
            }
        }
    }
}

@Composable
private fun LineRow(match: LineMatch, view: CalendarView, onUse: () -> Unit) {
    val line = match.line
    val chosen = view.shades.values.any { it.lineName == line.fullName }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(24.dp)).drawKnitOver()) {
            val wanted = view.scale?.definition?.colors.orEmpty()
            // Le tinte arrivano nell'ordine dei colori richiesti, che possono essere meno di quelli della scala.
            val targets = remember(match, wanted) { targetsOf(match, wanted) }
            ColorBand(targets, Modifier.weight(1f))
            ColorBand(match.shades.map { it.shade.color }, Modifier.weight(1f))
        }
        Text(line.fullName, style = MaterialTheme.typography.titleMedium)
        Muted(t("${Texts.capitalize(closeness(match.difference))}. Gomitoli da ${line.ballGrams} g, ${line.ballMetres} metri.", "${Texts.capitalize(closeness(match.difference))}. Balls of ${line.ballGrams} g, ${line.ballMetres} metres."))
        if (chosen) Muted(t("È quello che hai scelto.", "This is the one you chose.")) else SoftButton(t("Usa ${line.fullName}", "Use ${line.fullName}"), onClick = onUse)
    }
}

/** Per ogni tinta, il colore della scala da cui è stata scelta. */
private fun targetsOf(match: LineMatch, wanted: List<Int>): List<Int> {
    if (wanted.size == match.shades.size) return wanted
    return match.shades.map { shade ->
        wanted.minBy { kotlin.math.abs(Lab.of(it).differenceFrom(Lab.of(shade.shade.color)) - shade.difference) }
    }
}

@Composable
private fun ColorBand(colors: List<Int>, modifier: Modifier) = Row(modifier.fillMaxWidth()) {
    colors.forEach { Spacer(Modifier.weight(1f).fillMaxHeight().background(Color(it))) }
}

@Composable
private fun ChosenYarn(view: CalendarView, onEdit: (YarnShadeEntity) -> Unit, onClear: () -> Unit) {
    val first = view.shades.values.first()
    val colors = view.scale?.definition?.colors.orEmpty()
    Section(first.lineName) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkButton(t("Pagina del filato", "Yarn page"), first.url)
            Shops.retailersOf(first.lineName).forEach { (shop, url) -> LinkButton(shop, url) }
            LinkButton(t("Cerca nei negozi", "Search the shops"), Shops.search(first.lineName))
        }
        colors.forEach { color ->
            val shade = view.shades[color] ?: return@forEach
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                YarnBall(color, "", Modifier.size(44.dp))
                YarnBall(shade.shadeColor, "", Modifier.size(44.dp))
                Column(Modifier.weight(1f)) {
                    Text(shade.shade, style = MaterialTheme.typography.titleSmall)
                    Muted(t("Tinta ${closeness(Lab.of(color).differenceFrom(Lab.of(shade.shadeColor)))}", "${Texts.capitalize(closeness(Lab.of(color).differenceFrom(Lab.of(shade.shadeColor))))} shade"))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TextButton({ onEdit(shade) }, contentPadding = PaddingValues(0.dp)) { Text(t("Cambia", "Change")) }
                        LinkButton(t("Cerca", "Search"), Shops.search(shade.lineName, shade.shade))
                    }
                }
            }
        }
        if (colors.any { it !in view.shades }) {
            Muted(t("I colori che non vedi qui non dovrebbero servirti, oppure li hai cambiati dopo.", "You probably won't need the colours not shown here, or you changed them later."))
        }
        TextButton(onClear) { Text(t("Scelgo un'altra lana", "Pick another yarn")) }
    }
}

@Composable
private fun LinkButton(label: String, url: String) {
    val handler = LocalUriHandler.current
    TextButton(
        // Senza un browser installato non c'è nulla da aprire, ma l'app non deve chiudersi.
        { runCatching { handler.openUri(url) } }, contentPadding = PaddingValues(0.dp),
    ) { Text(label) }
}

@Composable
private fun ShadeDialog(shade: YarnShadeEntity, model: CalendarViewModel, onDismiss: () -> Unit, onChoose: (ShadeMatch) -> Unit) {
    val options by produceState(emptyList<ShadeMatch>(), shade) { value = model.alternatives(shade) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Scegli la tinta", "Choose the shade")) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(options) { option ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onChoose(option) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        YarnBall(option.shade.color, if (option.shade.name == shade.shade) "✓" else "", Modifier.size(40.dp))
                        Column {
                            Text(option.shade.name)
                            Muted(t("Tinta ${closeness(option.difference)}", "${Texts.capitalize(closeness(option.difference))} shade"))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(t("Chiudi", "Close")) } },
    )
}
