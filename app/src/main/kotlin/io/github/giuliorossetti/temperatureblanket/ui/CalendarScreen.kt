package io.github.giuliorossetti.temperatureblanket.ui

import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import io.github.giuliorossetti.temperatureblanket.R
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.LineMatch
import io.github.giuliorossetti.temperatureblanket.core.Palette
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
import io.github.giuliorossetti.temperatureblanket.core.ShadeMatch
import io.github.giuliorossetti.temperatureblanket.core.YarnEstimate
import io.github.giuliorossetti.temperatureblanket.core.YarnWeight
import io.github.giuliorossetti.temperatureblanket.core.t
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.data.Monitoring
import io.github.giuliorossetti.temperatureblanket.data.PhotoStore
import io.github.giuliorossetti.temperatureblanket.data.ResolvedScale
import io.github.giuliorossetti.temperatureblanket.data.YarnShadeEntity
import io.github.giuliorossetti.temperatureblanket.sync.SyncProgress
import io.github.giuliorossetti.temperatureblanket.sync.SyncState
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(private val container: AppContainer, private val id: Long) : ViewModel() {
    private val repository = container.repository
    private val sharing = SharingStarted.WhileSubscribed(5_000)

    val view = repository.observe(id).stateIn(viewModelScope, sharing, null)
    val sync = container.scheduler.observe(id).stateIn(viewModelScope, sharing, SyncState.IDLE)
    val progress = container.engine.progress.map { it?.takeIf { p -> p.calendarId == id } }
        .stateIn(viewModelScope, sharing, null)

    val yarn = repository.observeYarn(id).stateIn(viewModelScope, sharing, null)

    /** Misure in modifica; si salvano appena sono valide. */
    var form by mutableStateOf<BlanketForm?>(null)

    /** Filati dello spessore scelto, dal più vicino ai colori della coperta. */
    val lines: StateFlow<List<LineMatch>?> = combine(repository.observe(id), yarn) { view, yarn -> request(view, yarn) }
        .distinctUntilChanged()
        .mapLatest { (weight, colors) -> container.yarnCatalog().linesFor(colors, weight) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, sharing, null)

    private fun request(view: CalendarView?, yarn: YarnEstimate?): Pair<YarnWeight, List<Int>> {
        val colors = view?.scale?.definition?.colors.orEmpty()
        // Con una stima completa si ignorano i colori che non servono mai: più filati restano adatti.
        val needed = yarn?.takeIf { it.missingDays == 0 }?.bands?.filter { it.expectedDays > 0 }?.mapNotNull { colors.getOrNull(it.band) }
        return (view?.blanket?.weight ?: YarnWeight.ARAN) to (needed ?: colors).distinct()
    }

    fun useLine(match: LineMatch) {
        viewModelScope.launch {
            val colors = request(view.value, yarn.value).second
            // La coperta può essere cambiata mentre si sceglieva.
            if (colors.size != match.shades.size) return@launch
            repository.setLine(id, colors, match)
            form?.let { updateForm(it.copy(ballMetres = match.line.ballMetres.toString())) }
        }
    }

    suspend fun alternatives(shade: YarnShadeEntity): List<ShadeMatch> {
        val catalog = container.yarnCatalog()
        val line = catalog.lines.find { it.brand == shade.brand && it.name == shade.line } ?: return emptyList()
        return withContext(Dispatchers.Default) { catalog.closest(shade.color, line) }
    }

    fun setShade(color: Int, match: ShadeMatch) {
        viewModelScope.launch { repository.setShade(id, color, match) }
    }

    fun clearShades() {
        viewModelScope.launch { repository.clearShades(id) }
    }

    fun updateForm(changed: BlanketForm) {
        // Le tinte appartengono a un filato di un certo spessore: cambiandolo non valgono più.
        if (form != null && form?.weight != changed.weight) clearShades()
        form = changed
        val spec = changed.toSpec()
        if (spec.problem() == null) viewModelScope.launch { repository.setBlanket(id, spec) }
    }

    fun prepareEstimate() = container.scheduler.prepareEstimate(id)

    fun markThrough(date: LocalDate) {
        viewModelScope.launch { repository.markThrough(id, view.value?.unitAt(date)?.end ?: date) }
    }

    fun refresh() = container.scheduler.syncNow(id, force = true)

    fun setAggregate(aggregate: Aggregate) {
        viewModelScope.launch { repository.setAggregate(id, aggregate) }
    }

    val photos = container.photos
    private val noteJobs = HashMap<LocalDate, Job>()

    /** Aspetta che si smetta di scrivere, per non salvare a ogni lettera. */
    fun setNote(date: LocalDate, note: String) {
        noteJobs.remove(date)?.cancel()
        noteJobs[date] = viewModelScope.launch {
            delay(300)
            repository.setNote(id, date, note)
        }
    }

    fun addPhoto(date: LocalDate, uri: Uri) {
        viewModelScope.launch {
            val name = photos.add(uri) ?: return@launch
            repository.setPhoto(id, date, name)
            photos.prune(repository.photos())
        }
    }

    fun removePhoto(date: LocalDate) {
        viewModelScope.launch {
            repository.setPhoto(id, date, null)
            photos.prune(repository.photos())
        }
    }

    fun setStash(color: Int, balls: Int) {
        viewModelScope.launch { repository.setStash(id, color, balls) }
    }

    fun setPeriod(period: DateRange) {
        viewModelScope.launch {
            repository.setPeriod(id, period)
            container.scheduler.ensurePeriodic()
            container.scheduler.syncNow(id, force = false)
        }
    }

    fun shareImage() {
        val shown = view.value ?: return
        viewModelScope.launch { container.exporter.share(container.exporter.image(shown), "image/png", t("Il mio lavoro", "My project")) }
    }

    fun sharePattern() {
        val shown = view.value?.takeIf { it.scale != null } ?: return
        viewModelScope.launch {
            container.exporter.share(container.exporter.pattern(shown, yarn.value), "application/pdf", t("Il mio schema", "My pattern"))
        }
    }

    fun setMarked(dates: List<LocalDate>, marked: Boolean) {
        // Una riga settimanale si segna su tutti i suoi giorni, così resta fatta anche cambiando cadenza.
        val all = dates.flatMap { view.value?.unitAt(it)?.dates()?.toList() ?: listOf(it) }
        viewModelScope.launch { repository.setMarked(id, all, marked) }
    }

    fun setMarked(date: LocalDate, marked: Boolean) = setMarked(listOf(date), marked)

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
            photos.prune(repository.photos())
            if (!repository.hasActive()) container.scheduler.cancelPeriodic()
            onDeleted()
        }
    }
}

