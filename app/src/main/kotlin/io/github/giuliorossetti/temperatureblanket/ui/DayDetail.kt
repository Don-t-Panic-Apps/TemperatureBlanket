package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.Cadence
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.data.DayView
import java.time.Instant
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayDetail(
    view: CalendarView,
    date: LocalDate,
    now: Instant,
    onMark: (Boolean) -> Unit,
    onMarkThrough: () -> Unit,
    memory: @Composable () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(onDismiss, sheetState = sheet) {
        DayDetailContent(view, date, now, onMark, onMarkThrough, memory)
    }
}

@Composable
fun DayDetailContent(
    view: CalendarView,
    date: LocalDate,
    now: Instant,
    onMark: (Boolean) -> Unit,
    onMarkThrough: () -> Unit,
    memory: @Composable () -> Unit = {},
) {
    val state = view.stateOf(date, now)
    val day = view.days[date]
    // La riga a cui il giorno appartiene: lui stesso, oppure la sua settimana quando è completa.
    val row = view.rowAt(date)
    val weekly = view.blanket.cadence == Cadence.WEEK
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(Texts.longDate(date), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        if (day?.band != null && day.value != null) BandHeader(view, day, day.band, day.value)
        if (weekly && day?.band != null) {
            val names = view.scale?.names.orEmpty()
            Panel {
                Text(t("La sua settimana", "Its week"), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (row?.value == null) t("Il colore arriva quando la settimana è completa.", "The colour arrives when the week is complete.")
                    else t("${Texts.capitalize(row.bands.joinToString(t(" e ", " and ")) { names[it] })}, in media ${Texts.degrees(row.value)}.", "${Texts.capitalize(row.bands.joinToString(" and ") { names[it] })}, ${Texts.degrees(row.value)} on average."),
                )
            }
        }
        Column {
            Text(state.label, style = MaterialTheme.typography.titleSmall)
            Muted(Texts.explain(view, date, state, now))
        }
        if (row != null) MarkButton(Texts.done(view.blanket), row.marked, onMark)
        if (row != null && view.rows.any { it.date < row.date && !it.marked }) {
            SoftButton(t("Fatte tutte fino a qui", "All done up to here"), Modifier.fillMaxWidth(), onClick = onMarkThrough)
        }
        memory()
        if (day?.statistics != null) Tucked(t("Per i curiosi", "For the curious")) { Facts(view, day) }
    }
}

@Composable
private fun BandHeader(view: CalendarView, day: DayView, band: Int, value: Double) {
    val scale = view.scale ?: return
    val color = scale.definition.colors[band]
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (day.colors.size > 1) Column { day.colors.forEach { YarnBall(it, "", Modifier.size(60.dp)) } }
        else YarnBall(color, "", Modifier.size(104.dp))
        Column {
            Text(Texts.capitalize(day.bands.joinToString(t(" e ", " and ")) { scale.names[it] }), style = MaterialTheme.typography.headlineMedium)
            Text(
                if (scale.definition.type == ScaleType.SEASONAL_PERCENTILE) "${Texts.degrees(value)}, ${Texts.warmth(scale.definition, band)}"
                else Texts.degrees(value),
            )
            day.colors.forEach { strand -> view.shades[strand]?.let { Muted("${it.lineName}, ${it.shade}") } }
        }
    }
}

@Composable
private fun Facts(view: CalendarView, day: DayView) {
    val statistics = day.statistics?.values
    if (statistics != null) {
        val scale = view.scale
        if (scale != null && day.band != null) {
            val limits = scale.boundariesFor(day.date)
            Fact(t("Fascia ${day.band + 1}", "Colour number ${day.band + 1}"), if (limits == null) Texts.band(scale.definition, day.band) else Texts.celsiusBand(limits, day.band))
            if (scale.definition.type == ScaleType.SEASONAL_PERCENTILE) Fact("Percentile", Texts.band(scale.definition, day.band))
            HexCode(scale.definition.colors[day.band])
        }
        for (aggregate in Aggregate.entries) {
            val chosen = if (aggregate == view.calendar.aggregate) t(" (in uso)", " (in use)") else ""
            Fact(Texts.aggregate(aggregate) + chosen, Texts.temperature(statistics.value(aggregate)))
        }
        Fact(t("Minima e massima", "Lowest and highest"), "${Texts.temperature(statistics.min)}, ${Texts.temperature(statistics.max)}")
        Fact(t("Primo e terzo quartile", "First and third quartile"), "${Texts.temperature(statistics.q1)}, ${Texts.temperature(statistics.q3)}")
        Fact(t("Ore utilizzate", "Hours used"), t("${statistics.validHours} di ${statistics.expectedHours}", "${statistics.validHours} of ${statistics.expectedHours}"))
    }
    val acquisition = day.acquisition ?: return
    if (acquisition.source != null) {
        HorizontalDivider()
        Fact(t("Fonte", "Source"), acquisition.source.label)
        if (acquisition.revision > 0) Fact(t("Versione del dato", "Data version"), "${acquisition.revision}")
        acquisition.fetchedAt?.let { Fact(t("Acquisito", "Received"), Texts.time(it)) }
        day.superseded?.let {
            Fact(t("Valore provvisorio sostituito", "Earlier value, now replaced"), Texts.temperature(it.values.value(view.calendar.aggregate)))
        }
    }
}

@Composable
private fun Fact(label: String, value: String) = Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
    Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, Modifier.weight(1f), textAlign = TextAlign.End)
}
