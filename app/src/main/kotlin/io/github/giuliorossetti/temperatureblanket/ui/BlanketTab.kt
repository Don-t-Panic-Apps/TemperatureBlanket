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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.giuliorossetti.temperatureblanket.R
import io.github.giuliorossetti.temperatureblanket.core.Palette
import io.github.giuliorossetti.temperatureblanket.core.YarnEstimate
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.data.DayView
import java.time.LocalDate
import kotlin.math.roundToInt

/** Quante righe mostrare da vicino. */
private const val CLOSE_UP = 10

@Composable
fun ColumnScope.BlanketTab(
    view: CalendarView,
    yarn: YarnEstimate?,
    onNeedHistory: () -> Unit,
    onMark: (LocalDate, Boolean) -> Unit,
    onSelect: (LocalDate) -> Unit,
) {
    var imagine by rememberSaveable { mutableStateOf(false) }
    val done = remember(view) { view.calendar.period.dates().map { view.days[it]?.color }.toList() }
    val sample = yarn?.sample.orEmpty()
    val imagined = remember(view, sample, imagine) {
        val colors = view.scale?.definition?.colors.orEmpty()
        if (!imagine) emptyList() else view.calendar.period.dates().map { sample[it]?.let(colors::getOrNull) }.toList()
    }
    val last = view.rows.lastOrNull()
    val spec = view.blanket
    BlanketOnNeedles(
        done, imagined,
        // Proporzioni reali, entro limiti che lasciano leggibile anche una sciarpa.
        ratio = (spec.widthCm / spec.lengthCm(view.calendar.period.days)).toFloat().coerceIn(0.62f, 1.5f),
        description = "Anteprima della coperta: ${view.rows.size} giorni colorati su ${view.calendar.period.days}" +
            (last?.let { ", fino al ${Texts.date(it.date)}" } ?: ""),
    )
    Column {
        Text(
            if (last == null) "Ferri pronti, si comincia presto"
            else "${view.rows.size} giorni su ${view.calendar.period.days}",
            style = MaterialTheme.typography.titleLarge,
        )
        Muted(
            if (last == null) "Il primo colore arriva quando un giorno del periodo è trascorso."
            else "Fino al ${Texts.date(last.date)}: ${spec.widthCm} × ${spec.lengthCm(view.rows.size.toLong()).roundToInt()} cm.",
        )
    }
    if (view.rows.size < view.calendar.period.days) {
        FilterChip(
            imagine,
            onClick = {
                imagine = !imagine
                if (imagine && sample.isEmpty()) onNeedHistory()
            },
            label = { Text("Immagina il resto") },
        )
        if (imagine) {
            Muted(
                yarn?.years?.lastOrNull()?.takeIf { sample.isNotEmpty() }?.let { "I giorni mancanti hanno i colori del $it." }
                    ?: "Servono i dati degli anni passati: li sto raccogliendo.",
            )
        }
    }
    view.nextRow?.let { NextRow(view, it, onMark) }
    if (view.rows.isNotEmpty()) {
        Section("Ultime righe") {
            view.rows.takeLast(CLOSE_UP).reversed().forEach { KnittedRow(it) { onSelect(it.date) } }
        }
    }
}

@Composable
private fun NextRow(view: CalendarView, day: DayView, onMark: (LocalDate, Boolean) -> Unit) {
    val color = day.color ?: return
    val band = day.band ?: return
    val left = view.rows.count { !it.marked }
    Section(if (left == 1) "Una riga da lavorare" else "Prossima da lavorare") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            YarnBall(color, "${band + 1}", Modifier.size(84.dp))
            Column {
                Text(Texts.longDate(day.date), style = MaterialTheme.typography.titleMedium)
                val rows = view.blanket.rowsPerDay
                Text("${if (rows == 1) "1 riga" else "$rows righe"} con il colore ${band + 1}, ${Texts.temperature(day.value ?: 0.0)}")
                view.shades[color]?.let { Text("${it.lineName}, ${it.shade}", style = MaterialTheme.typography.titleSmall) }
                HexCode(color)
            }
        }
        Button({ onMark(day.date, true) }, Modifier.fillMaxWidth()) { Text("Segna come fatta") }
        if (left > 1) Muted("$left giorni ancora da lavorare. Se sei più avanti, tocca un giorno e segna tutto fino a lì.")
    }
}

/** Il codice del colore, copiabile per cercare il filato. */
@Composable
fun HexCode(color: Int) {
    val context = LocalContext.current
    val hex = Palette.toHex(color)
    TextButton(
        {
            context.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Codice colore", hex))
        },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
    ) { Text("Copia $hex") }
}

@Composable
private fun KnittedRow(day: DayView, onClick: () -> Unit) {
    val color = day.color ?: return
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Apri il giorno", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.widthIn(min = 72.dp)) {
            Text(Texts.shortDate(day.date), style = MaterialTheme.typography.labelLarge)
            Muted(Texts.temperature(day.value ?: 0.0))
        }
        Box(
            Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(8.dp)).background(Color(color)).knitted(20.dp),
            contentAlignment = Alignment.CenterEnd,
        ) { if (day.marked) DoneMark(Modifier.padding(end = 8.dp)) }
        Text("${(day.band ?: 0) + 1}", Modifier.widthIn(min = 20.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun DoneMark(modifier: Modifier = Modifier) = Icon(
    painterResource(R.drawable.ic_check), contentDescription = "Fatta",
    modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface).padding(3.dp),
    tint = MaterialTheme.colorScheme.onSurface,
)
