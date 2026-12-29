package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.t
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.giuliorossetti.temperatureblanket.core.Cadence
import io.github.giuliorossetti.temperatureblanket.core.Model
import io.github.giuliorossetti.temperatureblanket.core.Palette
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.YarnEstimate
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.data.DayView
import java.time.LocalDate

/** Quanti giorni mostrare da vicino. */
private const val CLOSE_UP = 7

@Composable
fun ColumnScope.BlanketTab(
    view: CalendarView,
    yarn: YarnEstimate?,
    onNeedHistory: () -> Unit,
    onMark: (LocalDate, Boolean) -> Unit,
    onSelect: (LocalDate) -> Unit,
    onWork: () -> Unit,
) {
    var imagine by rememberSaveable { mutableStateOf(false) }
    val done = remember(view) { view.unitColors }
    val sample = yarn?.sample.orEmpty()
    val imagined = remember(view, sample, imagine) {
        val colors = view.scale?.definition?.colors.orEmpty()
        if (!imagine) emptyList() else view.units.map { unit -> sample[unit.end]?.mapNotNull(colors::getOrNull) }
    }
    val last = view.rows.lastOrNull()
    val spec = view.blanket
    val units = view.units.size

    Companion(view, onMark, onWork)
    yarn?.let { LowYarn(view, it) }
    Blanket(
        done, imagined, spec,
        description = t("Anteprima, ${spec.model.label.lowercase()}: ${Texts.units(spec, view.rows.size)} su $units", "Preview, ${spec.model.label.lowercase()}: ${Texts.units(spec, view.rows.size)} of $units") +
            (last?.let { t(", fino al ${Texts.date(it.date)}", ", up to ${Texts.date(it.date)}") } ?: ""),
    )
    if (last != null) {
        Text(
            when {
                view.rows.size == units -> t("Eccolo, tutto intero: ${Texts.total(spec, units)}.", "Here it is, all of it: ${Texts.total(spec, units)}.")
                spec.model == Model.CUSTOM -> t("Hai i colori di ${Texts.total(spec, view.rows.size)} su ${Texts.total(spec, units)}.", "You have the colours for ${Texts.total(spec, view.rows.size)} out of ${Texts.total(spec, units)}.")
                spec.pattern == Pattern.SQUARES -> t("${view.rows.size} quadrati su $units. Alla fine misurerà ${Texts.size(spec, units)}.", "${view.rows.size} squares out of $units. It will end up ${Texts.size(spec, units)}.")
                else -> t("Con i colori arrivati fin qui misurerebbe ${Texts.size(spec, view.rows.size)}, alla fine ${Texts.size(spec, units)}.", "With the colours so far it would measure ${Texts.size(spec, view.rows.size)}, and ${Texts.size(spec, units)} at the end.")
            },
        )
    }
    if (view.rows.size < units) {
        SoftButton(if (imagine) t("Torna a oggi", "Back to today") else t("Immagina come sarà", "Imagine it finished"), Modifier.fillMaxWidth()) {
            imagine = !imagine
            if (imagine && sample.isEmpty()) onNeedHistory()
        }
        if (imagine) {
            Muted(
                yarn?.years?.lastOrNull()?.takeIf { sample.isNotEmpty() }?.let { t("Il resto ha i colori del $it, tanto per sognare un po'.", "The rest wears the colours of $it, just to dream a little.") }
                    ?: t("Sto sfogliando gli anni passati, un momento.", "Leafing through past years, one moment."),
            )
        }
    }
    if (view.rows.isNotEmpty()) {
        Section(t("Gli ultimi giorni", "The last few days")) {
            view.rows.takeLast(CLOSE_UP).reversed().forEach { KnittedRow(it, view) { onSelect(it.date) } }
        }
    }
}

/** La pecorella e quello che c'è da fare adesso. */
@Composable
private fun Companion(view: CalendarView, onMark: (LocalDate, Boolean) -> Unit, onWork: () -> Unit) {
    val next = view.nextRow
    val color = (next ?: view.rows.lastOrNull())?.colors?.lastOrNull()?.let(::Color) ?: MaterialTheme.colorScheme.primary
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Sheep(color, Modifier.width(116.dp), hop = view.rows.count { it.marked })
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (next != null) NextRow(view, next) else Resting(view)
            }
        }
    }
    if (next != null) {
        BigButton(Texts.done(view.blanket)) { onMark(next.date, true) }
        SoftButton(t("Mi metto a lavorare", "Let's get stitching"), Modifier.fillMaxWidth(), onClick = onWork)
        val left = view.rows.count { !it.marked }
        Muted("${Texts.position(view, next.date, next.date)}, ${Texts.stitches(view.blanket)}.")
        if (left > 1) Muted(t("Ne hai $left che ti aspettano, con calma. Se sei più avanti, tocca un giorno e segna tutto fino a lì.", "$left are waiting for you, no rush. If you're further ahead, tap a day and tick off everything up to there."))
    }
}

