package io.github.giuliorossetti.temperatureblanket.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.giuliorossetti.temperatureblanket.core.BandYarn
import io.github.giuliorossetti.temperatureblanket.core.BlanketSizes
import io.github.giuliorossetti.temperatureblanket.core.BlanketSpec
import io.github.giuliorossetti.temperatureblanket.core.Palette
import io.github.giuliorossetti.temperatureblanket.core.SizeProposal
import io.github.giuliorossetti.temperatureblanket.core.Technique
import io.github.giuliorossetti.temperatureblanket.core.YarnEstimate
import io.github.giuliorossetti.temperatureblanket.core.YarnEstimator
import io.github.giuliorossetti.temperatureblanket.core.YarnWeight
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.sync.SyncProgress
import kotlin.math.roundToInt

/** Misure in modifica: i numeri restano testo, così si possono cancellare e riscrivere. */
data class BlanketForm(
    val width: String,
    val rowsPerDay: Int,
    val weight: YarnWeight,
    val technique: Technique,
    val ballMetres: String,
    val sample: String,
) {
    constructor(spec: BlanketSpec) : this(
        spec.widthCm.toString(), spec.rowsPerDay, spec.weight, spec.technique, spec.ballMetres.toString(),
        spec.sampleRowMetres?.let(Texts::number).orEmpty(),
    )

    fun toSpec() = BlanketSpec(
        width.trim().toIntOrNull() ?: 0, rowsPerDay, weight, technique, ballMetres.trim().toIntOrNull() ?: 0,
        if (sample.isBlank()) null else Texts.parseNumber(sample) ?: Double.NaN,
    )

    /** Con un altro filato o punto le righe sono alte diversamente: si resta vicini alla stessa lunghezza. */
    fun withYarn(weight: YarnWeight, technique: Technique, days: Long): BlanketForm {
        val length = toSpec().lengthCm(days)
        val rows = (length / (days * technique.rowHeightCm(weight))).roundToInt().coerceIn(1, BlanketSpec.MAX_ROWS_PER_DAY)
        return copy(
            weight = weight, technique = technique, rowsPerDay = rows,
            ballMetres = if (weight == this.weight) ballMetres else weight.ballMetres.toString(), sample = "",
        )
    }
}

@Composable
fun ColumnScope.YarnTab(
    view: CalendarView,
    form: BlanketForm,
    yarn: YarnEstimate?,
    progress: SyncProgress?,
    onForm: (BlanketForm) -> Unit,
    onNeedHistory: () -> Unit,
    onShades: () -> Unit,
) {
    val missing = (yarn?.missingDays ?: 0) > 0
    LaunchedEffect(missing) { if (missing) onNeedHistory() }
    val days = view.calendar.period.days
    val spec = form.toSpec()

    Section("Quanto la vuoi grande?") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BlanketSizes.propose(days, form.weight, form.technique).forEach { size ->
                SizeCard(size, size.widthCm == spec.widthCm && size.rowsPerDay == spec.rowsPerDay) {
                    onForm(form.copy(width = size.widthCm.toString(), rowsPerDay = size.rowsPerDay, sample = ""))
                }
            }
        }
        Muted("Misure ottenute con ${days} giorni e il filato scelto qui sotto.")
    }

    Section("Quanti gomitoli") { Basket(view, yarn, missing, progress, onNeedHistory) }

    Section("Tinte in commercio") {
        val line = view.shades.values.firstOrNull()
        if (line == null) {
            Text("Trova i filati con le tinte più vicine ai tuoi colori, e dove comprarli.")
            Button(onShades, Modifier.fillMaxWidth()) { Text("Cerca le tinte") }
        } else {
            Text("Hai scelto ${line.lineName}.")
            OutlinedButton(onShades, Modifier.fillMaxWidth()) { Text("Vedi tinte e negozi") }
        }
    }

    Section("Filato e punto") {
        Choices(YarnWeight.entries, form.weight, YarnWeight::label) { onForm(form.withYarn(it, form.technique, days)) }
        Choices(Technique.entries, form.technique, Technique::label) { onForm(form.withYarn(form.weight, it, days)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Righe al giorno: ${form.rowsPerDay}", Modifier.weight(1f))
            OutlinedButton({ onForm(form.copy(rowsPerDay = form.rowsPerDay - 1)) }, enabled = form.rowsPerDay > 1) { Text("Meno") }
            OutlinedButton(
                { onForm(form.copy(rowsPerDay = form.rowsPerDay + 1)) }, enabled = form.rowsPerDay < BlanketSpec.MAX_ROWS_PER_DAY,
            ) { Text("Più") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                form.width, { onForm(form.copy(width = it, sample = "")) }, Modifier.weight(1f),
                label = { Text("Larghezza (cm)") }, singleLine = true,
            )
            OutlinedTextField(
                form.ballMetres, { onForm(form.copy(ballMetres = it)) }, Modifier.weight(1f),
                label = { Text("Metri a gomitolo") }, singleLine = true,
            )
        }
        OutlinedTextField(
            form.sample, { onForm(form.copy(sample = it)) }, Modifier.fillMaxWidth(),
            label = { Text("Metri per una riga (facoltativo)") }, singleLine = true,
            supportingText = { Text("Lavora una riga di prova, disfala e misura il filo: la stima diventa la tua.") },
        )
        val problem = spec.problem()
        if (problem != null) {
            Text(problem, color = MaterialTheme.colorScheme.error)
        } else {
            Text("Coperta finita: ${spec.widthCm} × ${spec.lengthCm(days).roundToInt()} cm")
        }
    }
}