private enum class Tab(private val italian: String, private val english: String, @DrawableRes val icon: Int) {
    BLANKET("Lavoro", "Project", R.drawable.ic_blanket),
    CALENDAR("Diario", "Diary", R.drawable.ic_calendar),
    YARN("Cestino", "Basket", R.drawable.ic_yarn),
    ;

    val label: String get() = t(italian, english)
}

@Composable
fun CalendarScreen(container: AppContainer, calendarId: Long, onBack: () -> Unit, onEditScale: () -> Unit, onShades: () -> Unit, onWork: () -> Unit) {
    val model = viewModel(key = "calendar-$calendarId") { CalendarViewModel(container, calendarId) }
    val current by model.view.collectAsStateWithLifecycle()
    val sync by model.sync.collectAsStateWithLifecycle()
    val progress by model.progress.collectAsStateWithLifecycle()
    val yarn by model.yarn.collectAsStateWithLifecycle()
    val now by rememberNow(container.clock)
    var tab by rememberSaveable { mutableStateOf(Tab.BLANKET) }
    var selected by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var changingDates by rememberSaveable { mutableStateOf(false) }
    var showUpdates by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(current?.calendar?.id) { current?.let { if (model.form == null) model.form = BlanketForm(it.blanket) } }

    Scaffold(
        topBar = {
            BackBar(current?.calendar?.name.orEmpty(), onBack) {
                CalendarMenu(
                    current?.calendar?.monitoring, model::refresh, { showUpdates = true }, model::setMonitoring, onEditScale,
                    model::shareImage, model::sharePattern, { changingDates = true },
                ) { confirmDelete = true }
            }
        },
        bottomBar = {
            TabBar(tab) { tab = it }
        },
    ) { padding ->
        val view = current ?: return@Scaffold
        // Ogni scheda ricorda la propria posizione di scorrimento.
        val scroll = key(tab) { rememberScrollState() }
        Box(Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(scroll), Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 560.dp).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                ActivityLine(view, sync, progress) { showUpdates = true }
                when (tab) {
                    Tab.BLANKET -> {
                        if (view.unseen.isNotEmpty()) UnseenBanner(view.unseen, model::markSeen)
                        if (view.calendar.candidateScaleId != null) {
                            Panel(color = MaterialTheme.colorScheme.tertiaryContainer) {
                                Text(t("Hai provato dei colori nuovi: vuoi vedere come starebbero?", "You tried some new colours: want to see how they'd look?"))
                                SoftButton(t("Fammi vedere", "Show me"), onClick = onEditScale)
                            }
                        }
                        BlanketTab(view, yarn, model::prepareEstimate, model::setMarked, { selected = it }, onWork)
                    }
                    Tab.CALENDAR -> {
                        Month(view, now, model.photos) { selected = it }
                        Tucked(t("Come si legge", "How to read it")) { Symbols() }
                    }
                    Tab.YARN -> model.form?.let {
                        YarnTab(view, it, yarn, progress, model::updateForm, model::setStash, model::prepareEstimate, onShades)
                    }
                }
            }
        }
        selected?.let { date ->
            DayDetail(
                view, date, now, onMark = { model.setMarked(date, it) }, onMarkThrough = { model.markThrough(date) },
                memory = { MemoryEditor(date, view.memories[date], model) },
            ) { selected = null }
        }
        if (changingDates) {
            PeriodDialog(view.calendar.period, onDismiss = { changingDates = false }) {
                changingDates = false
                model.setPeriod(it)
            }
        }
        if (showUpdates) {
            UpdatesSheet(view, sync, progress, container.notifier.isAllowed(), model::setAggregate) { showUpdates = false }
        }
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(t("Eliminare questo lavoro?", "Delete this project?")) },
                text = { Text(t("Colori e righe fatte di “${view.calendar.name}” andranno persi. Per fermare solo gli aggiornamenti, scegli “Metti in pausa”.", "The colours and finished rows of “${view.calendar.name}” will be lost. If you only want to stop the updates, choose “Pause”.")) },
                confirmButton = { TextButton({ model.delete(onBack) }) { Text(t("Elimina", "Delete")) } },
                dismissButton = { TextButton({ confirmDelete = false }) { Text(t("Annulla", "Cancel")) } },
            )
        }
    }
}

