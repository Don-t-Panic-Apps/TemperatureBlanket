package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.t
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import io.github.giuliorossetti.temperatureblanket.core.Cadence
import io.github.giuliorossetti.temperatureblanket.core.Model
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
    val model: Model = Model.BLANKET,
    val cadence: Cadence = Cadence.DAY,
    val swatchStitches: String = "",
    val swatchRows: String = "",
    val customStitches: String = "",
    val customRows: String = "",
) {
    constructor(spec: BlanketSpec) : this(
        spec.widthCm.toString(), spec.rowsPerDay, spec.weight, spec.technique, spec.ballMetres.toString(),
        spec.sampleRowMetres?.let(Texts::number).orEmpty(), spec.pattern, spec.squareCm.toString(),
        spec.model, spec.cadence, spec.swatchStitches?.let(Texts::number).orEmpty(), spec.swatchRows?.let(Texts::number).orEmpty(),
        spec.customStitches?.toString().orEmpty(), spec.customRows?.toString().orEmpty(),
    )

    fun toSpec() = BlanketSpec(
        width.trim().toIntOrNull() ?: 0, rowsPerDay, weight, technique, ballMetres.trim().toIntOrNull() ?: 0,
        optional(sample), pattern, square.trim().toIntOrNull() ?: 0,
        model, cadence, optional(swatchStitches), optional(swatchRows),
        customStitches.trim().toIntOrNull(), customRows.trim().toIntOrNull(),
    )

    private fun optional(text: String): Double? = if (text.isBlank()) null else Texts.parseNumber(text) ?: Double.NaN

    /** Altro modello, disegno o cadenza: si riparte dalla misura proposta più adatta, con lo stesso filato. */
    fun refitted(days: Long, change: (BlanketSpec) -> BlanketSpec): BlanketForm {
        val changed = change(toSpec().copy(sampleRowMetres = null))
        val allowed = if (changed.pattern in changed.model.patterns) changed else changed.copy(pattern = Pattern.ROWS)
        return BlanketForm(BlanketSizes.fitted(days, allowed))
    }

    fun withModel(model: Model, days: Long): BlanketForm {
        val start = BlanketSizes.default(days, model)
        return refitted(days) {
            it.copy(
                model = model, cadence = start.cadence, rowsPerDay = start.rowsPerDay,
                customStitches = it.customStitches ?: start.customStitches, customRows = it.customRows ?: start.customRows,
            )
        }
    }

    /** Con un altro filato o punto le righe sono alte diversamente: si resta vicini alla stessa lunghezza. */
    fun withYarn(weight: YarnWeight, technique: Technique, units: Long): BlanketForm {
        val old = toSpec()
        // Il campione era di un altro filato: non vale più.
        val next = old.copy(weight = weight, technique = technique, swatchStitches = null, swatchRows = null, sampleRowMetres = null)
        val rows = if (pattern == Pattern.SQUARES || model == Model.CUSTOM) rowsPerDay else BlanketSizes.rowsFor(old.lengthCm(units), units, next)
        return BlanketForm(
            next.copy(rowsPerDay = rows, ballMetres = if (weight == old.weight) old.ballMetres else weight.ballMetres),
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
    val valid = spec.problem() == null
    // Mentre si scrive un numero può essere incompleto: si ragiona sull'ultima misura valida.
    val shown = if (valid) spec else view.blanket
    val units = shown.units(view.calendar.period).size

    Basket(view, yarn, missing, progress, onStash, onNeedHistory)

    Section(t("La lana giusta", "The right yarn")) {
        val line = view.shades.values.firstOrNull()
        if (line == null) {
            Text(t("Cerco i filati veri che somigliano di più ai tuoi colori, e i negozi dove trovarli.", "I look for real yarns that come closest to your colours, and the shops that sell them."))
            BigButton(t("Cerca la lana", "Find the yarn"), onClick = onShades)
        } else {
            Text(t("Hai scelto ${line.lineName}.", "You chose ${line.lineName}."))
            SoftButton(t("Tinte e negozi", "Shades and shops"), Modifier.fillMaxWidth(), onClick = onShades)
        }
    }

    Section(t("Che cosa fai?", "What are you making?")) {
        ModelCards(form.model, view.scale?.definition?.colors.orEmpty()) { if (it != form.model) onForm(form.withModel(it, days)) }
    }

    Section(t("Che disegno ti piace?", "Which design do you like?")) {
        val seasonal = view.scale?.definition?.type == ScaleType.SEASONAL_PERCENTILE
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            form.model.patterns.filter { !seasonal || it != Pattern.MIN_MAX }.forEach { pattern ->
                PatternCard(pattern, pattern == view.blanket.pattern, view.scale?.definition?.colors.orEmpty()) {
                    if (pattern != form.pattern) onForm(form.refitted(days) { it.copy(pattern = pattern) })
                }
            }
        }
        if (seasonal) Muted(t("Con i colori scelti in base ai gradi puoi avere anche minima e massima dello stesso giorno.", "With colours picked by degrees you can also have the lowest and highest of the same day."))
    }

    Section(if (form.model == Model.CUSTOM) t("Che cosa dice il tuo schema?", "What does your pattern say?") else t("Quanto grande?", "How big?")) {
        Text(t("Quando cambi colore?", "When do you change colour?"), style = MaterialTheme.typography.titleMedium)
        Choices(Cadence.entries, form.cadence, Cadence::label) { cadence ->
            if (cadence != form.cadence) onForm(form.refitted(days) { it.copy(cadence = cadence) })
        }
        if (form.model == Model.CUSTOM) CustomFields(form, onForm) else {
            val sizes = BlanketSizes.propose(units.toLong(), shown)
            if (sizes.isEmpty()) {
                Text(t("Per un cappellino servono circa 22 cm, e con ${Texts.units(shown, units)} ne vengono ${shown.lengthCm(units.toLong()).roundToInt()}. Prova a cambiare colore più o meno spesso, o un periodo diverso.", "A hat needs about 22 cm, and ${Texts.units(shown, units)} give you ${shown.lengthCm(units.toLong()).roundToInt()}. Try changing colour more or less often, or a different period."))
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                sizes.forEach { size ->
                    SizeCard(size, shown, size.widthCm == spec.widthCm && size.rowsPerDay == spec.rowsPerDay && (form.pattern != Pattern.SQUARES || size.squareCm == spec.squareCm)) {
                        onForm(form.copy(width = size.widthCm.toString(), rowsPerDay = size.rowsPerDay, square = size.squareCm.toString(), sample = ""))
                    }
                }
            }
            Tucked(t("Scelgo io le misure", "I'll choose the size")) { FreeSize(form, shown, units, onForm) }
        }
        Panel {
            Text(Texts.castOn(shown), style = MaterialTheme.typography.titleLarge)
            Text(
                if (shown.model == Model.CUSTOM) t("Sono ${Texts.total(shown, units)}, con i colori di ${Texts.units(shown, units)}.", "That's ${Texts.total(shown, units)}, with the colours of ${Texts.units(shown, units)}.")
                else t("Alla fine misurerà ${Texts.size(shown, units)}, con ${Texts.rows(shown, units * shown.rowsPerUnit)} in tutto.", "It will end up ${Texts.size(shown, units)}, with ${Texts.rows(shown, units * shown.rowsPerUnit)} in all."),
            )
            Muted(
                when {
                    shown.model == Model.CUSTOM -> t("I punti sono quelli del tuo schema.", "These are the stitches from your pattern.")
                    shown.swatchStitches != null -> t("Calcolati sul tuo campione.", "Worked out from your swatch.")
                    else -> t("È una stima da filato e punto: con un campione tuo, qui sotto, diventa precisa.", "An estimate from yarn and stitch: your own swatch, further down, makes it exact.")
                } + if (shown.pattern == Pattern.ZIGZAG) t(" Il motivo si ripete ogni ${BlanketSpec.ZIGZAG_STITCHES} punti: se il tuo è diverso, arrotonda al suo.", " The motif repeats every ${BlanketSpec.ZIGZAG_STITCHES} stitches: if yours is different, round to that.") else "",
            )
        }
        if (!valid) Text(spec.problem().orEmpty(), color = MaterialTheme.colorScheme.error)
    }

    Tucked(t("Filato, punto e campione", "Yarn, stitch and swatch")) {
        Text(t("Che filato usi?", "Which yarn are you using?"), style = MaterialTheme.typography.titleMedium)
        Choices(YarnWeight.entries, form.weight, YarnWeight::label) { onForm(form.withYarn(it, form.technique, units.toLong())) }
        Text(t("E che punto?", "And which stitch?"), style = MaterialTheme.typography.titleMedium)
        Choices(Technique.entries, form.technique, Technique::label) { onForm(form.withYarn(form.weight, it, units.toLong())) }
        Text(t("Il tuo campione", "Your swatch"), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftField(form.swatchStitches, { onForm(form.copy(swatchStitches = it)) }, t("Punti in 10 cm", "Stitches in 10 cm"), Modifier.weight(1f))
            SoftField(form.swatchRows, { onForm(form.copy(swatchRows = it)) }, t("Righe in 10 cm", "Rows in 10 cm"), Modifier.weight(1f))
        }
        Muted(t("Lavora un quadratino di prova, conta e scrivi qui: punti, righe e misure diventano i tuoi. Senza campione uso ${Texts.number(shown.technique.stitchesIn10cm(shown.weight))} punti e ${Texts.number(shown.technique.rowsIn10cm(shown.weight))} righe.", "Work a little test square, count and write here: stitches, rows and size become yours. Without a swatch I use ${Texts.number(shown.technique.stitchesIn10cm(shown.weight))} stitches and ${Texts.number(shown.technique.rowsIn10cm(shown.weight))} rows."))
        SoftField(form.ballMetres, { onForm(form.copy(ballMetres = it)) }, t("Metri in un gomitolo", "Metres in one ball"), Modifier.fillMaxWidth(), hint = t("Li trovi sulla fascetta.", "It's on the label."))
        SoftField(
            form.sample, { onForm(form.copy(sample = it)) }, if (form.pattern == Pattern.SQUARES) t("Metri per un quadrato, se li sai", "Metres for one square, if you know") else t("Metri per una riga, se li sai", "Metres for one row, if you know"), Modifier.fillMaxWidth(),
            hint = t("Fai una prova, disfala e misura il filo: la stima diventa la tua.", "Work a sample, undo it and measure the yarn: the estimate becomes yours."),
        )
        if (!valid) Text(spec.problem().orEmpty(), color = MaterialTheme.colorScheme.error)
    }
}

/** Larghezza libera e lunghezza desiderata: l'app trova le righe che ci si avvicinano di più. */
@Composable
private fun FreeSize(form: BlanketForm, shown: BlanketSpec, units: Int, onForm: (BlanketForm) -> Unit) {
    var length by rememberSaveable(form.model, form.pattern, form.cadence) { mutableStateOf("") }
    val hat = form.model == Model.HAT
    SoftField(
        form.width, { onForm(form.copy(width = it, sample = "")) }, if (hat) t("Giro in centimetri", "Around the head, in cm") else t("Larghezza in centimetri", "Width in cm"), Modifier.fillMaxWidth(),
        hint = if (hat) t("Qualche centimetro meno della testa: poi si allarga.", "A few centimetres less than the head: it stretches.") else null,
    )
    if (form.pattern == Pattern.SQUARES) {
        SoftField(form.square, { onForm(form.copy(square = it, sample = "")) }, t("Lato di un quadrato in centimetri", "Side of a square in cm"), Modifier.fillMaxWidth())
        return
    }
    SoftField(
        length,
        { text ->
            length = text
            Texts.parseNumber(text)?.takeIf { it > 0 }?.let { onForm(form.copy(rowsPerDay = BlanketSizes.rowsFor(it, units.toLong(), shown))) }
        },
        if (hat) t("Altezza che vorresti", "Height you'd like") else t("Lunghezza che vorresti", "Length you'd like"), Modifier.fillMaxWidth(),
        hint = t("Le righe sono intere, quindi mi avvicino il più possibile: ora viene ${shown.lengthCm(units.toLong()).roundToInt()} cm.", "Rows are whole, so I get as close as I can: right now it's ${shown.lengthCm(units.toLong()).roundToInt()} cm."),
    )
    RowsStepper(form, onForm)
}

@Composable
private fun RowsStepper(form: BlanketForm, onForm: (BlanketForm) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val every = if (form.cadence == Cadence.DAY) t("al giorno", "a day") else t("a settimana", "a week")
    Text((if (form.model == Model.HAT) t("Giri $every", "Rounds $every") else t("Righe $every", "Rows $every")) + if (form.pattern == Pattern.MIN_MAX) t(", per colore", ", per colour") else "", Modifier.weight(1f))
    Stepper(form.rowsPerDay, t("righe", "rows"), 1..BlanketSpec.MAX_ROWS_PER_DAY) { onForm(form.copy(rowsPerDay = it)) }
}

/** Per maglioni, calze, scialli: forme e taglie restano nello schema, qui si decidono i colori. */
@Composable
private fun CustomFields(form: BlanketForm, onForm: (BlanketForm) -> Unit) {
    Text(t("Per un maglione, uno scialle o quello che vuoi: segui il tuo schema, io ti dico il colore di ogni riga.", "For a jumper, a shawl or anything you like: follow your pattern, I tell you the colour of each row."))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftField(form.customStitches, { onForm(form.copy(customStitches = it, sample = "")) }, t("Punti per riga", "Stitches per row"), Modifier.weight(1f))
        SoftField(form.customRows, { onForm(form.copy(customRows = it)) }, t("Righe in tutto", "Rows in all"), Modifier.weight(1f))
    }
    RowsStepper(form, onForm)
    Muted(t("Se i punti cambiano da una riga all'altra scrivi una via di mezzo: serve solo a stimare la lana. Quando finiscono le righe, i giorni che avanzano restano fuori.", "If the stitches change from row to row, write something in between: it's only for estimating the yarn. When the rows run out, any days left over stay outside."))
}

