package io.github.giuliorossetti.temperatureblanket.ui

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
                title = { Text("Le mie coperte", style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    ActionIcon(R.drawable.ic_button, "Impostazioni", onClick = onSettings)
                    ActionIcon(R.drawable.ic_info, "Fonti e licenze") { showInfo = true }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onNew, shape = CircleShape, containerColor = MaterialTheme.colorScheme.primary) {
                Icon(painterResource(R.drawable.ic_add), null)
                Text("Nuova coperta", Modifier.padding(start = 12.dp))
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
            Text("Una riga per ogni giorno", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Il tempo che fa sceglie il colore, tu ci metti le mani e il filo. Alla fine avrai un anno intero sotto cui stare al caldo.",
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
            Text("Che bello rivederti!", style = MaterialTheme.typography.headlineSmall)
            Text(
                when (todo) {
                    0 -> "Oggi niente da recuperare."
                    1 -> "C'è una riga che ti aspetta."
                    else -> "Ci sono $todo righe che ti aspettano, con calma."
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
        view.calendar.period.dates().flatMap { date ->
            val colors = view.days[date]?.colors.orEmpty()
            List(strands) { colors.getOrNull(it) }
        }.toList()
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
                view.rows.isEmpty() -> "Aspetta il primo colore"
                todo == 0 && view.rows.size.toLong() == view.calendar.period.days -> "Finita!"
                todo == 0 -> "Sei in pari"
                todo == 1 -> "Una riga da fare"
                else -> "$todo righe da fare"
            },
        )
        Muted("Dal ${Texts.date(view.calendar.startDate)} al ${Texts.date(view.calendar.endDate)}")
        if (view.unseen.isNotEmpty()) {
            Text(
                if (view.unseen.size == 1) "Un colore nuovo" else "${view.unseen.size} colori nuovi",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
        }
        if (view.calendar.lastProblem != null) {
            Muted("Non riesco a sentire il meteo, riprovo tra un po'.")
        }
    }
}

@Composable
private fun InfoDialog(onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text("Chiudi") } },
        dismissButton = { TextButton({ uri.openUri("https://open-meteo.com/") }) { Text("Open-Meteo.com") } },
        title = { Text("Fonti e licenze") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Dati meteo di Open-Meteo.com, licenza CC BY 4.0. Le temperature sono aggregate per giorno dall'app.")
                Text(
                    "Storico: ERA5-Land ed ERA5, Copernicus Climate Change Service / ECMWF. " +
                        "Né la Commissione europea né ECMWF sono responsabili dell'uso di queste informazioni.",
                )
                Text("Ricerca delle località basata su GeoNames.")
                Text("Tinte dei filati: temperature-blanket.com, licenza CC BY 4.0, selezionate e riordinate. Nomi e marchi sono dei rispettivi produttori.")
            }
        },
    )
}
