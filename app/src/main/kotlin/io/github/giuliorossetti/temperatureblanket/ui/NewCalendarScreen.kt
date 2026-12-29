package io.github.giuliorossetti.temperatureblanket.ui

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import io.github.giuliorossetti.temperatureblanket.api.Place
import io.github.giuliorossetti.temperatureblanket.api.WeatherException
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.BlanketSizes
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.Model
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** ERA5-Land comincia nel 1950. */
private val EARLIEST = LocalDate.of(1950, 1, 2)
private const val MAX_YEARS = 100L

fun isPeriodValid(start: LocalDate, end: LocalDate): Boolean =
    !end.isBefore(start) && !start.isBefore(EARLIEST) && !end.isAfter(start.plusYears(MAX_YEARS))

class NewCalendarViewModel(private val container: AppContainer) : ViewModel() {
    val today: LocalDate = LocalDate.now(container.clock)

    var query by mutableStateOf("")
    var results by mutableStateOf<List<Place>>(emptyList())
        private set
    var place by mutableStateOf<Place?>(null)
        private set
    var latitude by mutableStateOf("")
    var longitude by mutableStateOf("")
    var zone by mutableStateOf("")
    var manual by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    /** 0 luogo, 1 periodo, 2 modello, 3 colori. */
    var step by mutableIntStateOf(0)
    var name by mutableStateOf("")
    var start by mutableStateOf<LocalDate>(LocalDate.of(today.year, 1, 1))
    var end by mutableStateOf<LocalDate>(LocalDate.of(today.year, 12, 31))
    var aggregate by mutableStateOf(Aggregate.MEAN)
    var model by mutableStateOf(Model.BLANKET)
    var scale by mutableStateOf(ScaleDraft(ScaleDefinition.absolutePreset))

    private var job: Job? = null

    private fun run(block: suspend () -> Unit) {
        job?.cancel()
        message = null
        job = viewModelScope.launch {
            busy = true
            try {
                block()
            } catch (e: WeatherException) {
                message = e.message
            } finally {
                busy = false
            }
        }
    }

    fun search() {
        val text = query.trim()
        if (text.length < 2) {
            message = "Scrivi almeno due lettere."
            return
        }
        run {
            results = container.api.searchPlaces(text)
            if (results.isEmpty()) message = "Nessuna località trovata per “$text”."
        }
    }

    fun choose(selected: Place) {
        place = selected
        results = emptyList()
        name = selected.name
        manual = false
        message = null
    }

    fun clearPlace() {
        place = null
    }

    fun useCoordinates() {
        val lat = Texts.parseNumber(latitude)
        val lon = Texts.parseNumber(longitude)
        if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
            message = "Latitudine fra −90 e 90, longitudine fra −180 e 180."
            return
        }
        val typed = zone.trim()
        if (typed.isNotEmpty() && typed !in TimeZone.getAvailableIDs()) {
            message = "Fuso orario non riconosciuto. Esempio: Europe/Rome."
            return
        }
        run {
            val id = typed.ifEmpty { container.api.zoneOf(lat, lon) }
            choose(Place("${Texts.number(lat)}, ${Texts.number(lon)}", null, null, round(lat), round(lon), id))
        }
    }

    @SuppressLint("MissingPermission") // Chiamata solo dopo la concessione.
    fun useDevice() = run {
        val location = container.deviceLocation.current()
        if (location == null) {
            message = "Posizione non disponibile. Controlla che la localizzazione sia attiva, o inserisci le coordinate."
        } else {
            val lat = round(location.latitude)
            val lon = round(location.longitude)
            choose(Place("La mia posizione", null, null, lat, lon, container.api.zoneOf(lat, lon)))
        }
    }

    fun permissionDenied() {
        manual = true
        message = "Senza permesso puoi cercare una città o inserire le coordinate."
    }

    /** Quattro decimali: circa dieci metri, ben oltre la risoluzione dei dati. */
    private fun round(value: Double) = BigDecimal(value).setScale(4, RoundingMode.HALF_UP).toDouble()

    /** Che cosa impedisce di proseguire dal passo attuale. */
    val problem: String?
        get() = when {
            place == null -> "Scegli un posto."
            step == 0 -> null
            end.isBefore(start) -> "La data finale precede quella iniziale."
            start.isBefore(EARLIEST) -> "I dati cominciano dal ${Texts.date(EARLIEST)}."
            end.isAfter(start.plusYears(MAX_YEARS)) -> "Il periodo è troppo lungo."
            step < LAST_STEP -> null
            else -> scale.toDefinition().problem()
        }

    fun create(onCreated: (Long) -> Unit) {
        val selected = place ?: return
        if (problem != null) return
        run {
            val id = container.repository.create(
                selected, DateRange(start, end), aggregate,
                scale.toDefinition(),
                name.trim().ifEmpty { selected.name },
                BlanketSizes.default(DateRange(start, end).days, model).takeIf { model != Model.BLANKET },
            )
            container.scheduler.ensurePeriodic()
            container.scheduler.syncNow(id, force = false)
            onCreated(id)
        }
    }
}