/** Le tre schede in un nastro morbido, staccato dal bordo. */
@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) = Surface(
    Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth(),
    shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 3.dp,
) {
    Row(Modifier.selectableGroup().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Tab.entries.forEach { tab ->
            val chosen = tab == selected
            val color = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.weight(1f).clip(CircleShape)
                    .background(if (chosen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .selectable(chosen, role = Role.Tab) { onSelect(tab) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(painterResource(tab.icon), null, tint = color)
                Text(tab.label, color = color, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Una riga discreta, presente solo quando c'è qualcosa da dire. */
@Composable
private fun ActivityLine(view: CalendarView, sync: SyncState, progress: SyncProgress?, onDetails: () -> Unit) {
    val problem = view.calendar.lastProblem
    when {
        progress != null -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Muted("${progress.label}…")
            LinearProgressIndicator({ progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
        }
        problem != null -> Row(verticalAlignment = Alignment.CenterVertically) {
            Muted(t("Non riesco a sentire il meteo. Riprovo da me tra un po'.", "I can't hear from the weather. I'll try again in a while."), Modifier.weight(1f))
            TextButton(onDetails) { Text(t("Perché?", "Why?")) }
        }
        sync == SyncState.WAITING -> Muted(t("Guardo il meteo appena torna la rete.", "I'll check the weather as soon as you're back online."))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdatesSheet(
    view: CalendarView,
    sync: SyncState,
    progress: SyncProgress?,
    notifications: Boolean,
    onAggregate: (Aggregate) -> Unit,
    onDismiss: () -> Unit,
) = ModalBottomSheet(onDismiss) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Section(t("Come riassumo una giornata", "How I sum up a day")) { AggregateChoice(view.calendar.aggregate, onAggregate) }
        StatusPanel(view, sync, progress, notifications)
        view.scale?.let { Muted(scaleOrigin(it)) }
    }
}

@Composable
private fun CalendarMenu(
    monitoring: Monitoring?,
    onRefresh: () -> Unit,
    onUpdates: () -> Unit,
    onMonitoring: (Boolean) -> Unit,
    onEditScale: () -> Unit,
    onShareImage: () -> Unit,
    onSharePattern: () -> Unit,
    onDates: () -> Unit,
    onDelete: () -> Unit,
) = Box {
    var open by remember { mutableStateOf(false) }
    ActionIcon(R.drawable.ic_more, t("Altre azioni", "More actions")) { open = true }
    DropdownMenu(open, { open = false }) {
        @Composable
        fun entry(label: String, action: () -> Unit) = DropdownMenuItem(
            text = { Text(label) },
            onClick = {
                open = false
                action()
            },
        )
        entry(t("Cambia i colori", "Change the colours"), onEditScale)
        entry(t("Cambia le date", "Change the dates"), onDates)
        entry(t("Condividi un'immagine", "Share a picture"), onShareImage)
        entry(t("Stampa lo schema", "Print the pattern"), onSharePattern)
        entry(t("Guarda il meteo adesso", "Check the weather now"), onRefresh)
        entry(t("Per i curiosi", "For the curious"), onUpdates)
        when (monitoring) {
            Monitoring.ACTIVE -> entry(t("Metti in pausa", "Pause")) { onMonitoring(false) }
            Monitoring.STOPPED -> entry(t("Riprendi", "Resume")) { onMonitoring(true) }
            Monitoring.COMPLETED, null -> Unit
        }
        entry(t("Elimina il lavoro", "Delete the project"), onDelete)
    }
}

@Composable
private fun UnseenBanner(dates: List<LocalDate>, onSeen: () -> Unit) = Panel(color = MaterialTheme.colorScheme.primaryContainer) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (dates.size == 1) t("È arrivato un colore nuovo", "A new colour has arrived") else t("Sono arrivati ${dates.size} colori nuovi", "${dates.size} new colours have arrived"),
            Modifier.weight(1f),
        )
        TextButton(onSeen) { Text(t("Visto", "Got it")) }
    }
}

@Composable
private fun StatusPanel(view: CalendarView, sync: SyncState, progress: SyncProgress?, notifications: Boolean) = Panel {
    Text(
        when (view.calendar.monitoring) {
            Monitoring.ACTIVE -> t("Seguo il meteo per te", "I'm watching the weather for you")
            Monitoring.STOPPED -> t("In pausa", "Paused")
            Monitoring.COMPLETED -> t("Tutti i colori sono definitivi", "All the colours are final")
        },
        style = MaterialTheme.typography.titleMedium,
    )
    if (progress != null) {
        Text(if (progress.total > 1) t("${progress.label}: ${progress.done + 1} di ${progress.total}", "${progress.label}: ${progress.done + 1} of ${progress.total}") else progress.label)
        LinearProgressIndicator({ progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth())
    } else if (sync == SyncState.WAITING) {
        Text(t("Aggiornamento in coda: parte appena c'è rete.", "Update waiting: it starts as soon as you're online."))
    }
    Muted(t("Ultimo sguardo al meteo: ${view.calendar.lastSyncAt?.let(Texts::time) ?: "mai"}", "Last look at the weather: ${view.calendar.lastSyncAt?.let(Texts::time) ?: "never"}"))
    view.calendar.lastProblem?.let {
        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }
    Muted(t("Località: ${listOfNotNull(view.location.name, view.location.area, view.location.country).joinToString(", ")}. Fuso ${view.location.zoneId}.", "Place: ${listOfNotNull(view.location.name, view.location.area, view.location.country).joinToString(", ")}. Time zone ${view.location.zoneId}."))
    if (!notifications && view.calendar.monitoring == Monitoring.ACTIVE) {
        Muted(t("Le notifiche sono spente: i colori nuovi li trovi qui.", "Notifications are off: you'll find new colours here."))
    }
}

@Composable
private fun Month(view: CalendarView, now: Instant, photos: PhotoStore, onSelect: (LocalDate) -> Unit) {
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
            ActionIcon(R.drawable.ic_previous, t("Mese precedente", "Previous month"), pager.currentPage > 0) {
                scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
            }
            Text(
                Texts.month(month), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            )
            ActionIcon(R.drawable.ic_next, t("Mese successivo", "Next month"), pager.currentPage < count - 1) {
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
        MonthMemories(view, month, photos, onSelect)
        val reference = if (YearMonth.from(today) == month) today else month.atDay(15)
        view.scale?.let { Legend(it, reference) }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, view: CalendarView, today: LocalDate, now: Instant, onSelect: (LocalDate) -> Unit) {
    val offset = month.atDay(1).dayOfWeek.value - 1
    val cell = Modifier.aspectRatio(1f)
    // Sempre sei settimane: l'altezza non cambia sfogliando i mesi.
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (week in 0 until 6) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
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
    val marked = view.rowAt(date)?.marked == true
    val colors = day?.colors?.takeIf { state == DayState.PROVISIONAL || state == DayState.CONSOLIDATED }.orEmpty()
    val description = buildString {
        append(Texts.longDate(date)).append(". ").append(state.label)
        if (colors.isNotEmpty() && day?.value != null && view.scale != null) {
            append(". ").append(Texts.degrees(day.value)).append(", ").append(day.bands.joinToString(t(" e ", " and ")) { view.scale.names[it] })
        }
        if (marked) append(t(". Riga fatta", ". Row done"))
        if (date in view.memories) append(t(". C'è un ricordo", ". There's a memory"))
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Pompon(
            state, colors,
            Modifier.fillMaxWidth().aspectRatio(1f)
                .then(if (state == DayState.OUTSIDE) Modifier else Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick))
                .semantics(mergeDescendants = true) { contentDescription = description },
        ) { ink ->
            Text(
                date.dayOfMonth.toString(), color = ink, style = MaterialTheme.typography.labelLarge,
                textDecoration = if (isToday) TextDecoration.Underline else null,
            )
            // I gradi, o un segno, dicono la stessa cosa del colore a chi non lo distingue.
            val note = if (colors.isNotEmpty() && day?.value != null) "${Math.round(day.value)}°".replace('-', '−') else state.symbol
            if (note.isNotEmpty()) Text(note, color = ink, style = MaterialTheme.typography.labelSmall)
        }
        if (marked) Heart(Modifier.align(Alignment.TopEnd))
        if (date in view.memories) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary),
            )
        }
    }
}

/** Un giorno come pompon: pieno se definitivo, imbastito se può cambiare, solo tratteggiato se deve arrivare. */
@Composable
private fun Pompon(state: DayState, colors: List<Int>, modifier: Modifier, content: @Composable ColumnScope.(Color) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // Con minima e massima il pompon è metà e metà; il testo si legge sul colore più in vista, il secondo.
    val color = colors.lastOrNull()
    val background = when {
        color != null -> Color(color)
        state == DayState.OUTSIDE || state == DayState.FUTURE -> Color.Transparent
        else -> scheme.surfaceContainerLow
    }
    val ink = when {
        color != null -> contentColor(color)
        state == DayState.OUTSIDE -> scheme.outlineVariant
        else -> scheme.onSurfaceVariant
    }
    val seam = when {
        state == DayState.PROVISIONAL -> ink
        state == DayState.OUTSIDE || color != null -> Color.Transparent
        else -> scheme.outline
    }
    Column(
        modifier.clip(CircleShape).background(background)
            .drawBehind { if (colors.size > 1) drawRect(Color(colors.first()), Offset(0f, size.height * 0.78f)) }
            .then(if (color != null) Modifier.knitted(11.dp, 0.5f) else Modifier)
            .drawBehind {
                drawCircle(
                    seam, size.minDimension / 2 - 3.dp.toPx(),
                    style = Stroke(
                        1.5.dp.toPx(), cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                    ),
                )
            },
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Il pompon non cresce con i caratteri: oltre questa misura il testo uscirebbe. Il dettaglio li segue per intero.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.05f))) {
            content(ink)
        }
    }
}

