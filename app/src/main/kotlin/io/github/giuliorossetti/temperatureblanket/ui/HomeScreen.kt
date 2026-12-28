package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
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
import io.github.giuliorossetti.temperatureblanket.data.Monitoring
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
fun HomeScreen(container: AppContainer, onOpen: (Long) -> Unit, onNew: () -> Unit) {
    val model = viewModel { HomeViewModel(container.repository) }
    val calendars by model.calendars.collectAsStateWithLifecycle()
    var showInfo by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Temperature Blanket") },
                actions = { ActionIcon(R.drawable.ic_info, "Fonti e licenze") { showInfo = true } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text("Nuovo calendario") },
                icon = { Icon(painterResource(R.drawable.ic_add), null) },
                onClick = onNew,
            )
        },
    ) { padding ->
        val list = calendars
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyHome(Modifier.padding(padding))
            else -> LazyColumn(
                Modifier.padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(list, key = { it.calendar.id }) { CalendarCard(it) { onOpen(it.calendar.id) } }
            }
        }
    }
    if (showInfo) InfoDialog { showInfo = false }
}

@Composable
private fun EmptyHome(modifier: Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Image(
                painterResource(R.drawable.logo), contentDescription = null,
                Modifier.size(112.dp).clip(RoundedCornerShape(24.dp)),
            )
            Text("Un colore per ogni giorno", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Scegli una località e un periodo, anche futuro. Ogni giorno trascorso prende il colore della sua temperatura.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CalendarCard(view: CalendarView, onClick: () -> Unit) {
    val colored = view.days.values.count { it.band != null }
    Card(
        onClick, Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(view.calendar.name, style = MaterialTheme.typography.titleLarge)
            Muted("${Texts.date(view.calendar.startDate)} – ${Texts.date(view.calendar.endDate)}")
            BlanketStrip(view)
            val status = when (view.calendar.monitoring) {
                Monitoring.ACTIVE -> "monitoraggio attivo"
                Monitoring.STOPPED -> "monitoraggio interrotto"
                Monitoring.COMPLETED -> "completato"
            }
            Text("$colored di ${view.calendar.period.days} giorni colorati, $status", style = MaterialTheme.typography.bodyMedium)
            if (view.unseen.isNotEmpty()) {
                Text(
                    if (view.unseen.size == 1) "1 nuovo giorno colorato" else "${view.unseen.size} nuovi giorni colorati",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            view.calendar.lastProblem?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** L'intero periodo come una striscia di coperta: una riga di colore per giorno. */
@Composable
private fun BlanketStrip(view: CalendarView) {
    val empty = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp))) {
        drawRect(empty)
        val total = view.calendar.period.days
        val width = size.width / total
        view.days.values.forEach { day ->
            val color = day.color ?: return@forEach
            val index = day.date.toEpochDay() - view.calendar.startDate.toEpochDay()
            // Mezzo pixel in più evita fessure fra giorni adiacenti.
            drawRect(Color(color), Offset(index * width, 0f), Size(width + 0.5f, size.height))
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
            }
        },
    )
}
