package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import io.github.giuliorossetti.temperatureblanket.R
import io.github.giuliorossetti.temperatureblanket.data.CalendarRepository
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(repository: CalendarRepository) : ViewModel() {
    /** Null finché il database non ha risposto. */
    val calendars: StateFlow<List<CalendarView>?> = repository.observeIds().flatMapLatest { ids ->
        if (ids.isEmpty()) flowOf(emptyList()) else combine(ids.map(repository::observe)) { it.filterNotNull() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(container: AppContainer, onOpen: (Long) -> Unit, onNew: () -> Unit, onSettings: () -> Unit) {
    val model = viewModel { HomeViewModel(container.repository) }
    val calendars by model.calendars.collectAsStateWithLifecycle()
    var showInfo by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("I miei lavori", "My projects"), style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    ActionIcon(R.drawable.ic_button, t("Impostazioni", "Settings"), onClick = onSettings)
                    ActionIcon(R.drawable.ic_info, t("Fonti e licenze", "Sources and licences")) { showInfo = true }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onNew, shape = CircleShape, containerColor = MaterialTheme.colorScheme.primary) {
                Icon(painterResource(R.drawable.ic_add), null)
                Text(t("Nuovo lavoro", "New project"), Modifier.padding(start = 12.dp))
            }
        },
    ) { padding ->
        val list = calendars
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyHome(Modifier.padding(padding))
            else -> LazyColumn(
                Modifier.padding(padding),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                item(key = "hello") { Greeting(list) }
                items(list, key = { it.calendar.id }) { ShelfBlanket(it) { onOpen(it.calendar.id) } }
            }
        }
    }
    if (showInfo) InfoDialog { showInfo = false }
}

@Composable
private fun EmptyHome(modifier: Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Sheep(MaterialTheme.colorScheme.primary, Modifier.width(200.dp))
            Text(t("Una riga per ogni giorno", "One row for every day"), style = MaterialTheme.typography.headlineSmall)
            Text(
                t("Il tempo che fa sceglie il colore, tu ci metti le mani e il filo. Alla fine avrai un anno intero sotto cui stare al caldo.", "The weather picks the colour, you bring your hands and the yarn. In the end you'll have a whole year to keep you warm."),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Greeting(list: List<CalendarView>) {
    val todo = list.sumOf { view -> view.rows.count { !it.marked } }
    val scarf = list.firstNotNullOfOrNull { (it.nextRow ?: it.rows.lastOrNull())?.colors?.lastOrNull() }?.let(::Color)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Sheep(scarf ?: MaterialTheme.colorScheme.primary, Modifier.width(112.dp))
        Column {
            Text(t("Che bello rivederti!", "Lovely to see you!"), style = MaterialTheme.typography.headlineSmall)
            Text(
                when (todo) {
                    0 -> t("Oggi niente da recuperare.", "Nothing to catch up on today.")
                    1 -> t("C'è una riga che ti aspetta.", "There's one row waiting for you.")
                    else -> t("Ci sono $todo righe che ti aspettano, con calma.", "There are $todo rows waiting for you, no rush.")
                },
            )
        }
    }
}

/** Una coperta sullo scaffale: la stoffa è la scheda, senza altri contenitori. */
@Composable
private fun ShelfBlanket(view: CalendarView, onClick: () -> Unit) {
    val done = remember(view) { 
        val strands = view.blanket.pattern.strands
        view.unitColors.flatMap { unit ->
            val colors = unit.orEmpty()
            List(strands) { colors.getOrNull(it) }
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        FoldedBlanket(done, Modifier.fillMaxWidth().height(112.dp).padding(bottom = 6.dp))
        Text(view.calendar.name, style = MaterialTheme.typography.headlineSmall)
        val todo = view.rows.count { !it.marked }
        Text(
            when {
                view.rows.isEmpty() -> t("Aspetta il primo colore", "Waiting for the first colour")
                todo == 0 && view.rows.size == view.units.size -> t("Finito!", "Finished!")
                todo == 0 -> t("Sei in pari", "All caught up")
                todo == 1 -> t("Una riga da fare", "One row to do")
                else -> t("$todo righe da fare", "$todo rows to do")
            },
        )
        Muted(t("${view.blanket.model.label}, dal ${Texts.date(view.calendar.startDate)} al ${Texts.date(view.calendar.endDate)}", "${view.blanket.model.label}, from ${Texts.date(view.calendar.startDate)} to ${Texts.date(view.calendar.endDate)}"))
        if (view.unseen.isNotEmpty()) {
            Text(
                if (view.unseen.size == 1) t("Un colore nuovo", "A new colour") else t("${view.unseen.size} colori nuovi", "${view.unseen.size} new colours"),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
        }
        if (view.calendar.lastProblem != null) {
            Muted(t("Non riesco a sentire il meteo, riprovo tra un po'.", "I can't hear from the weather, I'll try again in a while."))
        }
    }
}

@Composable
private fun InfoDialog(onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text(t("Chiudi", "Close")) } },
        dismissButton = { TextButton({ uri.openUri("https://open-meteo.com/") }) { Text("Open-Meteo.com") } },
        title = { Text(t("Fonti e licenze", "Sources and licences")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Dati meteo di Open-Meteo.com, licenza CC BY 4.0. Le temperature sono aggregate per giorno dall'app.", "Weather data by Open-Meteo.com, CC BY 4.0 licence. Temperatures are summarised by day in the app."))
                Text(
                    t("Storico: ERA5-Land ed ERA5, Copernicus Climate Change Service / ECMWF. ", "Past weather: ERA5-Land and ERA5, Copernicus Climate Change Service / ECMWF. ") +
                        t("Né la Commissione europea né ECMWF sono responsabili dell'uso di queste informazioni.", "Neither the European Commission nor ECMWF is responsible for any use of this information."),
                )
                Text(t("Ricerca delle località basata su GeoNames.", "Place search based on GeoNames."))
                Text(t("Tinte dei filati: temperature-blanket.com, licenza CC BY 4.0, selezionate e riordinate. Nomi e marchi sono dei rispettivi produttori.", "Yarn shades: temperature-blanket.com, CC BY 4.0 licence, selected and rearranged. Names and brands belong to their makers."))
            }
        },
    )
}
