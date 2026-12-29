package io.github.giuliorossetti.temperatureblanket.ui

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
import io.github.giuliorossetti.temperatureblanket.core.Palette
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.YarnEstimate
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.data.DayView
import java.time.LocalDate
import kotlin.math.roundToInt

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
    val done = remember(view) { view.calendar.period.dates().map { view.days[it]?.colors?.ifEmpty { null } }.toList() }
    val sample = yarn?.sample.orEmpty()
    val imagined = remember(view, sample, imagine) {
        val colors = view.scale?.definition?.colors.orEmpty()
        if (!imagine) emptyList() else view.calendar.period.dates().map { day -> sample[day]?.mapNotNull(colors::getOrNull) }.toList()
    }
    val last = view.rows.lastOrNull()
    val spec = view.blanket
    val days = view.calendar.period.days

    Companion(view, onMark, onWork)
    yarn?.let { LowYarn(view, it) }
    Blanket(
        done, imagined, spec,
        description = "Anteprima della coperta: ${view.rows.size} giorni colorati su $days" +
            (last?.let { ", fino al ${Texts.date(it.date)}" } ?: ""),
    )
    if (last != null) {
        Text(
            if (spec.pattern == Pattern.SQUARES) "${view.rows.size} quadrati su $days. Finita sarà ${spec.columns * spec.squareCm} × ${spec.lengthCm(days).roundToInt()} cm."
            else if (view.rows.size.toLong() == days) "Eccola, tutta intera: ${spec.widthCm} × ${spec.lengthCm(days).roundToInt()} cm."
            else "Lavorata fin qui sarebbe lunga ${spec.lengthCm(view.rows.size.toLong()).roundToInt()} cm, larga ${spec.widthCm}.",
        )
    }
    if (view.rows.size < days) {
        SoftButton(if (imagine) "Torna a oggi" else "Immagina come sarà", Modifier.fillMaxWidth()) {
            imagine = !imagine
            if (imagine && sample.isEmpty()) onNeedHistory()
        }
        if (imagine) {
            Muted(
                yarn?.years?.lastOrNull()?.takeIf { sample.isNotEmpty() }?.let { "Il resto ha i colori del $it, tanto per sognare un po'." }
                    ?: "Sto sfogliando gli anni passati, un momento.",
            )
        }
    }
    if (view.rows.isNotEmpty()) {
        Section("Gli ultimi giorni") {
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
        SoftButton("Mi metto a lavorare", Modifier.fillMaxWidth(), onClick = onWork)
        val left = view.rows.count { !it.marked }
        if (left > 1) Muted("Ne hai $left che ti aspettano, con calma. Se sei più avanti, tocca un giorno e segna tutto fino a lì.")
    }
}

@Composable
private fun NextRow(view: CalendarView, day: DayView) {
    val names = view.scale?.names ?: return
    Muted(Texts.longDate(day.date))
    Text(Texts.capitalize(day.bands.joinToString(" e ") { names[it] }), style = MaterialTheme.typography.headlineSmall)
    Text("${Texts.degrees(day.value ?: 0.0)}, ${Texts.pieces(view.blanket, 1)}" + if (day.bands.size > 1) " per colore" else "")
    day.colors.mapNotNull { view.shades[it]?.shade }.takeIf { it.isNotEmpty() }?.let { Muted("Filato ${it.joinToString(" e ")}") }
}

/** Avvisa finché si fa ancora in tempo a trovare lo stesso bagno di colore. */
@Composable
private fun LowYarn(view: CalendarView, yarn: YarnEstimate) {
    val names = view.scale?.names ?: return
    yarn.bands.forEach { band ->
        val stash = view.stashOf(band)
        if (!stash.low) return@forEach
        Panel(color = MaterialTheme.colorScheme.tertiaryContainer) {
            Text("Sta finendo: ${names[band.band]}", style = MaterialTheme.typography.titleMedium)
            Text(
                when (stash.daysLeft) {
                    0 -> "Quello che hai in casa è agli sgoccioli."
                    1 -> "Ti basta ancora per un giorno di quel colore."
                    else -> "Ti basta ancora per ${stash.daysLeft} giorni di quel colore."
                } + " Ricompralo finché trovi lo stesso bagno.",
            )
        }
    }
}

@Composable
private fun Resting(view: CalendarView) {
    val (title, text) = when {
        view.rows.isEmpty() -> "Ferri pronti" to "Il primo colore arriva appena finisce il primo giorno."
        view.rows.size.toLong() == view.calendar.period.days -> "Finita, che meraviglia!" to "Un filo per ogni giorno, tutti al loro posto."
        else -> "Sei in pari" to "Riposa pure le mani: il prossimo colore arriva domani."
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
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Codice colore", hex))
    }) { Text("Copia il codice $hex") }
}

@Composable
private fun KnittedRow(day: DayView, view: CalendarView, onClick: () -> Unit) {
    if (day.colors.isEmpty()) return
    val name = day.bands.mapNotNull { view.scale?.names?.getOrNull(it) }.joinToString(" e ")
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Apri il giorno", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = name + if (day.marked) ", riga fatta" else "" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.widthIn(min = 84.dp).padding(start = 4.dp)) {
            Text(Texts.shortDate(day.date), style = MaterialTheme.typography.labelLarge)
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