@Composable
private fun NextRow(view: CalendarView, day: DayView) {
    val names = view.scale?.names ?: return
    Muted(Texts.span(view, day.date))
    Text(Texts.capitalize(day.bands.joinToString(t(" e ", " and ")) { names[it] }), style = MaterialTheme.typography.headlineSmall)
    Text("${Texts.degrees(day.value ?: 0.0)}, ${Texts.pieces(view.blanket, 1)}" + if (day.bands.size > 1) t(" per colore", " per colour") else "")
    day.colors.mapNotNull { view.shades[it]?.shade }.takeIf { it.isNotEmpty() }?.let { Muted(t("Filato ${it.joinToString(t(" e ", " and "))}", "Yarn ${it.joinToString(" and ")}")) }
}

/** Avvisa finché si fa ancora in tempo a trovare lo stesso bagno di colore. */
@Composable
private fun LowYarn(view: CalendarView, yarn: YarnEstimate) {
    val names = view.scale?.names ?: return
    yarn.bands.forEach { band ->
        val stash = view.stashOf(band)
        if (!stash.low) return@forEach
        Panel(color = MaterialTheme.colorScheme.tertiaryContainer) {
            Text(t("Sta finendo: ${names[band.band]}", "Running low: ${names[band.band]}"), style = MaterialTheme.typography.titleMedium)
            Text(
                when (stash.daysLeft) {
                    0 -> t("Quello che hai in casa è agli sgoccioli.", "What you have at home is nearly gone.")
                    else -> t("Ti basta ancora per ${Texts.pieces(view.blanket, stash.daysLeft)}.", "You still have enough for ${Texts.pieces(view.blanket, stash.daysLeft)}.")
                } + t(" Ricompralo finché trovi lo stesso bagno.", " Buy more while you can still find the same dye lot."),
            )
        }
    }
}

@Composable
private fun Resting(view: CalendarView) {
    val (title, text) = when {
        view.rows.isEmpty() -> t("Ferri pronti", "Needles ready") to t("Il primo colore arriva appena finisce il primo giorno.", "The first colour arrives as soon as the first day is over.")
        view.rows.size == view.units.size -> t("Finito, che meraviglia!", "Finished, how wonderful!") to t("Ogni filo è al suo posto.", "Every thread is in its place.")
        else -> t("Sei in pari", "You're all caught up") to t("Riposa pure le mani: il prossimo colore arriva ", "Rest your hands: the next colour arrives ") + if (view.blanket.cadence == Cadence.DAY) t("domani.", "tomorrow.") else t("a fine settimana.", "at the end of the week.")
    }
    Text(title, style = MaterialTheme.typography.headlineSmall)
    Text(text)
}

/** Il codice del colore, copiabile per cercare il filato. */
@Composable
fun HexCode(color: Int) {
    val context = LocalContext.current
    val hex = Palette.toHex(color)
    TextButton({
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(t("Codice colore", "Colour code"), hex))
    }) { Text(t("Copia il codice $hex", "Copy the code $hex")) }
}

@Composable
private fun KnittedRow(day: DayView, view: CalendarView, onClick: () -> Unit) {
    if (day.colors.isEmpty()) return
    val name = day.bands.mapNotNull { view.scale?.names?.getOrNull(it) }.joinToString(t(" e ", " and "))
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).clickable(role = Role.Button, onClickLabel = t("Apri il giorno", "Open the day"), onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = name + if (day.marked) t(", riga fatta", ", row done") else "" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.widthIn(min = 84.dp).padding(start = 4.dp)) {
            Text(if (view.blanket.cadence == Cadence.DAY) Texts.shortDate(day.date) else t("fino a ${Texts.shortDate(day.date)}", "up to ${Texts.shortDate(day.date)}"), style = MaterialTheme.typography.labelLarge)
            Muted(Texts.degrees(day.value ?: 0.0))
        }
        Box(
            Modifier.weight(1f).height(44.dp).clip(CircleShape).drawKnitOver(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Row(Modifier.fillMaxSize()) {
                day.colors.forEach { Spacer(Modifier.weight(1f).fillMaxHeight().background(Color(it))) }
            }
            if (day.marked) Heart(Modifier.padding(end = 12.dp))
        }
    }
}
