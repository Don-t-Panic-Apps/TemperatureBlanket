package io.github.giuliorossetti.temperatureblanket.ui

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import io.github.giuliorossetti.temperatureblanket.api.Place
import io.github.giuliorossetti.temperatureblanket.api.WeatherException
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.core.ScaleType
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

class NewCalendarViewModel(private val container: AppContainer) : ViewModel() {
    private val today = LocalDate.now(container.clock)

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

    var name by mutableStateOf("")
    var start by mutableStateOf<LocalDate>(LocalDate.of(today.year, 1, 1))
    var end by mutableStateOf<LocalDate>(LocalDate.of(today.year, 12, 31))
    var aggregate by mutableStateOf(Aggregate.MEAN)
    var scaleType by mutableStateOf(ScaleType.ABSOLUTE)
    var years by mutableStateOf(ScaleDefinition.DEFAULT_HISTORY_YEARS.toString())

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

    private val definition: ScaleDefinition
        get() = ScaleDefinition.preset(scaleType).copy(historyYears = years.trim().toIntOrNull() ?: 0)

    val problem: String?
        get() = when {
            place == null -> "Scegli una località."
            end.isBefore(start) -> "La data finale precede quella iniziale."
            start.isBefore(EARLIEST) -> "I dati cominciano dal ${Texts.date(EARLIEST)}."
            end.isAfter(start.plusYears(MAX_YEARS)) -> "Il periodo è troppo lungo."
            else -> if (scaleType == ScaleType.SEASONAL_PERCENTILE) definition.problem() else null
        }

    fun create(onCreated: (Long) -> Unit) {
        val selected = place ?: return
        if (problem != null) return
        run {
            val id = container.repository.create(
                selected, DateRange(start, end), aggregate,
                if (scaleType == ScaleType.ABSOLUTE) ScaleDefinition.absolutePreset else definition,
                name.trim().ifEmpty { selected.name },
            )
            container.scheduler.ensurePeriodic()
            container.scheduler.syncNow(id, force = false)
            onCreated(id)
        }
    }
}

@Composable
fun NewCalendarScreen(container: AppContainer, onBack: () -> Unit, onCreated: (Long) -> Unit) {
    val model = viewModel { NewCalendarViewModel(container) }
    val locationPermission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) model.useDevice() else model.permissionDenied()
    }
    // Il calendario si crea comunque: senza permesso gli aggiornamenti si leggono nell'app.
    val notificationPermission = rememberLauncherForActivityResult(RequestPermission()) { model.create(onCreated) }

    Scaffold(topBar = { BackBar("Nuovo calendario", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            LocationSection(model) { locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
            PeriodSection(model)
            Section("Temperatura del giorno") {
                Choices(Aggregate.entries, model.aggregate, Texts::aggregate) { model.aggregate = it }
                Muted(
                    when (model.aggregate) {
                        Aggregate.MEAN -> "Media aritmetica di tutte le ore."
                        Aggregate.MEDIAN -> "Valore centrale delle ore ordinate."
                        Aggregate.IQR_MEAN -> "Media delle sole ore fra il primo e il terzo quartile: attenua i picchi."
                    } + " Potrai cambiarla senza riscaricare i dati.",
                )
            }
            Section("Scala dei colori") {
                Choices(ScaleType.entries, model.scaleType, Texts::scaleType) { model.scaleType = it }
                if (model.scaleType == ScaleType.ABSOLUTE) {
                    Muted("Sette fasce fisse in °C, da sotto 0 a oltre 25.")
                } else {
                    Muted("Ogni giorno è confrontato con i giorni vicini (±15) degli anni passati, nella stessa località.")
                    OutlinedTextField(
                        model.years, { model.years = it }, label = { Text("Anni di storico") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                Muted("Fasce, soglie e colori si modificano dal calendario.")
            }
            val problem = model.problem
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !container.notifier.isAllowed()) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            model.create(onCreated)
                        }
                    },
                    enabled = problem == null && !model.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Crea calendario") }
                Muted(problem ?: "Riceverai una notifica quando si colora un nuovo giorno, se lo consenti.")
            }
        }
    }
}

@Composable
private fun LocationSection(model: NewCalendarViewModel, onUseDevice: () -> Unit) = Section("Località") {
    val place = model.place
    if (place != null) {
        Panel {
            Text(place.name, style = MaterialTheme.typography.titleMedium)
            listOfNotNull(place.area, place.country).joinToString(", ").takeIf { it.isNotEmpty() }?.let { Text(it) }
            Muted("${Texts.number(place.latitude)}, ${Texts.number(place.longitude)}, fuso ${place.zoneId}")
            TextButton(model::clearPlace) { Text("Cambia località") }
        }
        OutlinedTextField(
            model.name, { model.name = it }, Modifier.fillMaxWidth(), label = { Text("Nome del calendario") },
            singleLine = true,
        )
        return@Section
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            model.query, { model.query = it }, Modifier.weight(1f), label = { Text("Città") }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { model.search() }),
        )
        Button(model::search, Modifier.padding(top = 12.dp)) { Text("Cerca") }
    }
    if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    model.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    model.results.forEach { result ->
        ListItem(
            headlineContent = { Text(result.name) },
            supportingContent = { Text(listOfNotNull(result.area, result.country).joinToString(", ")) },
            modifier = Modifier.clickable { model.choose(result) },
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onUseDevice) { Text("Usa la mia posizione") }
        TextButton({ model.manual = !model.manual }) { Text("Coordinate") }
    }
    if (model.manual) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                model.latitude, { model.latitude = it }, Modifier.weight(1f), label = { Text("Latitudine") }, singleLine = true,
            )
            OutlinedTextField(
                model.longitude, { model.longitude = it }, Modifier.weight(1f), label = { Text("Longitudine") }, singleLine = true,
            )
        }
        OutlinedTextField(
            model.zone, { model.zone = it }, Modifier.fillMaxWidth(), label = { Text("Fuso orario (facoltativo)") },
            supportingText = { Text("Se vuoto, viene ricavato dalle coordinate.") }, singleLine = true,
        )
        Button(model::useCoordinates) { Text("Usa queste coordinate") }
    }
}

@Composable
private fun PeriodSection(model: NewCalendarViewModel) = Section("Periodo") {
    var picking by remember { mutableStateOf<String?>(null) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ picking = "start" }, Modifier.weight(1f)) { Text("Dal ${Texts.date(model.start)}") }
        OutlinedButton({ picking = "end" }, Modifier.weight(1f)) { Text("Al ${Texts.date(model.end)}") }
    }
    Muted("La data finale può essere futura: i giorni si colorano man mano che passano.")
    when (picking) {
        "start" -> PickDate(model.start, { model.start = it }) { picking = null }
        "end" -> PickDate(model.end, { model.end = it }) { picking = null }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickDate(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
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
