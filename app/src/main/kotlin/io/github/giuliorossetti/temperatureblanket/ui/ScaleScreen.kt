package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import io.github.giuliorossetti.temperatureblanket.R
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

    Scaffold(topBar = { BackBar(t("I colori", "The colours"), onBack) }) { padding ->
        val view = current ?: return@Scaffold
        LazyColumn(
            Modifier.padding(padding).imePadding(),
            contentPadding = PaddingValues(20.dp),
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
                Text(t("Preparo i colori nuovi", "Getting the new colours ready"), style = MaterialTheme.typography.titleMedium)
                if (progress != null) {
                    Text("${progress.label}…")
                    LinearProgressIndicator({ progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
                } else {
                    Text(view.calendar.lastProblem ?: t("Aspetto la rete per sfogliare gli anni passati.", "I'm waiting to be online to leaf through past years."))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton(t("Lascia stare", "Never mind"), onClick = model::discard)
                    if (progress == null) TextButton(model::retry) { Text(t("Riprova", "Try again")) }
                }
            }
        }
        return
    }
    val changes = view.changesWith(candidate)
    val colored = view.rows.size
    item {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                when (changes.size) {
                    0 -> t("Resterebbe tutto uguale", "Everything would stay the same")
                    1 -> t("Cambierebbe un giorno su $colored", "One day out of $colored would change")
                    else -> t("Cambierebbero ${changes.size} giorni su $colored", "${changes.size} days out of $colored would change")
                },
                style = MaterialTheme.typography.titleLarge,
            )
            Muted(t("È solo una prova: il lavoro resta com'è finché non decidi.", "It's only a try-out: your project stays as it is until you decide."))
            val colors = remember(view, candidate) {
                view.units.map { unit ->
                    view.rowAt(unit.end)?.value?.let { candidate.bandOf(unit.end, it) }?.let(candidate.definition.colors::get)
                }
            }
            FoldedBlanket(colors, Modifier.fillMaxWidth().height(120.dp))
            BigButton(t("Mi piace, usa questi", "I like it, use these")) { model.accept(onDone) }
            SoftButton(t("Tengo quelli di prima", "Keep the ones I had"), Modifier.fillMaxWidth(), onClick = model::discard)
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
        Text("${Texts.date(change.date)}, ${Texts.degrees(change.value)}")
        val from = view.scale?.names?.get(change.fromBand).orEmpty()
        Muted(t("Da $from a ${candidate.names[change.toBand]}", "From $from to ${candidate.names[change.toBand]}"))
    }
    YarnBall(change.fromColor, "", Modifier.size(44.dp))
    Icon(painterResource(R.drawable.ic_next), null)
    YarnBall(change.toColor, "", Modifier.size(44.dp))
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

    ScaleFields(draft, active?.definition, open = true, onChange)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        // Con la scala stagionale, rivedere gli stessi colori significa rifare il confronto con gli anni più recenti.
        val refresh = definition == active?.definition && definition.type == ScaleType.SEASONAL_PERCENTILE
        BigButton(if (refresh) t("Rifai il confronto con gli anni passati", "Compare again with past years") else t("Fammi vedere come viene", "Show me how it looks"), problem == null) {
            onPropose(definition)
        }
    }
}
