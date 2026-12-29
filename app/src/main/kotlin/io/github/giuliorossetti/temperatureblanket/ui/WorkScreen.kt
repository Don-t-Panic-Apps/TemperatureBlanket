package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import java.time.LocalDate

/** Quanti gruppi di righe anticipare. */
private const val AHEAD = 3

/** Per quando i ferri sono in mano: un colore, un pulsante grande, lo schermo che non si spegne. */
@Composable
fun WorkScreen(container: AppContainer, calendarId: Long, onBack: () -> Unit) {
    val model = viewModel(key = "calendar-$calendarId") { CalendarViewModel(container, calendarId) }
    val current by model.view.collectAsStateWithLifecycle()
    // Solo per rimediare a un tocco di troppo: vale finché si resta qui.
    var undo by remember { mutableStateOf<List<List<LocalDate>>>(emptyList()) }
    val window = LocalView.current
    DisposableEffect(window) {
        window.keepScreenOn = true
        onDispose { window.keepScreenOn = false }
    }
    fun mark(dates: List<LocalDate>) {
        undo = undo + listOf(dates)
        model.setMarked(dates, true)
    }

    Scaffold(topBar = { BackBar("Al lavoro", onBack) }) { padding ->
        val view = current ?: return@Scaffold
        val names = view.scale?.names ?: return@Scaffold
        val run = view.todo.firstOrNull()
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val colors = view.scale.definition.colors
            Sheep(
                (run?.bands?.last()?.let(colors::get) ?: view.rows.lastOrNull()?.colors?.lastOrNull())?.let(::Color)
                    ?: MaterialTheme.colorScheme.primary,
                Modifier.widthIn(max = 240.dp).fillMaxWidth(), hop = view.rows.count { it.marked },
            )
            if (run == null) {
                Title("Per ora hai finito")
                Text("Posa i ferri e goditi il caldo.", textAlign = TextAlign.Center)
            } else {
                Muted(
                    if (run.dates.size == 1) Texts.longDate(run.dates.single())
                    else "Da ${Texts.shortDate(run.dates.first())} a ${Texts.shortDate(run.dates.last())}",
                )
                Title(Texts.capitalize(Texts.work(view.blanket, names, run)))
                run.bands.mapNotNull { view.shades[colors[it]]?.shade }.takeIf { it.isNotEmpty() }?.let { Muted(it.joinToString(" e ")) }
                Button({ mark(run.dates.take(1)) }, Modifier.fillMaxWidth().heightIn(min = 96.dp)) {
                    Text(
                        if (run.dates.size == 1) "Fatto!" else "Un giorno fatto!",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                }
                if (run.dates.size > 1) {
                    SoftButton("Fatti tutti e ${run.dates.size}", Modifier.fillMaxWidth()) { mark(run.dates) }
                }
                view.todo.drop(1).take(AHEAD).takeIf { it.isNotEmpty() }?.let { next ->
                    Text(
                        "Poi " + next.joinToString(", ") { Texts.work(view.blanket, names, it) } + ".",
                        textAlign = TextAlign.Center,
                    )
                }
            }
            undo.lastOrNull()?.let { last ->
                SoftButton("Ops, torna indietro") {
                    undo = undo.dropLast(1)
                    model.setMarked(last, false)
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
