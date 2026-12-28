package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import io.github.giuliorossetti.temperatureblanket.R
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.data.Monitoring
import io.github.giuliorossetti.temperatureblanket.data.ResolvedScale
import io.github.giuliorossetti.temperatureblanket.sync.SyncProgress
import io.github.giuliorossetti.temperatureblanket.sync.SyncState
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CalendarViewModel(private val container: AppContainer, private val id: Long) : ViewModel() {
    private val repository = container.repository
    private val sharing = SharingStarted.WhileSubscribed(5_000)

    val view = repository.observe(id).stateIn(viewModelScope, sharing, null)
    val sync = container.scheduler.observe(id).stateIn(viewModelScope, sharing, SyncState.IDLE)
    val progress = container.engine.progress.map { it?.takeIf { p -> p.calendarId == id } }
        .stateIn(viewModelScope, sharing, null)

    fun refresh() = container.scheduler.syncNow(id, force = true)

    fun setAggregate(aggregate: Aggregate) {
        viewModelScope.launch { repository.setAggregate(id, aggregate) }
    }

    fun setMarked(date: LocalDate, marked: Boolean) {
        viewModelScope.launch { repository.setMarked(id, date, marked) }
    }

    fun setMonitoring(active: Boolean) {
        viewModelScope.launch {
            repository.setMonitoring(id, active)
            if (active) {
                container.scheduler.ensurePeriodic()
                container.scheduler.syncNow(id, force = false)
            } else {
                container.scheduler.cancel(id)
                if (!repository.hasActive()) container.scheduler.cancelPeriodic()
            }
        }
    }

    fun markSeen() {
        viewModelScope.launch { repository.markSeen(id) }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            container.scheduler.cancel(id)
            repository.delete(id)
            if (!repository.hasActive()) container.scheduler.cancelPeriodic()
            onDeleted()
        }
    }
}

@Composable
fun CalendarScreen(container: AppContainer, calendarId: Long, onBack: () -> Unit, onEditScale: () -> Unit) {
    val model = viewModel(key = "calendar-$calendarId") { CalendarViewModel(container, calendarId) }
    val current by model.view.collectAsStateWithLifecycle()
    val sync by model.sync.collectAsStateWithLifecycle()
    val progress by model.progress.collectAsStateWithLifecycle()
    val now by rememberNow(container.clock)
    var selected by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            BackBar(current?.calendar?.name.orEmpty(), onBack) {
                ActionIcon(R.drawable.ic_refresh, "Aggiorna ora", enabled = sync != SyncState.RUNNING) { model.refresh() }
                CalendarMenu(current?.calendar?.monitoring, model::setMonitoring, onEditScale) { confirmDelete = true }
            }
        },
    ) { padding ->
        val view = current ?: return@Scaffold
        Box(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 600.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (view.unseen.isNotEmpty()) UnseenBanner(view.unseen, model::markSeen)
                if (view.calendar.candidateScaleId != null) {
                    Panel(color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text("C'è una nuova scala da confermare. I colori attuali non sono cambiati.")
                        OutlinedButton(onEditScale) { Text("Vedi l'anteprima") }
                    }
                }
                Month(view, now) { selected = it }
                StatusPanel(view, sync, progress, container.notifier.isAllowed())
                Section("Temperatura del giorno") {
                    Choices(Aggregate.entries, view.calendar.aggregate, Texts::aggregate, model::setAggregate)
                }
                Section("Simboli") { Symbols() }
            }
        }
        selected?.let { date ->
            DayDetail(view, date, now, onMark = { model.setMarked(date, it) }) { selected = null }
        }
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("Eliminare il calendario?") },
                text = { Text("Colori e marcature di “${view.calendar.name}” andranno persi. Per fermare solo gli aggiornamenti, interrompi il monitoraggio.") },
                confirmButton = { TextButton({ model.delete(onBack) }) { Text("Elimina") } },
                dismissButton = { TextButton({ confirmDelete = false }) { Text("Annulla") } },
            )
        }
    }
}

@Composable
private fun CalendarMenu(
    monitoring: Monitoring?,
    onMonitoring: (Boolean) -> Unit,
    onEditScale: () -> Unit,
    onDelete: () -> Unit,
) = Box {
    var open by remember { mutableStateOf(false) }
    ActionIcon(R.drawable.ic_more, "Altre azioni") { open = true }
    DropdownMenu(open, { open = false }) {
        @Composable
        fun entry(label: String, action: () -> Unit) = DropdownMenuItem(
            text = { Text(label) },
            onClick = {
                open = false
                action()
            },
        )
        entry("Modifica scala", onEditScale)
        when (monitoring) {
            Monitoring.ACTIVE -> entry("Interrompi monitoraggio") { onMonitoring(false) }
            Monitoring.STOPPED -> entry("Riprendi monitoraggio") { onMonitoring(true) }
            Monitoring.COMPLETED, null -> Unit
        }
        entry("Elimina calendario", onDelete)
    }
}

