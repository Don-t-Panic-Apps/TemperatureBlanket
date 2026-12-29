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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.giuliorossetti.temperatureblanket.core.BandYarn
import io.github.giuliorossetti.temperatureblanket.core.BlanketSizes
import io.github.giuliorossetti.temperatureblanket.core.BlanketSpec
import io.github.giuliorossetti.temperatureblanket.core.Palette
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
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
    val pattern: Pattern = Pattern.ROWS,
    val square: String = BlanketSpec.DEFAULT_SQUARE_CM.toString(),
) {
    constructor(spec: BlanketSpec) : this(
        spec.widthCm.toString(), spec.rowsPerDay, spec.weight, spec.technique, spec.ballMetres.toString(),
        spec.sampleRowMetres?.let(Texts::number).orEmpty(), spec.pattern, spec.squareCm.toString(),
    )

    fun toSpec() = BlanketSpec(
        width.trim().toIntOrNull() ?: 0, rowsPerDay, weight, technique, ballMetres.trim().toIntOrNull() ?: 0,
        if (sample.isBlank()) null else Texts.parseNumber(sample) ?: Double.NaN,
        pattern, square.trim().toIntOrNull() ?: 0,
    )

    /** Un altro disegno si misura diversamente: si riparte dalla proposta più vicina a un plaid. */
    fun withPattern(pattern: Pattern, days: Long): BlanketForm {
        val size = BlanketSizes.propose(days, weight, technique, pattern).minBy { kotlin.math.abs(it.lengthCm - 150) }
        return copy(
            pattern = pattern, width = size.widthCm.toString(), rowsPerDay = size.rowsPerDay, square = size.squareCm.toString(), sample = "",
        )
    }

    /** Con un altro filato o punto le righe sono alte diversamente: si resta vicini alla stessa lunghezza. */
    fun withYarn(weight: YarnWeight, technique: Technique, days: Long): BlanketForm {
        val length = toSpec().lengthCm(days)
        val rows = (length / (days * technique.rowHeightCm(weight) * pattern.strands)).roundToInt().coerceIn(1, BlanketSpec.MAX_ROWS_PER_DAY)
        return copy(
            weight = weight, technique = technique, rowsPerDay = if (pattern == Pattern.SQUARES) 1 else rows,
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
    onStash: (Int, Int) -> Unit,
    onNeedHistory: () -> Unit,
    onShades: () -> Unit,
) {
    val missing = (yarn?.missingDays ?: 0) > 0
    LaunchedEffect(missing) { if (missing) onNeedHistory() }
    val days = view.calendar.period.days
    val spec = form.toSpec()

    Basket(view, yarn, missing, progress, onStash, onNeedHistory)

    Section("Che disegno ti piace?") {
        val seasonal = view.scale?.definition?.type == ScaleType.SEASONAL_PERCENTILE
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Pattern.entries.filter { !seasonal || it != Pattern.MIN_MAX }.forEach { pattern ->
                PatternCard(pattern, pattern == view.blanket.pattern, view.scale?.definition?.colors.orEmpty()) {
                    if (pattern != form.pattern) onForm(form.withPattern(pattern, days))
                }
            }
        }
        if (seasonal) Muted("Con i colori scelti in base ai gradi puoi avere anche minima e massima dello stesso giorno.")
    }

    Section("Quanto la vuoi grande?") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BlanketSizes.propose(days, form.weight, form.technique, form.pattern).forEach { size ->
                SizeCard(size, form.pattern, size.widthCm == spec.widthCm && size.rowsPerDay == spec.rowsPerDay && (form.pattern != Pattern.SQUARES || size.squareCm == spec.squareCm)) {
                    onForm(form.copy(width = size.widthCm.toString(), rowsPerDay = size.rowsPerDay, square = size.squareCm.toString(), sample = ""))
                }
            }
        }
    }

    Section("La lana giusta") {
        val line = view.shades.values.firstOrNull()
        if (line == null) {
            Text("Cerco i filati veri che somigliano di più ai tuoi colori, e i negozi dove trovarli.")
            BigButton("Cerca la lana", onClick = onShades)
        } else {
            Text("Hai scelto ${line.lineName}.")
            SoftButton("Tinte e negozi", Modifier.fillMaxWidth(), onClick = onShades)
        }
    }

    Tucked("Filato, punto e misure") {
        Text("Che filato usi?", style = MaterialTheme.typography.titleMedium)
        Choices(YarnWeight.entries, form.weight, YarnWeight::label) { onForm(form.withYarn(it, form.technique, days)) }
        Text("E che punto?", style = MaterialTheme.typography.titleMedium)
        Choices(Technique.entries, form.technique, Technique::label) { onForm(form.withYarn(form.weight, it, days)) }
        if (form.pattern == Pattern.SQUARES) {
            SoftField(form.square, { onForm(form.copy(square = it, sample = "")) }, "Lato di un quadrato in centimetri", Modifier.fillMaxWidth())
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (form.pattern == Pattern.MIN_MAX) "Righe per ogni colore" else "Righe al giorno", Modifier.weight(1f))
                Stepper(form.rowsPerDay, "righe", 1..BlanketSpec.MAX_ROWS_PER_DAY) { onForm(form.copy(rowsPerDay = it)) }
            }
        }
        SoftField(form.width, { onForm(form.copy(width = it, sample = "")) }, "Larghezza in centimetri", Modifier.fillMaxWidth())
        SoftField(form.ballMetres, { onForm(form.copy(ballMetres = it)) }, "Metri in un gomitolo", Modifier.fillMaxWidth(), hint = "Li trovi sulla fascetta.")
        SoftField(
            form.sample, { onForm(form.copy(sample = it)) }, if (form.pattern == Pattern.SQUARES) "Metri per un quadrato, se li sai" else "Metri per una riga, se li sai", Modifier.fillMaxWidth(),
            hint = "Fai una prova, disfala e misura il filo: la stima diventa la tua.",
        )
        val problem = spec.problem()
        if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error)
        else Text("Finita misurerà ${if (spec.pattern == Pattern.SQUARES) spec.columns * spec.squareCm else spec.widthCm} × ${spec.lengthCm(days).roundToInt()} cm.")
    }
}