private const val LAST_STEP = 3
private val questions = listOf("Che cielo guardiamo?", "Quale tempo racconta?", "Che cosa ne facciamo?", "Di che colori la vuoi?")

@Composable
fun NewCalendarScreen(container: AppContainer, key: String, onBack: () -> Unit, onCreated: (Long) -> Unit) {
    val model = viewModel(key = key) { NewCalendarViewModel(container) }
    val locationPermission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) model.useDevice() else model.permissionDenied()
    }
    // La coperta comincia comunque: senza permesso i colori nuovi si leggono nell'app.
    val notificationPermission = rememberLauncherForActivityResult(RequestPermission()) { model.create(onCreated) }
    fun back() {
        if (model.step == 0) onBack() else model.step--
    }
    BackHandler(enabled = model.step > 0) { back() }

    Scaffold(
        topBar = { BackBar("Nuovo lavoro", ::back) },
        bottomBar = {
            Column(
                Modifier.navigationBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val problem = model.problem
                // Senza un posto il primo passo parla già da sé: niente avvisi prima ancora di cominciare.
                if (problem != null && model.place != null) Text(problem, color = MaterialTheme.colorScheme.error)
                BigButton(if (model.step < LAST_STEP) "Avanti" else "Cominciamo", problem == null && !model.busy) {
                    when {
                        model.step < LAST_STEP -> model.step++
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !container.notifier.isAllowed() ->
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> model.create(onCreated)
                    }
                }
            }
        },
    ) { padding ->
        val scroll = key(model.step) { rememberScrollState() }
        Column(
            Modifier.padding(padding).verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val colors = model.scale.colors
                Sheep(Color(colors[(model.step + 1) * (colors.size - 1) / 5]), Modifier.width(96.dp), hop = model.step)
                Column {
                    Muted("Passo ${model.step + 1} di ${LAST_STEP + 1}")
                    Text(questions[model.step], style = MaterialTheme.typography.headlineSmall)
                }
            }
            when (model.step) {
                0 -> PlaceStep(model) { locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
                1 -> PeriodStep(model)
                2 -> ModelStep(model)
                else -> {
                    ScaleFields(model.scale, active = null, open = false) { model.scale = it }
                    Tucked("Come riassumo una giornata") { AggregateChoice(model.aggregate) { model.aggregate = it } }
                }
            }
        }
    }
}

@Composable
private fun PlaceStep(model: NewCalendarViewModel, onUseDevice: () -> Unit) {
    val place = model.place
    if (place != null) {
        Panel {
            Text(place.name, style = MaterialTheme.typography.titleLarge)
            listOfNotNull(place.area, place.country).joinToString(", ").takeIf { it.isNotEmpty() }?.let { Text(it) }
            SoftButton("Cambia posto", onClick = model::clearPlace)
        }
        SoftField(model.name, { model.name = it }, "Come la chiamiamo?", Modifier.fillMaxWidth())
        return
    }
    Text("La tua città, quella dei nonni, o un posto che porti nel cuore.")
    SoftField(
        model.query, { model.query = it }, "Città", Modifier.fillMaxWidth(),
        keyboard = KeyboardOptions(imeAction = ImeAction.Search), actions = KeyboardActions(onSearch = { model.search() }),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftButton("Cerca", onClick = model::search)
        SoftButton("Sono qui adesso", onClick = onUseDevice)
    }
    if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
    model.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    model.results.forEach { result ->
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable(role = Role.Button) { model.choose(result) }.padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Text(result.name, style = MaterialTheme.typography.titleMedium)
            Muted(listOfNotNull(result.area, result.country).joinToString(", "))
        }
    }
    TextButton({ model.manual = !model.manual }) { Text("Preferisco scrivere le coordinate") }
    if (model.manual) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftField(model.latitude, { model.latitude = it }, "Latitudine", Modifier.weight(1f))
            SoftField(model.longitude, { model.longitude = it }, "Longitudine", Modifier.weight(1f))
        }
        SoftField(
            model.zone, { model.zone = it }, "Fuso orario, se vuoi", Modifier.fillMaxWidth(),
            hint = "Lascialo vuoto e lo trovo io dalle coordinate.",
        )
        SoftButton("Usa queste coordinate", onClick = model::useCoordinates)
    }
}