@Composable
private fun UnseenBanner(dates: List<LocalDate>, onSeen: () -> Unit) = Panel(color = MaterialTheme.colorScheme.primaryContainer) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (dates.size == 1) "Nuovo colore per il ${Texts.date(dates.single())}" else "${dates.size} nuovi giorni colorati",
            Modifier.weight(1f),
        )
        TextButton(onSeen) { Text("Visto") }
    }
}

@Composable
private fun StatusPanel(view: CalendarView, sync: SyncState, progress: SyncProgress?, notifications: Boolean) = Panel {
    Text(
        when (view.calendar.monitoring) {
            Monitoring.ACTIVE -> "Monitoraggio attivo"
            Monitoring.STOPPED -> "Monitoraggio interrotto"
            Monitoring.COMPLETED -> "Calendario completato"
        },
        style = MaterialTheme.typography.titleMedium,
    )
    if (progress != null) {
        Text(if (progress.total > 1) "${progress.label}: ${progress.done + 1} di ${progress.total}" else progress.label)
        LinearProgressIndicator({ progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth())
    } else if (sync == SyncState.WAITING) {
        Text("Aggiornamento in coda: parte appena c'è rete.")
    }
    Muted("Ultima sincronizzazione: ${view.calendar.lastSyncAt?.let(Texts::time) ?: "mai"}")
    view.calendar.lastProblem?.let {
        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }
    Muted("Località: ${listOfNotNull(view.location.name, view.location.area, view.location.country).joinToString(", ")}. Fuso ${view.location.zoneId}.")
    if (!notifications && view.calendar.monitoring == Monitoring.ACTIVE) {
        Muted("Notifiche disattivate: i nuovi colori vengono segnalati qui.")
    }
}

@Composable
private fun Month(view: CalendarView, now: Instant, onSelect: (LocalDate) -> Unit) {
    val first = YearMonth.from(view.calendar.startDate)
    val last = YearMonth.from(view.calendar.endDate)
    val today = now.atZone(view.location.zone).toLocalDate()
    val count = ChronoUnit.MONTHS.between(first, last).toInt() + 1
    val initial = ChronoUnit.MONTHS.between(first, YearMonth.from(today)).coerceIn(0, count - 1L).toInt()
    val pager = rememberPagerState(initial) { count }
    val scope = rememberCoroutineScope()
    val month = first.plusMonths(pager.currentPage.toLong())

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(R.drawable.ic_previous, "Mese precedente", pager.currentPage > 0) {
                scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
            }
            Text(
                Texts.month(month), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            )
            ActionIcon(R.drawable.ic_next, "Mese successivo", pager.currentPage < count - 1) {
                scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }
        }
        Row {
            Texts.weekdays.forEach {
                Text(
                    it, Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalPager(pager, verticalAlignment = Alignment.Top) { page ->
            MonthGrid(first.plusMonths(page.toLong()), view, today, now, onSelect)
        }
        val reference = if (YearMonth.from(today) == month) today else month.atDay(15)
        view.scale?.let { Legend(it, reference) }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, view: CalendarView, today: LocalDate, now: Instant, onSelect: (LocalDate) -> Unit) {
    val offset = month.atDay(1).dayOfWeek.value - 1
    // Con caratteri grandi le celle si allungano, così numero, fascia e marcatura non si sovrappongono.
    val cell = Modifier.aspectRatio(1f / LocalDensity.current.fontScale.coerceIn(1f, 2f))
    // Sempre sei settimane: l'altezza non cambia sfogliando i mesi.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (week in 0 until 6) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (weekday in 0 until 7) {
                    val day = week * 7 + weekday - offset + 1
                    if (day in 1..month.lengthOfMonth()) {
                        val date = month.atDay(day)
                        DayCell(view, date, view.stateOf(date, now), date == today, Modifier.weight(1f).then(cell)) { onSelect(date) }
                    } else {
                        Spacer(Modifier.weight(1f).then(cell))
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    view: CalendarView,
    date: LocalDate,
    state: DayState,
    isToday: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val day = view.days[date]
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val color = day?.color?.takeIf { state == DayState.PROVISIONAL || state == DayState.CONSOLIDATED }
    val background = when {
        color != null -> Color(color)
        state == DayState.ERROR -> scheme.errorContainer
        state == DayState.PENDING || state == DayState.INCOMPLETE -> scheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    val foreground = when {
        color != null -> contentColor(color)
        state == DayState.ERROR -> scheme.onErrorContainer
        state == DayState.OUTSIDE -> scheme.outline
        else -> scheme.onSurfaceVariant
    }
    val border = when {
        isToday -> BorderStroke(2.dp, scheme.onSurface)
        state == DayState.FUTURE -> BorderStroke(1.dp, scheme.outlineVariant)
        else -> null
    }
    val stripes = scheme.outlineVariant
    val description = buildString {
        append(Texts.longDate(date)).append(". ").append(state.label)
        if (color != null && day.value != null && day.band != null && view.scale != null) {
            append(". ").append(Texts.temperature(day.value))
            append(", fascia ").append(day.band + 1).append(", ").append(Texts.band(view.scale.definition, day.band))
        }
        if (day?.marked == true) append(". Marcato")
    }
    Box(
        modifier.clip(shape).background(background)
            .drawBehind {
                if (state != DayState.INCOMPLETE) return@drawBehind
                val step = 8.dp.toPx()
                var x = -size.height
                while (x < size.width) {
                    drawLine(stripes, Offset(x, size.height), Offset(x + size.height, 0f), 2.dp.toPx())
                    x += step
                }
            }
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .then(if (state == DayState.OUTSIDE) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(3.dp),
    ) {
        Box(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            Text(
                date.dayOfMonth.toString(), Modifier.align(Alignment.TopStart), color = foreground,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
            )
            val symbol = if (color != null) "${state.symbol}${(day.band ?: 0) + 1}" else state.symbol
            Text(symbol, Modifier.align(Alignment.BottomEnd), color = foreground, style = MaterialTheme.typography.labelSmall)
            if (day?.marked == true) {
                Icon(
                    painterResource(R.drawable.ic_check), null,
                    Modifier.align(Alignment.BottomStart).size(16.dp).clip(CircleShape)
                        .background(foreground).padding(2.dp),
                    tint = if (color != null) Color(color) else scheme.surface,
                )
            }
        }
    }
}

@Composable
fun Swatch(color: Int, label: String, modifier: Modifier = Modifier) = Box(
    modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(Color(color)),
    contentAlignment = Alignment.Center,
) { Text(label, color = contentColor(color), style = MaterialTheme.typography.labelMedium) }

/** Per i percentili le soglie in °C dipendono dal giorno: si mostrano quelle di [reference]. */
@Composable
fun Legend(scale: ResolvedScale, reference: LocalDate) {
    val definition = scale.definition
    val percentile = definition.type == ScaleType.SEASONAL_PERCENTILE
    val boundaries = scale.boundariesFor(reference)
    Panel {
        Text("Legenda", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        if (percentile) {
            Muted(
                if (boundaries == null) "Scala in calibrazione: le soglie in °C arrivano con lo storico."
                else "Soglie in °C per il ${Texts.dayMonth(reference)}",
            )
        }
        definition.colors.forEachIndexed { index, color ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Swatch(color, "${index + 1}")
                Text(Texts.band(definition, index), Modifier.weight(1f))
                if (percentile && boundaries != null) Text(Texts.celsiusBand(boundaries, index))
            }
        }
        Muted(scaleOrigin(scale))
    }
}

fun scaleOrigin(scale: ResolvedScale): String {
    val row = scale.scale
    val base = "Scala versione ${row.version}, ${Texts.date(row.createdAt.atZone(ZoneId.systemDefault()).toLocalDate())}"
    if (row.type == ScaleType.ABSOLUTE) return "$base."
    return "$base. Storico ${row.historyStart?.year}–${row.historyEnd?.year}, giorni entro ±${row.windowDays}" +
        (row.historySource?.let { ". Fonte: ${it.label}." } ?: ".")
}

@Composable
private fun Symbols() {
    val rows = listOf(
        "3" to "Fascia del colore, dato consolidato",
        "~3" to "Fascia del colore, dato provvisorio",
        DayState.PENDING.symbol to DayState.PENDING.label,
        DayState.INCOMPLETE.symbol to "Dati incompleti, sfondo a righe",
        DayState.ERROR.symbol to DayState.ERROR.label,
        "✓" to "Marcato da te",
    )
    rows.forEach { (symbol, label) ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(symbol, Modifier.widthIn(min = 28.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
    }
    Muted("Un bordo sottile indica un giorno futuro, uno spesso indica oggi.")
}

@Composable
fun MarkButton(marked: Boolean, enabled: Boolean, onMark: (Boolean) -> Unit) {
    if (marked) {
        OutlinedButton({ onMark(false) }, Modifier.fillMaxWidth()) { Text("Togli la marcatura") }
    } else {
        Button({ onMark(true) }, Modifier.fillMaxWidth(), enabled = enabled) { Text("Marca questo giorno") }
    }
}