@Composable
private fun SizeCard(size: SizeProposal, chosen: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.width(136.dp).clip(shape).background(scheme.surfaceContainerLow)
            .border(if (chosen) BorderStroke(3.dp, scheme.primary) else BorderStroke(1.dp, scheme.outlineVariant), shape)
            .selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Tutte alla stessa scala: 250 cm in 84 dp.
        Box(Modifier.height(84.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            val scale = 84f / 250f
            Box(
                Modifier.size((size.widthCm * scale).coerceAtMost(110f).dp, (size.lengthCm * scale).coerceIn(6f, 84f).dp)
                    .clip(RoundedCornerShape(3.dp)).background(if (chosen) scheme.primary else scheme.outline).knitted(8.dp),
            )
        }
        Text(size.label, style = MaterialTheme.typography.titleSmall)
        Text("${size.widthCm} × ${size.lengthCm} cm", style = MaterialTheme.typography.bodyMedium)
        Muted(if (size.rowsPerDay == 1) "1 riga al giorno" else "${size.rowsPerDay} righe al giorno")
    }
}

@Composable
private fun Basket(
    view: CalendarView,
    yarn: YarnEstimate?,
    missing: Boolean,
    progress: SyncProgress?,
    onNeedHistory: () -> Unit,
) {
    val definition = view.scale?.definition
    if (yarn == null || definition == null) return
    val context = LocalContext.current
    val used = yarn.bands.filter { it.balls > 0 }
    if (missing) {
        Panel {
            Text("La stima conta solo i giorni già colorati", style = MaterialTheme.typography.titleSmall)
            Text("Per gli altri ${yarn.missingDays} servono le temperature degli anni passati.")
            if (progress != null) {
                LinearProgressIndicator({ progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth())
                Muted("${progress.label}: ${progress.done + 1} di ${progress.total}")
            } else {
                TextButton(onNeedHistory) { Text("Scarica gli anni passati") }
            }
        }
    }
    if (used.isNotEmpty()) {
        Text(
            "${Texts.balls(yarn.balls)} in ${if (used.size == 1) "un colore" else "${used.size} colori"}",
            style = MaterialTheme.typography.headlineSmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            used.flatMap { band -> List(band.balls) { band.band } }.take(60).forEach {
                YarnBall(definition.colors[it], "", Modifier.size(34.dp))
            }
        }
    }
    yarn.bands.filter { it.balls > 0 || it.occasional }.forEach { BandRow(it, view) }
    Muted(
        buildString {
            append("Comprende il 10% di margine e le codine a ogni cambio di colore.")
            if (yarn.years.isNotEmpty()) {
                append(" I giorni futuri sono stimati sugli anni ${yarn.years.first()}–${yarn.years.last()}: ")
                append("le quantità bastano in otto anni su dieci.")
            }
        },
    )
    OutlinedButton({ share(context, shoppingList(view, yarn)) }, Modifier.fillMaxWidth(), enabled = used.isNotEmpty()) {
        Text("Condividi la lista")
    }
}

@Composable
private fun BandRow(band: BandYarn, view: CalendarView) {
    val definition = view.scale?.definition ?: return
    val color = definition.colors[band.band]
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        YarnBall(color, "${band.band + 1}", Modifier.size(52.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (band.balls > 0) Texts.balls(band.balls) else "Aspetta a comprarlo",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(Texts.band(definition, band.band))
            view.shades[color]?.let { Text(it.shade, style = MaterialTheme.typography.titleSmall) }
            Muted(
                if (band.balls > 0) "Circa ${band.expectedDays.roundToInt()} giorni e ${band.expectedMetres.roundToInt()} m, ${Palette.toHex(color)}"
                else "Compare solo in qualche anno, ${Palette.toHex(color)}",
            )
        }
    }
}

fun shoppingList(view: CalendarView, yarn: YarnEstimate): String = buildString {
    val spec = view.blanket
    val definition = view.scale?.definition ?: return@buildString
    appendLine("Coperta ${view.calendar.name}, ${spec.widthCm} × ${spec.lengthCm(view.calendar.period.days).roundToInt()} cm")
    view.shades.values.firstOrNull()?.let { appendLine("${it.lineName}: ${it.url}") }
    appendLine("Filato ${spec.weight.label.lowercase()}, ${spec.technique.label.lowercase()}, gomitoli da ${spec.ballMetres} m")
    appendLine()
    yarn.bands.filter { it.balls > 0 }.forEach {
        val color = definition.colors[it.band]
        val shade = view.shades[color]?.let { chosen -> "${chosen.shade}, " }.orEmpty()
        appendLine("${it.balls} × ${shade}colore ${it.band + 1} ${Palette.toHex(color)} (${Texts.band(definition, it.band)})")
    }
    append("Totale: ${Texts.balls(yarn.balls)}, margine del ${(YarnEstimator.MARGIN * 100).roundToInt()}% compreso")
    if (yarn.missingDays > 0) append(". Mancano ${yarn.missingDays} giorni non stimati")
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Condividi la lista"))
}