/** Per la scala stagionale i gradi dipendono dal giorno: si mostrano quelli di [reference]. */
@Composable
fun Legend(scale: ResolvedScale, reference: LocalDate) {
    val definition = scale.definition
    val seasonal = definition.type == ScaleType.SEASONAL_PERCENTILE
    val boundaries = scale.boundariesFor(reference)
    Panel {
        Text(t("I colori di questo lavoro", "The colours of this project"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        if (seasonal) {
            Muted(
                if (boundaries == null) t("Sto imparando com'è di solito il tempo da queste parti.", "I'm learning what the weather is usually like around here.")
                else t("I gradi sono quelli del ${Texts.dayMonth(reference)}: cambiano con la stagione.", "These are the degrees for ${Texts.dayMonth(reference)}: they change with the season."),
            )
        }
        definition.colors.forEachIndexed { index, color ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                YarnBall(color, "", Modifier.size(44.dp))
                Column {
                    Text(Texts.capitalize(scale.names[index]), style = MaterialTheme.typography.titleMedium)
                    val warmth = Texts.warmth(definition, index)
                    Muted(if (seasonal && boundaries != null) "$warmth, ${Texts.degreesBand(boundaries, index, 0)}" else warmth)
                }
            }
        }
    }
}

fun scaleOrigin(scale: ResolvedScale): String {
    val row = scale.scale
    val base = t("Scala versione ${row.version}, ${Texts.date(row.createdAt.atZone(ZoneId.systemDefault()).toLocalDate())}", "Scale version ${row.version}, ${Texts.date(row.createdAt.atZone(ZoneId.systemDefault()).toLocalDate())}")
    if (row.type == ScaleType.ABSOLUTE) return "$base."
    return t("$base. Storico ${row.historyStart?.year}–${row.historyEnd?.year}, giorni entro ±${row.windowDays}", "$base. Past years ${row.historyStart?.year}–${row.historyEnd?.year}, days within ±${row.windowDays}") +
        (row.historySource?.let { t(". Fonte: ${it.label}.", ". Source: ${it.label}.") } ?: ".")
}

@Composable
private fun Symbols() {
    val sample = Palette.coldToWarm(7)[1]
    listOf(
        Triple(DayState.CONSOLIDATED, listOf(sample), t("Colore definitivo, con i gradi del giorno", "Final colour, with the day's degrees")),
        Triple(DayState.PROVISIONAL, listOf(sample), t("Imbastito: può ancora cambiare un pochino", "Pencilled in: it may still change a little")),
        Triple(DayState.FUTURE, emptyList(), t("Deve ancora arrivare", "Still to come")),
        Triple(DayState.PENDING, emptyList(), t("Aspetto le temperature", "Waiting for the temperatures")),
        Triple(DayState.INCOMPLETE, emptyList(), t("Mancano alcune ore", "A few hours are missing")),
        Triple(DayState.ERROR, emptyList(), t("Temperatura non arrivata, ci riprovo", "Temperature didn't arrive, I'll try again")),
    ).forEach { (state, colors, label) ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Pompon(state, colors, Modifier.size(40.dp)) { if (state.symbol.isNotEmpty()) Text(state.symbol, color = it) }
            Text(label)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Heart() }
        Text(t("Riga fatta", "Row done"))
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
        }
        Text(t("C'è un ricordo", "There's a memory"))
    }
}

