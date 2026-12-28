package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.data.ResolvedScale
import io.github.giuliorossetti.temperatureblanket.data.ScaleChange
import io.github.giuliorossetti.temperatureblanket.sync.SyncProgress
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ScaleViewModel(private val container: AppContainer, private val id: Long) : ViewModel() {
    private val sharing = SharingStarted.WhileSubscribed(5_000)
    val view = container.repository.observe(id).stateIn(viewModelScope, sharing, null)
    val progress = container.engine.progress.map { it?.takeIf { p -> p.calendarId == id } }
        .stateIn(viewModelScope, sharing, null)
    var draft by mutableStateOf<ScaleDraft?>(null)

    fun propose(definition: ScaleDefinition) {
        viewModelScope.launch {
            container.repository.proposeScale(id, definition)
            // Solo i percentili richiedono lo storico; le soglie assolute sono subito pronte.
            if (definition.type == ScaleType.SEASONAL_PERCENTILE) container.scheduler.syncNow(id, force = false)
        }
    }

    fun retry() = container.scheduler.syncNow(id, force = false)

    fun accept(onDone: () -> Unit) {
        viewModelScope.launch {
            container.repository.acceptCandidate(id)
            onDone()
        }
    }

    fun discard() {
        viewModelScope.launch { container.repository.discardCandidate(id) }
    }
}

@Composable
fun ScaleScreen(container: AppContainer, calendarId: Long, key: String, onBack: () -> Unit) {
    val model = viewModel(key = key) { ScaleViewModel(container, calendarId) }
    val current by model.view.collectAsStateWithLifecycle()
    val progress by model.progress.collectAsStateWithLifecycle()
    LaunchedEffect(current?.scale?.scale?.id) {
        if (model.draft == null) model.draft = current?.scale?.definition?.let(::ScaleDraft)
    }

    Scaffold(topBar = { BackBar("Scala dei colori", onBack) }) { padding ->
        val view = current ?: return@Scaffold
        LazyColumn(
            Modifier.padding(padding).imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val candidate = view.candidate
            if (candidate != null) {
                preview(view, candidate, progress, model, onBack)
            } else {
                model.draft?.let { draft ->
                    item { Editor(draft, view.scale, onChange = { model.draft = it }, onPropose = model::propose) }
                }
            }
        }
    }
}

private fun LazyListScope.preview(
    view: CalendarView,
    candidate: ResolvedScale,
    progress: SyncProgress?,
    model: ScaleViewModel,
    onDone: () -> Unit,
) {
    if (!candidate.scale.ready) {
        item {
            Panel {
                Text("Calcolo della nuova scala", style = MaterialTheme.typography.titleMedium)
                if (progress != null) {
                    Text("${progress.label}: ${progress.done + 1} di ${progress.total}")
                    LinearProgressIndicator({ progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth())
                } else {
                    Text(view.calendar.lastProblem ?: "In attesa della rete per scaricare lo storico.")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(model::discard) { Text("Annulla proposta") }
                    if (progress == null) TextButton(model::retry) { Text("Riprova") }
                }
            }
        }
        return
    }
    val changes = view.changesWith(candidate)
    val colored = view.days.values.count { it.band != null }
    item {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                when (changes.size) {
                    0 -> "Nessun giorno cambierebbe colore"
                    1 -> "Cambierebbe 1 giorno su $colored"
                    else -> "Cambierebbero ${changes.size} giorni su $colored"
                },
                style = MaterialTheme.typography.titleLarge,
            )
            Muted("Finché non confermi, il calendario resta com'è. Le tue marcature non vengono toccate.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ model.accept(onDone) }) { Text("Applica la scala") }
                OutlinedButton(model::discard) { Text("Scarta") }
            }
            Legend(candidate, LocalDate.now())
        }
    }
    items(changes, key = { it.date.toEpochDay() }) { ChangeRow(it, view, candidate) }
}

@Composable
private fun ChangeRow(change: ScaleChange, view: CalendarView, candidate: ResolvedScale) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Column(Modifier.weight(1f)) {
        Text("${Texts.date(change.date)}, ${Texts.temperature(change.value)}")
        val from = view.scale?.let { Texts.band(it.definition, change.fromBand) }.orEmpty()
        Muted("Da $from a ${Texts.band(candidate.definition, change.toBand)}")
    }
    Swatch(change.fromColor, "${change.fromBand + 1}")
    Text("→")
    Swatch(change.toColor, "${change.toBand + 1}")
}

@Composable
private fun Editor(
    draft: ScaleDraft,
    active: ResolvedScale?,
    onChange: (ScaleDraft) -> Unit,
    onPropose: (ScaleDefinition) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
    val definition = draft.toDefinition()
    val problem = definition.problem()

    active?.let { Muted("In uso: ${Texts.scaleType(it.definition.type)}. ${scaleOrigin(it)}") }
    ScaleFields(draft, active?.definition, onChange)
    if (draft.type == ScaleType.SEASONAL_PERCENTILE) {
        Muted("L'anteprima ricalibra le soglie sugli ultimi anni completi disponibili.")
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button({ onPropose(definition) }, Modifier.fillMaxWidth(), enabled = problem == null) {
            Text(if (definition == active?.definition && definition.type == ScaleType.SEASONAL_PERCENTILE) "Ricalibra e vedi l'anteprima" else "Vedi l'anteprima")
        }
    }
}