@Composable
private fun SizeCard(size: SizeProposal, pattern: Pattern, chosen: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.width(148.dp).clip(shape).background(scheme.surfaceContainerLow)
            .border(if (chosen) BorderStroke(3.dp, scheme.primary) else BorderStroke(1.dp, scheme.outlineVariant), shape)
            .selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Tutte alla stessa scala: 250 cm in 84 dp.
        Box(Modifier.height(84.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            val scale = 84f / 250f
            Box(
                Modifier.size((size.widthCm * scale).coerceAtMost(110f).dp, (size.lengthCm * scale).coerceIn(6f, 84f).dp)
                    .clip(RoundedCornerShape(3.dp)).background(if (chosen) scheme.primary else scheme.outlineVariant).knitted(8.dp),
            )
        }
        Text(size.label, style = MaterialTheme.typography.titleSmall)
        Text("${size.widthCm} × ${size.lengthCm} cm", style = MaterialTheme.typography.bodyMedium)
        Muted(if (pattern == Pattern.SQUARES) "Quadrati da ${size.squareCm} cm" else if (size.rowsPerDay == 1) "Una riga al giorno" else "${size.rowsPerDay} righe al giorno")
    }
}

@Composable
private fun Basket(
    view: CalendarView,
    yarn: YarnEstimate?,
    missing: Boolean,
    progress: SyncProgress?,
    onStash: (Int, Int) -> Unit,
    onNeedHistory: () -> Unit,
) {
    val definition = view.scale?.definition
    if (yarn == null || definition == null) return
    val context = LocalContext.current
    val used = yarn.bands.filter { it.balls > 0 }
    val names = view.scale.names
    WoolBasket(used.flatMap { band -> List(band.balls) { definition.colors[band.band] } }, Modifier.fillMaxWidth())
    if (used.isNotEmpty()) {
        Text(
            "${Texts.balls(yarn.balls)} in ${if (used.size == 1) "un colore" else "${used.size} colori"}",
            Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
        )
        val toBuy = used.sumOf { view.stashOf(it).toBuy }
        if (view.stash.values.any { it > 0 }) {
            Text(
                if (toBuy == 0) "Hai tutto quello che serve." else "Te ne mancano $toBuy.",
                Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
        }
    }
    if (missing) {
        Panel {
            Text("Per ora conto solo i giorni già passati", style = MaterialTheme.typography.titleMedium)
            if (progress != null) {
                Text("Sto sfogliando gli anni passati per immaginare gli altri.")
                LinearProgressIndicator(
                    { progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                )
            } else {
                Text("Per immaginare gli altri mi servono gli anni passati.")
                SoftButton("Sfoglia gli anni passati", onClick = onNeedHistory)
            }
        }
    }
    if (used.isNotEmpty()) {
        Panel { yarn.bands.filter { it.balls > 0 || it.occasional }.forEach { BandRow(it, view, names[it.band], onStash) }
            Muted("Con + e − segna i gomitoli che hai comprato per questa coperta, anche quelli già finiti.")
        }
        SoftButton("Condividi la lista della spesa", Modifier.fillMaxWidth()) { share(context, shoppingList(view, yarn)) }
    }
    Tucked("Come ho fatto i conti") {
        Muted(
            buildString {
                if (yarn.years.isNotEmpty()) {
                    append("Per i giorni che devono arrivare guardo gli anni dal ${yarn.years.first()} al ${yarn.years.last()}: ")
                    append("con questi gomitoli saresti a posto otto volte su dieci. ")
                }
                append("Ci ho messo un 10% in più per sicurezza e le codine dei cambi di colore. Bordi e frange non sono compresi.")
            },
        )
        yarn.bands.filter { it.balls > 0 }.forEach {
            Muted("${Texts.capitalize(names[it.band])}: circa ${it.expectedDays.roundToInt()} giorni, ${it.expectedMetres.roundToInt()} metri")
        }
    }
}

@Composable
private fun BandRow(band: BandYarn, view: CalendarView, name: String, onStash: (Int, Int) -> Unit) {
    val stash = view.stashOf(band)
    val color = view.scale?.definition?.colors?.get(band.band) ?: return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        YarnBall(color, "", Modifier.size(56.dp))
        Column(Modifier.weight(1f)) {
            Text(if (band.balls > 0) Texts.balls(band.balls) else "Forse uno", style = MaterialTheme.typography.titleMedium)
            Muted("di $name" + view.shades[color]?.let { ", ${it.shade}" }.orEmpty())
            if (band.balls == 0) Muted("Serve solo in certi anni: aspetta a comprarlo.")
            else if (stash.owned > 0) Muted(if (stash.toBuy == 0) "Ne hai abbastanza" else "Te ne mancano ${stash.toBuy}")
        }
        Stepper(stash.owned, "gomitoli di $name", 0..999) { onStash(color, it) }
    }
}

fun shoppingList(view: CalendarView, yarn: YarnEstimate): String = buildString {
    val spec = view.blanket
    val definition = view.scale?.definition ?: return@buildString
    appendLine("Lana per la coperta ${view.calendar.name}, ${spec.widthCm} × ${spec.lengthCm(view.calendar.period.days).roundToInt()} cm")
    view.shades.values.firstOrNull()?.let { appendLine("${it.lineName}: ${it.url}") }
    appendLine("Filato ${spec.weight.label.lowercase()}, ${spec.technique.label.lowercase()}, gomitoli da ${spec.ballMetres} m")
    appendLine()
    val missing = yarn.bands.associateWith { view.stashOf(it).toBuy }.filterValues { it > 0 }
    if (missing.isEmpty()) appendLine("C'è già tutto in casa!")
    missing.forEach { (it, count) ->
        val color = definition.colors[it.band]
        val shade = view.shades[color]?.let { chosen -> "${chosen.shade}, " }.orEmpty()
        appendLine("$count × ${view.scale.names[it.band]}, $shade${Palette.toHex(color)}")
    }
    append("Totale: ${Texts.balls(missing.values.sum())}, margine del ${(YarnEstimator.MARGIN * 100).roundToInt()}% compreso")
    if (yarn.missingDays > 0) append(". Mancano ${yarn.missingDays} giorni non stimati")
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Condividi la lista"))
}

/** Un campioncino del disegno, nei colori della coperta. */
@Composable
private fun PatternCard(pattern: Pattern, chosen: Boolean, colors: List<Int>, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    val sample = remember(colors, pattern) {
        val size = if (pattern == Pattern.SQUARES) 12 else 9
        List(size) { i -> List(pattern.strands) { strand -> colors.getOrElse((i * 2 + strand * 2) % colors.size.coerceAtLeast(1)) { 0 } } }
    }
    Column(
        Modifier.width(132.dp).clip(shape).background(if (chosen) scheme.primaryContainer else scheme.surfaceContainerLow)
            .then(if (chosen) Modifier.stitched(scheme.primary) else Modifier)
            .selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val tints = BlanketTints(scheme.surfaceVariant, scheme.primary)
        Box(
            Modifier.fillMaxWidth().height(75.dp).drawWithCache {
                val spec = BlanketSpec(40, 1, pattern = pattern, squareCm = 10)
                val painter = BlanketPainter(Rect(Offset.Zero, size), density, sample, emptyList(), spec, tints)
                onDrawBehind { painter.draw(this) }
            },
        )
        Text(pattern.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}