/** Le date nuove valgono solo dopo la conferma; ciò che resta fuori si mette da parte. */
@Composable
private fun PeriodDialog(period: DateRange, onDismiss: () -> Unit, onChange: (DateRange) -> Unit) {
    var start by rememberSaveable { mutableStateOf(period.start) }
    var end by rememberSaveable { mutableStateOf(period.end) }
    var picking by remember { mutableStateOf<String?>(null) }
    val valid = isPeriodValid(start, end)
    when (picking) {
        "start" -> PickDate(start, { start = it }) { picking = null }
        "end" -> PickDate(end, { end = it }) { picking = null }
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(t("Cambia le date", "Change the dates")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton(t("Dal ${Texts.date(start)}", "From ${Texts.date(start)}"), Modifier.fillMaxWidth()) { picking = "start" }
                    SoftButton(t("Al ${Texts.date(end)}", "To ${Texts.date(end)}"), Modifier.fillMaxWidth()) { picking = "end" }
                    Text(
                        when {
                            !valid -> t("Queste date non vanno bene: la fine deve venire dopo l'inizio, dal 1950 in poi.", "These dates don't work: the end must come after the start, from 1950 onwards.")
                            start > period.start || end < period.end -> t("I giorni che restano fuori li metto da parte: se torni alle date di prima li ritrovi, righe fatte comprese.", "Days left outside are put aside: go back to the old dates and you'll find them again, finished rows included.")
                            else -> t("I giorni nuovi già passati prendono subito il loro colore.", "New days that have already passed get their colour straight away.")
                        },
                    )
                }
            },
            confirmButton = { TextButton({ onChange(DateRange(start, end)) }, enabled = valid) { Text(t("Cambia", "Change")) } },
            dismissButton = { TextButton(onDismiss) { Text(t("Annulla", "Cancel")) } },
        )
    }
}

@Composable
fun MarkButton(label: String, marked: Boolean, onMark: (Boolean) -> Unit) {
    if (marked) SoftButton(t("Non è ancora fatta", "Not done yet"), Modifier.fillMaxWidth()) { onMark(false) }
    else BigButton(label) { onMark(true) }
}

@Composable
fun AggregateChoice(selected: Aggregate, onSelect: (Aggregate) -> Unit) {
    Choices(Aggregate.entries, selected, Texts::aggregate, onSelect)
    Muted(
        when (selected) {
            Aggregate.MEAN -> t("La media di tutte le ore.", "The average of all the hours.")
            Aggregate.MEDIAN -> t("La temperatura di mezzo: metà delle ore è più calda, metà più fredda.", "The middle temperature: half the hours are warmer, half are colder.")
            Aggregate.IQR_MEAN -> t("La media delle ore centrali, fra il primo e il terzo quartile: i picchi contano meno.", "The average of the central hours, between the first and third quartile: peaks count less.")
        } + t(" Puoi cambiare idea quando vuoi.", " You can change your mind whenever you like."),
    )
}