/** Coperta, sciarpa, cappellino o schema proprio, disegnati con i colori scelti. */
@Composable
fun ModelCards(chosen: Model, colors: List<Int>, onChoose: (Model) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Model.entries.forEach { model -> ModelCard(model, model == chosen, colors) { onChoose(model) } }
    }
}

@Composable
private fun ModelCard(model: Model, chosen: Boolean, colors: List<Int>, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    val sample = remember(colors) { List(18) { i -> listOf(colors.getOrElse(i % colors.size.coerceAtLeast(1)) { 0 }) } }
    val tints = BlanketTints(scheme.surfaceVariant, scheme.primary)
    Column(
        Modifier.width(140.dp).clip(shape).background(if (chosen) scheme.primaryContainer else scheme.surfaceContainerLow)
            .then(if (chosen) Modifier.stitched(scheme.primary) else Modifier)
            .selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val width = when (model) {
            Model.BLANKET -> 80.dp
            Model.SCARF -> 28.dp
            Model.HAT -> 92.dp
            Model.CUSTOM -> 100.dp
        }
        Box(
            Modifier.size(width, 96.dp).drawWithCache {
                val painter = BlanketPainter(
                    Rect(Offset.Zero, size), density, sample, emptyList(), BlanketSpec(50, 1, model = model), tints, sweater = model == Model.CUSTOM,
                )
                onDrawBehind { painter.draw(this) }
            },
        )
        Text(model.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SizeCard(size: SizeProposal, spec: BlanketSpec, chosen: Boolean, onClick: () -> Unit) {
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
        val sized = spec.copy(widthCm = size.widthCm, rowsPerDay = size.rowsPerDay, squareCm = size.squareCm)
        Muted(if (spec.pattern == Pattern.SQUARES) t("Quadrati da ${size.squareCm} cm", "Squares of ${size.squareCm} cm") else "${Texts.capitalize(Texts.pieces(sized, 1))} ${Texts.every(spec)}")
        Muted(t("${sized.stitches} punti", "${sized.stitches} stitches"))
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
            t("${Texts.balls(yarn.balls)} in ${if (used.size == 1) "un colore" else "${used.size} colori"}", "${Texts.balls(yarn.balls)} in ${if (used.size == 1) "one colour" else "${used.size} colours"}"),
            Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
        )
        val toBuy = used.sumOf { view.stashOf(it).toBuy }
        if (view.stash.values.any { it > 0 }) {
            Text(
                if (toBuy == 0) t("Hai tutto quello che serve.", "You have everything you need.") else t("Te ne mancano $toBuy.", "You still need $toBuy."),
                Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
        }
    }
    if (missing) {
        Panel {
            Text(t("Per ora conto solo i giorni già passati", "For now I'm only counting the days that have passed"), style = MaterialTheme.typography.titleMedium)
            if (progress != null) {
                Text(t("Sto sfogliando gli anni passati per immaginare gli altri.", "I'm leafing through past years to imagine the others."))
                LinearProgressIndicator(
                    { progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                )
            } else {
                Text(t("Per immaginare gli altri mi servono gli anni passati.", "To imagine the others I need the past years."))
                SoftButton(t("Sfoglia gli anni passati", "Leaf through past years"), onClick = onNeedHistory)
            }
        }
    }
    if (used.isNotEmpty()) {
        Panel { yarn.bands.filter { it.balls > 0 || it.occasional }.forEach { BandRow(it, view, names[it.band], onStash) }
            Muted(t("Con + e − segna i gomitoli che hai comprato per questo lavoro, anche quelli già finiti.", "Use + and − to count the balls you've bought for this project, finished ones included."))
        }
        SoftButton(t("Condividi la lista della spesa", "Share the shopping list"), Modifier.fillMaxWidth()) { share(context, shoppingList(view, yarn)) }
    }
    Tucked(t("Come ho fatto i conti", "How I worked it out")) {
        Muted(
            buildString {
                if (yarn.years.isNotEmpty()) {
                    append(t("Per i giorni che devono arrivare guardo gli anni dal ${yarn.years.first()} al ${yarn.years.last()}: ", "For the days still to come I look at the years from ${yarn.years.first()} to ${yarn.years.last()}: "))
                    append(t("con questi gomitoli saresti a posto otto volte su dieci. ", "with this much yarn you'd have been fine eight times out of ten. "))
                }
                append(t("Ci ho messo un 10% in più per sicurezza e le codine dei cambi di colore. Bordi e frange non sono compresi.", "I added 10% to be safe, plus the tails for colour changes. Borders and fringes aren't included."))
            },
        )
        yarn.bands.filter { it.balls > 0 }.forEach {
            Muted(t("${Texts.capitalize(names[it.band])}: circa ${Texts.pieces(view.blanket, it.expectedDays.roundToInt())}, ${it.expectedMetres.roundToInt()} metri", "${Texts.capitalize(names[it.band])}: about ${Texts.pieces(view.blanket, it.expectedDays.roundToInt())}, ${it.expectedMetres.roundToInt()} metres"))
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
            Text(if (band.balls > 0) Texts.balls(band.balls) else t("Forse uno", "Maybe one"), style = MaterialTheme.typography.titleMedium)
            Muted(t("di $name", "of $name") + view.shades[color]?.let { ", ${it.shade}" }.orEmpty())
            if (band.balls == 0) Muted(t("Serve solo in certi anni: aspetta a comprarlo.", "Only needed some years: wait before buying it."))
            else if (stash.owned > 0) Muted(if (stash.toBuy == 0) t("Ne hai abbastanza", "You have enough") else t("Te ne mancano ${stash.toBuy}", "You still need ${stash.toBuy}"))
        }
        Stepper(stash.owned, t("gomitoli di $name", "balls of $name"), 0..999) { onStash(color, it) }
    }
}

fun shoppingList(view: CalendarView, yarn: YarnEstimate): String = buildString {
    val spec = view.blanket
    val definition = view.scale?.definition ?: return@buildString
    appendLine(t("Lana per ${view.calendar.name}, ${spec.model.label.lowercase()} di ${Texts.total(spec, view.units.size)}", "Yarn for ${view.calendar.name}, ${spec.model.label.lowercase()}, ${Texts.total(spec, view.units.size)}"))
    view.shades.values.firstOrNull()?.let { appendLine("${it.lineName}: ${it.url}") }
    appendLine(t("Filato ${spec.weight.label.lowercase()}, ${spec.technique.label.lowercase()}, gomitoli da ${spec.ballMetres} m", "${Texts.capitalize(spec.weight.label.lowercase())} yarn, ${spec.technique.label.lowercase()}, balls of ${spec.ballMetres} m"))
    appendLine()
    val missing = yarn.bands.associateWith { view.stashOf(it).toBuy }.filterValues { it > 0 }
    if (missing.isEmpty()) appendLine(t("C'è già tutto in casa!", "You already have it all at home!"))
    missing.forEach { (it, count) ->
        val color = definition.colors[it.band]
        val shade = view.shades[color]?.let { chosen -> "${chosen.shade}, " }.orEmpty()
        appendLine("$count × ${view.scale.names[it.band]}, $shade${Palette.toHex(color)}")
    }
    append(t("Totale: ${Texts.balls(missing.values.sum())}, margine del ${(YarnEstimator.MARGIN * 100).roundToInt()}% compreso", "Total: ${Texts.balls(missing.values.sum())}, including a ${(YarnEstimator.MARGIN * 100).roundToInt()}% margin"))
    if (yarn.missingDays > 0) append(t(". Mancano ${yarn.missingDays} giorni non stimati", ". ${yarn.missingDays} days not estimated yet"))
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, t("Condividi la lista", "Share the list")))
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
