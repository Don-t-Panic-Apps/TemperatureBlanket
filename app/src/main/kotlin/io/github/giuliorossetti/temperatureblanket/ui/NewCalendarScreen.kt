package io.github.giuliorossetti.temperatureblanket.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.ui.platform.LocalContext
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
import io.github.giuliorossetti.temperatureblanket.core.t
import io.github.giuliorossetti.temperatureblanket.location.DeviceLocation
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

    /** Impostazioni del telefono da aprire per rimediare a [message]. */
    var remedy by mutableStateOf<String?>(null)
        private set
    var locating by mutableStateOf(false)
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
        remedy = null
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
            message = t("Scrivi almeno due lettere.", "Type at least two letters.")
            return
        }
        run {
            results = container.api.searchPlaces(text)
            if (results.isEmpty()) message = t("Nessuna località trovata per “$text”.", "I couldn't find any place called “$text”.")
        }
    }

    fun choose(selected: Place) {
        place = selected
        results = emptyList()
        name = selected.name
        manual = false
        message = null
        remedy = null
    }

    fun clearPlace() {
        place = null
    }

    fun useCoordinates() {
        val lat = Texts.parseNumber(latitude)
        val lon = Texts.parseNumber(longitude)
        if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
            message = t("Latitudine fra −90 e 90, longitudine fra −180 e 180.", "Latitude between −90 and 90, longitude between −180 and 180.")
            return
        }
        val typed = zone.trim()
        if (typed.isNotEmpty() && typed !in TimeZone.getAvailableIDs()) {
            message = t("Fuso orario non riconosciuto. Esempio: Europe/Rome.", "I don't recognise that time zone. Example: Europe/London.")
            return
        }
        run {
            val id = typed.ifEmpty { container.api.zoneOf(lat, lon) }
            choose(Place("${Texts.number(lat)}, ${Texts.number(lon)}", null, null, round(lat), round(lon), id))
        }
    }

    @SuppressLint("MissingPermission") // Chiamata solo dopo la concessione.
    fun useDevice() = run {
        if (!container.deviceLocation.isEnabled()) {
            message = t("La posizione del telefono è spenta. Accendila e riprova.", "Your phone's location is off. Turn it on and try again.")
            remedy = Settings.ACTION_LOCATION_SOURCE_SETTINGS
            return@run
        }
        locating = true
        val location = try {
            container.deviceLocation.current()
        } finally {
            locating = false
        }
        if (location == null) {
            message = t("Non riesco a capire dove sei. Prova vicino a una finestra, oppure cerca la tua città.", "I can't work out where you are. Try near a window, or search for your town.")
        } else {
            val lat = blur(location.latitude)
            val lon = blur(location.longitude)
            choose(Place(t("La mia posizione", "My place"), null, null, lat, lon, zoneHere(lat, lon)))
        }
    }

    /** Chi è già sul posto ha il telefono sull'ora giusta: senza rete si usa quella. */
    private suspend fun zoneHere(latitude: Double, longitude: Double): String = try {
        container.api.zoneOf(latitude, longitude)
    } catch (e: WeatherException) {
        TimeZone.getDefault().id.takeIf { '/' in it } ?: throw e
    }

    fun permissionDenied() {
        message = t("Non ho il permesso di vedere dove sei. Puoi darmelo dalle impostazioni, oppure cercare la tua città.", "I don't have permission to see where you are. You can grant it in settings, or search for your town.")
        remedy = Settings.ACTION_APPLICATION_DETAILS_SETTINGS
    }

    /**
     * La posizione del telefono non esce mai precisa: si arrotonda a 0,03 gradi, un riquadro di alcuni chilometri
     * quadrati. Al meteo basta, e nessuno riceve l'indirizzo di casa.
     */
    private fun blur(value: Double) = round(Math.round(value / BLUR_DEGREES) * BLUR_DEGREES)

    /** Quattro decimali: circa dieci metri, ben oltre la risoluzione dei dati. */
    private fun round(value: Double) = BigDecimal(value).setScale(4, RoundingMode.HALF_UP).toDouble()

    /** Che cosa impedisce di proseguire dal passo attuale. */
    val problem: String?
        get() = when {
            place == null -> t("Scegli un posto.", "Choose a place.")
            step == 0 -> null
            end.isBefore(start) -> t("La data finale precede quella iniziale.", "The end date comes before the start date.")
            start.isBefore(EARLIEST) -> t("I dati cominciano dal ${Texts.date(EARLIEST)}.", "The weather records start from ${Texts.date(EARLIEST)}.")
            end.isAfter(start.plusYears(MAX_YEARS)) -> t("Il periodo è troppo lungo.", "That's too long a period.")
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

private const val BLUR_DEGREES = 0.03
private const val LAST_STEP = 3
private val questions get() = listOf(t("Che cielo guardiamo?", "Which sky shall we watch?"), t("Quale tempo racconta?", "What time will it tell?"), t("Che cosa ne facciamo?", "What shall we make?"), t("Di che colori la vuoi?", "Which colours would you like?"))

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
        topBar = { BackBar(t("Nuovo lavoro", "New project"), ::back) },
        bottomBar = {
            Column(
                Modifier.navigationBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val problem = model.problem
                // Senza un posto il primo passo parla già da sé: niente avvisi prima ancora di cominciare.
                if (problem != null && model.place != null) Text(problem, color = MaterialTheme.colorScheme.error)
                BigButton(if (model.step < LAST_STEP) t("Avanti", "Next") else t("Cominciamo", "Let's begin"), problem == null && !model.busy) {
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
                    Muted(t("Passo ${model.step + 1} di ${LAST_STEP + 1}", "Step ${model.step + 1} of ${LAST_STEP + 1}"))
                    Text(questions[model.step], style = MaterialTheme.typography.headlineSmall)
                }
            }
            when (model.step) {
                0 -> PlaceStep(model) { locationPermission.launch(DeviceLocation.permission) }
                1 -> PeriodStep(model)
                2 -> ModelStep(model)
                else -> {
                    ScaleFields(model.scale, active = null, open = false) { model.scale = it }
                    Tucked(t("Come riassumo una giornata", "How I sum up a day")) { AggregateChoice(model.aggregate) { model.aggregate = it } }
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
            SoftButton(t("Cambia posto", "Change place"), onClick = model::clearPlace)
        }
        SoftField(model.name, { model.name = it }, t("Come la chiamiamo?", "What shall we call it?"), Modifier.fillMaxWidth())
        return
    }
    Text(t("La tua città, quella dei nonni, o un posto che porti nel cuore.", "Your town, your grandparents' village, or a place close to your heart."))
    SoftField(
        model.query, { model.query = it }, t("Città", "Town"), Modifier.fillMaxWidth(),
        keyboard = KeyboardOptions(imeAction = ImeAction.Search), actions = KeyboardActions(onSearch = { model.search() }),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftButton(t("Cerca", "Search"), onClick = model::search)
        SoftButton(t("Sono qui adesso", "I'm here now"), onClick = onUseDevice)
    }
    if (model.locating) Text(t("Cerco dove sei, può volerci mezzo minuto.", "Finding where you are, it may take half a minute."))
    if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
    model.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    model.remedy?.let { action ->
        val context = LocalContext.current
        SoftButton(t("Apri le impostazioni", "Open settings")) {
            val intent = Intent(action)
            if (action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS) intent.data = Uri.fromParts("package", context.packageName, null)
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                // Qualche telefono non ha questa pagina: resta la ricerca della città.
            }
        }
    }
    model.results.forEach { result ->
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable(role = Role.Button) { model.choose(result) }.padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Text(result.name, style = MaterialTheme.typography.titleMedium)
            Muted(listOfNotNull(result.area, result.country).joinToString(", "))
        }
    }
    TextButton({ model.manual = !model.manual }) { Text(t("Preferisco scrivere le coordinate", "I'd rather type the coordinates")) }
    if (model.manual) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftField(model.latitude, { model.latitude = it }, t("Latitudine", "Latitude"), Modifier.weight(1f))
            SoftField(model.longitude, { model.longitude = it }, t("Longitudine", "Longitude"), Modifier.weight(1f))
        }
        SoftField(
            model.zone, { model.zone = it }, t("Fuso orario, se vuoi", "Time zone, if you like"), Modifier.fillMaxWidth(),
            hint = t("Lascialo vuoto e lo trovo io dalle coordinate.", "Leave it empty and I'll work it out from the coordinates."),
        )
        SoftButton(t("Usa queste coordinate", "Use these coordinates"), onClick = model::useCoordinates)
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
            Text(t("Per un maglione, uno scialle o quello che vuoi: porti il tuo schema, io ti dico il colore di ogni riga.", "For a jumper, a shawl or anything you like: you bring your pattern, I tell you the colour of each row."))
            Muted(t("Punti e righe li scrivi dopo, nel Cestino.", "You can enter stitches and rows later, in the Basket."))
        } else {
            Text(t("Con questo periodo viene ${Texts.size(spec, units)}", "With these dates it comes out ${Texts.size(spec, units)}"), style = MaterialTheme.typography.titleMedium)
            Text(t("${Texts.capitalize(Texts.pieces(spec, 1))} ${Texts.every(spec)}, circa ${Texts.stitches(spec)}.", "${Texts.capitalize(Texts.pieces(spec, 1))} ${Texts.every(spec)}, about ${Texts.stitches(spec)}."))
            if (model.model == Model.HAT && BlanketSizes.propose(units.toLong(), spec).isEmpty()) {
                Text(t("Per un cappellino servono circa 22 cm: ti conviene un periodo diverso.", "A hat needs about 22 cm: a different period would suit it better."))
            }
            Muted(t("Con filato aran a maglia rasata. Misure, filato e punto si cambiano nel Cestino.", "With aran yarn in stockinette. You can change size, yarn and stitch in the Basket."))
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
            PeriodIdea(t("L'anno che verrà, il ${today.year + 1}", "Next year, ${today.year + 1}"), year(today.year + 1)),
            PeriodIdea(t("Quest'anno, il ${today.year}", "This year, ${today.year}"), year(today.year)),
            PeriodIdea(t("Un anno a partire da oggi", "A year starting today"), DateRange(today, today.plusYears(1).minusDays(1))),
            PeriodIdea(t("L'anno passato, il ${today.year - 1}", "Last year, ${today.year - 1}"), year(today.year - 1)),
        )
    }
    ideas.forEach { idea ->
        val chosen = model.start == idea.range.start && model.end == idea.range.end
        PeriodCard(idea.label, t("Dal ${Texts.date(idea.range.start)} al ${Texts.date(idea.range.end)}", "From ${Texts.date(idea.range.start)} to ${Texts.date(idea.range.end)}"), chosen) {
            model.start = idea.range.start
            model.end = idea.range.end
        }
    }
    PeriodCard(t("Un anno speciale", "A special year"), t("Il primo di un bimbo, il primo insieme: scegli il giorno da cui parte", "A baby's first, your first together: pick the day it starts from"), false) { picking = "special" }
    Section(t("Oppure scegli le date", "Or choose the dates")) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton(t("Dal ${Texts.date(model.start)}", "From ${Texts.date(model.start)}")) { picking = "start" }
            SoftButton(t("Al ${Texts.date(model.end)}", "To ${Texts.date(model.end)}")) { picking = "end" }
        }
        Muted(t("I giorni già passati li trovi subito colorati, gli altri arrivano uno alla volta.", "Days that have already passed get their colour straight away, the others arrive one at a time."))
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
            }) { Text(t("Conferma", "Confirm")) }
        },
        dismissButton = { TextButton(onDismiss) { Text(t("Annulla", "Cancel")) } },
    ) { DatePicker(state) }
}
