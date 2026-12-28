package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import io.github.giuliorossetti.temperatureblanket.core.Bands
import io.github.giuliorossetti.temperatureblanket.core.Palette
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

/** Copia modificabile della scala: i numeri restano testo finché non si chiede l'anteprima. */
data class ScaleDraft(
    val type: ScaleType,
    val boundaries: List<String>,
    val colors: List<Int>,
    val years: String,
    val window: String,
) {
    constructor(definition: ScaleDefinition) : this(
        definition.type,
        definition.boundaries.map(Texts::number),
        definition.colors,
        definition.historyYears.toString(),
        definition.windowDays.toString(),
    )

    fun toDefinition() = ScaleDefinition(
        type,
        boundaries.map { Texts.parseNumber(it) ?: Double.NaN },
        colors,
        years.trim().toIntOrNull() ?: 0,
        window.trim().toIntOrNull() ?: -1,
    )

    fun addBand(): ScaleDraft {
        if (colors.size >= Bands.MAX_BANDS) return this
        val last = boundaries.lastOrNull()?.let(Texts::parseNumber) ?: 0.0
        val next = if (type == ScaleType.ABSOLUTE) last + 5 else (last + 100) / 2
        return copy(boundaries = boundaries + Texts.number(next), colors = resized(colors.size + 1))
    }

    fun removeBand(): ScaleDraft =
        if (colors.size <= Bands.MIN_BANDS) this
        else copy(boundaries = boundaries.dropLast(1), colors = resized(colors.size - 1))

    /** La palette predefinita si ridistribuisce; i colori scelti a mano restano. */
    private fun resized(count: Int): List<Int> = when {
        colors == Palette.coldToWarm(colors.size) -> Palette.coldToWarm(count)
        count < colors.size -> colors.take(count)
        else -> colors + colors.last()
    }
}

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
fun ScaleScreen(container: AppContainer, calendarId: Long, onBack: () -> Unit) {
    val model = viewModel(key = "scale-$calendarId") { ScaleViewModel(container, calendarId) }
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
    var editing by remember { mutableStateOf<Int?>(null) }
    val definition = draft.toDefinition()
    val problem = definition.problem()

    Section("Tipo di scala") {
        Choices(ScaleType.entries, draft.type, Texts::scaleType) { type ->
            if (type != draft.type) {
                // Tornando al tipo in uso si ritrovano le sue soglie, altrimenti il preset.
                onChange(ScaleDraft(active?.definition?.takeIf { it.type == type } ?: ScaleDefinition.preset(type)))
            }
        }
        active?.let { Muted("In uso: ${Texts.scaleType(it.definition.type)}. ${scaleOrigin(it)}") }
    }

    Section("Fasce") {
        Muted(
            if (draft.type == ScaleType.ABSOLUTE) "Ogni limite in °C appartiene alla fascia che lo segue."
            else "Limiti in percentili della distribuzione storica, fra 0 e 100.",
        )
        draft.colors.forEachIndexed { index, color ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Swatch(
                    color, "${index + 1}",
                    Modifier.size(48.dp).clickable(role = Role.Button) { editing = index }
                        .semantics { contentDescription = "Cambia il colore della fascia ${index + 1}" },
                )
                if (index == 0) {
                    Text("Sotto il primo limite", Modifier.weight(1f))
                } else {
                    OutlinedTextField(
                        draft.boundaries[index - 1],
                        { text ->
                            onChange(draft.copy(boundaries = draft.boundaries.toMutableList().also { it[index - 1] = text }))
                        },
                        Modifier.weight(1f),
                        label = { Text(if (draft.type == ScaleType.ABSOLUTE) "Da (°C)" else "Dal percentile") },
                        singleLine = true,
                        isError = Texts.parseNumber(draft.boundaries[index - 1]) == null,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ onChange(draft.addBand()) }, enabled = draft.colors.size < Bands.MAX_BANDS) { Text("Aggiungi") }
            OutlinedButton({ onChange(draft.removeBand()) }, enabled = draft.colors.size > Bands.MIN_BANDS) { Text("Togli") }
            TextButton({ onChange(ScaleDraft(ScaleDefinition.preset(draft.type))) }) { Text("Ripristina") }
        }
    }

    if (draft.type == ScaleType.SEASONAL_PERCENTILE) {
        Section("Storico di confronto") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val numeric = KeyboardOptions(keyboardType = KeyboardType.Number)
                OutlinedTextField(
                    draft.years, { onChange(draft.copy(years = it)) }, Modifier.weight(1f),
                    label = { Text("Anni") }, singleLine = true, keyboardOptions = numeric,
                )
                OutlinedTextField(
                    draft.window, { onChange(draft.copy(window = it)) }, Modifier.weight(1f),
                    label = { Text("Finestra (± giorni)") }, singleLine = true, keyboardOptions = numeric,
                )
            }
            Muted("L'anteprima ricalibra le soglie sugli ultimi anni completi disponibili.")
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button({ onPropose(definition) }, Modifier.fillMaxWidth(), enabled = problem == null) {
            Text(if (definition == active?.definition && definition.type == ScaleType.SEASONAL_PERCENTILE) "Ricalibra e vedi l'anteprima" else "Vedi l'anteprima")
        }
    }

    editing?.let { index ->
        ColorDialog(draft.colors[index], onDismiss = { editing = null }) { chosen ->
            onChange(draft.copy(colors = draft.colors.toMutableList().also { it[index] = chosen }))
            editing = null
        }
    }
}

private val swatches: List<Int> = Palette.coldToWarm(12) + listOf(
    "#4B2E83", "#7B5EA7", "#1B7F79", "#5FB49C", "#8A9A5B", "#7A4B2A", "#F2A7B5", "#FFFFFF", "#9AA5B1", "#2B2F36",
).mapNotNull(Palette::fromHex)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorDialog(initial: Int, onDismiss: () -> Unit, onChoose: (Int) -> Unit) {
    var text by remember { mutableStateOf(Palette.toHex(initial)) }
    val parsed = Palette.fromHex(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Colore della fascia") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    swatches.forEach { color ->
                        Swatch(
                            color, if (color == parsed) "✓" else "",
                            Modifier.size(40.dp).clickable(role = Role.Button) { text = Palette.toHex(color) }
                                .semantics { contentDescription = Palette.toHex(color) },
                        )
                    }
                }
                OutlinedTextField(
                    text, { text = it }, label = { Text("Codice esadecimale") }, singleLine = true, isError = parsed == null,
                )
            }
        },
        confirmButton = { TextButton({ parsed?.let(onChoose) }, enabled = parsed != null) { Text("Usa") } },
        dismissButton = { TextButton(onDismiss) { Text("Annulla") } },
    )
}
