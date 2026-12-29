package io.github.giuliorossetti.temperatureblanket.ui

import android.Manifest
import android.content.ContentResolver
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.giuliorossetti.temperatureblanket.AppContainer
import io.github.giuliorossetti.temperatureblanket.core.Reminder
import io.github.giuliorossetti.temperatureblanket.data.BackupException
import java.io.IOException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var reminder by mutableStateOf(container.reminders.current)
        private set

    fun remind(changed: Reminder) {
        reminder = changed
        container.reminders.current = changed
    }

    fun export(resolver: ContentResolver, uri: Uri) = run("Fatto: la tua coperta è al sicuro. Tieni il file in un posto che non sia questo telefono.") {
        container.backup.export(resolver.openOutputStream(uri, "wt") ?: throw IOException())
    }

    fun restore(resolver: ContentResolver, uri: Uri) = run("Bentornate, coperte! È tutto al suo posto.") {
        container.repository.observeIds().first().forEach(container.scheduler::cancel)
        (resolver.openInputStream(uri) ?: throw IOException()).use { container.backup.restore(it) }
        if (container.repository.hasActive()) {
            container.scheduler.ensurePeriodic()
            container.scheduler.catchUp()
        }
    }

    private fun run(success: String, block: suspend () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            message = try {
                block()
                success
            } catch (e: BackupException) {
                "${e.message} Le coperte di adesso non sono state toccate."
            } catch (_: IOException) {
                "Non riesco a usare quel file. Provane un altro."
            } finally {
                busy = false
            }
        }
    }
}

private val dayNames = listOf("lunedì", "martedì", "mercoledì", "giovedì", "venerdì", "sabato", "domenica")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val model = viewModel { SettingsViewModel(container) }
    val resolver = LocalContext.current.contentResolver
    val save = rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri -> uri?.let { model.export(resolver, it) } }
    var restoring by remember { mutableStateOf<Uri?>(null) }
    val open = rememberLauncherForActivityResult(OpenDocument()) { restoring = it }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { }
    var pickingTime by remember { mutableStateOf(false) }
    val reminder = model.reminder

    fun remind(changed: Reminder) {
        model.remind(changed)
        if (changed.enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !container.notifier.isAllowed()) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(topBar = { BackBar("Impostazioni", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Section("Metti al sicuro il lavoro") {
                Text("Una copia con coperte, righe fatte, lana e ricordi. Falla ogni tanto, e sempre prima di cambiare telefono.")
                BigButton("Salva una copia", enabled = !model.busy) { save.launch("temperature-blanket-${LocalDate.now(container.clock)}.zip") }
                SoftButton("Recupera da una copia", Modifier.fillMaxWidth(), enabled = !model.busy) {
                    open.launch(arrayOf("application/zip", "application/octet-stream"))
                }
                model.message?.let { Panel { Text(it) } }
            }
            Section("Un promemoria gentile") {
                val mode = if (!reminder.enabled) "Mai" else if (reminder.day == null) "Ogni giorno" else "Ogni settimana"
                Choices(listOf("Mai", "Ogni giorno", "Ogni settimana"), mode, { it }) {
                    remind(
                        when (it) {
                            "Mai" -> reminder.copy(enabled = false)
                            "Ogni giorno" -> reminder.copy(enabled = true, day = null)
                            else -> reminder.copy(enabled = true, day = reminder.day ?: DayOfWeek.SUNDAY)
                        },
                    )
                }
                if (reminder.enabled) {
                    reminder.day?.let { day ->
                        Choices(DayOfWeek.entries, day, { dayNames[it.value - 1] }) { remind(reminder.copy(day = it)) }
                    }
                    SoftButton("Alle ${Texts.time(reminder.time)}") { pickingTime = true }
                    Muted("Arriva solo se c'è qualcosa da lavorare, più o meno a quell'ora.")
                }
            }
        }
    }
    restoring?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text("Recupero la copia?") },
            text = { Text("Prende il posto di tutte le coperte che ci sono adesso. Se ti servono, salvane prima una copia.") },
            confirmButton = {
                TextButton({
                    restoring = null
                    model.restore(resolver, uri)
                }) { Text("Recupera") }
            },
            dismissButton = { TextButton({ restoring = null }) { Text("Annulla") } },
        )
    }
    if (pickingTime) {
        val state = rememberTimePickerState(reminder.time.hour, reminder.time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            title = { Text("A che ora?") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton({
                    pickingTime = false
                    remind(reminder.copy(time = LocalTime.of(state.hour, state.minute)))
                }) { Text("Va bene") }
            },
            dismissButton = { TextButton({ pickingTime = false }) { Text("Annulla") } },
        )
    }
}
