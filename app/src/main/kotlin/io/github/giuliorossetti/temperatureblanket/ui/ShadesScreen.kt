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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import io.github.giuliorossetti.temperatureblanket.core.LineMatch
import io.github.giuliorossetti.temperatureblanket.core.ShadeMatch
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

    fun retailersOf(line: String): List<Pair<String, String>> = retailers[line].orEmpty()

    /** Ricerca fra i negozi: copre tutti i filati senza dipendere da un rivenditore. */
    fun search(line: String, shade: String? = null): String =
        "https://www.google.com/search".toUri().buildUpon()
            .appendQueryParameter("tbm", "shop").appendQueryParameter("hl", "it").appendQueryParameter("gl", "it")
            .appendQueryParameter("q", listOfNotNull(line, shade).joinToString(" ")).build().toString()
}

private fun closeness(difference: Double): String = when {
    difference < 4 -> "quasi uguale"
    difference < 9 -> "simile"
    difference < 16 -> "un po' diversa"
    else -> "diversa"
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

    Scaffold(topBar = { BackBar("Tinte in commercio", onBack) }) { padding ->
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
                Section(if (view.shades.isEmpty()) "Scegli un filato" else "Cambia filato") {
                    Muted(
                        "Filati di spessore ${view.blanket.weight.label.lowercase()}, dal più vicino ai tuoi colori. " +
                            "In alto i colori della coperta, in basso le tinte vere.",
                    )
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Marca o nome") }, singleLine = true,
                    )
                }
            }
            val found = lines?.filter { it.line.fullName.contains(query.trim(), ignoreCase = true) }
            when {
                found == null -> item { Muted("Confronto le cartelle colori.") }
                found.isEmpty() -> item { Muted("Nessun filato di questo spessore. Prova un altro nome, o un altro spessore in Gomitoli.") }
                else -> items(found, key = { it.line.fullName }) { LineRow(it, view) { model.useLine(it) } }
            }
            item(key = "credits") {
                Muted(
                    "I colori a schermo sono approssimati: prima di comprare guarda la cartella del produttore. " +
                        "Tinte da temperature-blanket.com, licenza CC BY 4.0. I collegamenti non sono affiliati.",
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
        Column(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(10.dp)).drawKnitOver()) {
            val wanted = view.scale?.definition?.colors.orEmpty()
            // Le tinte arrivano nell'ordine dei colori richiesti, che possono essere meno di quelli della scala.
            val targets = remember(match, wanted) { targetsOf(match, wanted) }
            ColorBand(targets, Modifier.weight(1f))
            ColorBand(match.shades.map { it.shade.color }, Modifier.weight(1f))
        }
        Text(line.fullName, style = MaterialTheme.typography.titleMedium)
        Muted("Nel complesso ${closeness(match.difference)}. ${line.ballMetres} m ogni ${line.ballGrams} g, ${line.shades.size} tinte.")
        if (chosen) Muted("È il filato che hai scelto.") else OutlinedButton(onUse) { Text("Usa ${line.fullName}") }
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
            LinkButton("Pagina del filato", first.url)
            Shops.retailersOf(first.lineName).forEach { (shop, url) -> LinkButton(shop, url) }
            LinkButton("Confronta i negozi", Shops.search(first.lineName))
        }
        colors.forEachIndexed { index, color ->
            val shade = view.shades[color] ?: return@forEachIndexed
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                YarnBall(color, "${index + 1}", Modifier.size(44.dp))
                YarnBall(shade.shadeColor, "", Modifier.size(44.dp))
                Column(Modifier.weight(1f)) {
                    Text(shade.shade, style = MaterialTheme.typography.titleSmall)
                    Muted("Tinta ${closeness(Lab.of(color).differenceFrom(Lab.of(shade.shadeColor)))}")
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TextButton({ onEdit(shade) }, contentPadding = PaddingValues(0.dp)) { Text("Cambia") }
                        LinkButton("Cerca", Shops.search(shade.lineName, shade.shade))
                    }
                }
            }
        }
        if (colors.any { it !in view.shades }) {
            Muted("I colori che non compaiono qui non servono, secondo la stima, oppure sono stati cambiati dopo la scelta.")
        }
        TextButton(onClear) { Text("Togli il filato") }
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
        title = { Text("Scegli la tinta") },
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
                            Muted("Tinta ${closeness(option.difference)}")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Chiudi") } },
    )
}