@Composable
private fun ModelStep(model: NewCalendarViewModel) {
    ModelCards(model.model, model.scale.colors) { model.model = it }
    val period = DateRange(model.start, model.end)
    val spec = remember(model.model, period) { BlanketSizes.default(period.days, model.model) }
    val units = spec.units(period).size
    Panel {
        if (model.model == Model.CUSTOM) {
            Text("Per un maglione, uno scialle o quello che vuoi: porti il tuo schema, io ti dico il colore di ogni riga.")
            Muted("Punti e righe li scrivi dopo, nel Cestino.")
        } else {
            Text("Con questo periodo viene ${Texts.size(spec, units)}", style = MaterialTheme.typography.titleMedium)
            Text("${Texts.capitalize(Texts.pieces(spec, 1))} ${Texts.every(spec)}, circa ${Texts.stitches(spec)}.")
            if (model.model == Model.HAT && BlanketSizes.propose(units.toLong(), spec).isEmpty()) {
                Text("Per un cappellino servono circa 22 cm: ti conviene un periodo diverso.")
            }
            Muted("Con filato aran a maglia rasata. Misure, filato e punto si cambiano nel Cestino.")
        }
    }
}

private class PeriodIdea(val label: String, val range: DateRange)

@Composable
private fun PeriodStep(model: NewCalendarViewModel) {
    var picking by remember { mutableStateOf<String?>(null) }
    val today = model.today
    val ideas = remember(today) {
        fun year(value: Int) = DateRange(LocalDate.of(value, 1, 1), LocalDate.of(value, 12, 31))
        listOf(
            PeriodIdea("L'anno che verrà, il ${today.year + 1}", year(today.year + 1)),
            PeriodIdea("Quest'anno, il ${today.year}", year(today.year)),
            PeriodIdea("Un anno a partire da oggi", DateRange(today, today.plusYears(1).minusDays(1))),
            PeriodIdea("L'anno passato, il ${today.year - 1}", year(today.year - 1)),
        )
    }
    ideas.forEach { idea ->
        val chosen = model.start == idea.range.start && model.end == idea.range.end
        PeriodCard(idea.label, "Dal ${Texts.date(idea.range.start)} al ${Texts.date(idea.range.end)}", chosen) {
            model.start = idea.range.start
            model.end = idea.range.end
        }
    }
    PeriodCard("Un anno speciale", "Il primo di un bimbo, il primo insieme: scegli il giorno da cui parte", false) { picking = "special" }
    Section("Oppure scegli le date") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton("Dal ${Texts.date(model.start)}") { picking = "start" }
            SoftButton("Al ${Texts.date(model.end)}") { picking = "end" }
        }
        Muted("I giorni già passati li trovi subito colorati, gli altri arrivano uno alla volta.")
    }
    when (picking) {
        "start" -> PickDate(model.start, { model.start = it }) { picking = null }
        "end" -> PickDate(model.end, { model.end = it }) { picking = null }
        "special" -> PickDate(
            model.start,
            {
                model.start = it
                model.end = it.plusYears(1).minusDays(1)
            },
        ) { picking = null }
    }
}

@Composable
private fun PeriodCard(title: String, text: String, chosen: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(if (chosen) scheme.primaryContainer else scheme.surfaceContainerLow)
            .then(if (chosen) Modifier.stitched(scheme.primary) else Modifier)
            .selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(horizontal = 22.dp, vertical = 18.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Muted(text)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDate(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = EARLIEST.year..initial.year + 50,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({
                state.selectedDateMillis?.let {
                    onPick(Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate())
                }
                onDismiss()
            }) { Text("Conferma") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Annulla") } },
    ) { DatePicker(state) }
}
