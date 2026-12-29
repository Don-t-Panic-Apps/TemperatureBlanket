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
import io.github.giuliorossetti.temperatureblanket.AppLanguage
import io.github.giuliorossetti.temperatureblanket.core.Language
import io.github.giuliorossetti.temperatureblanket.core.Reminder
import io.github.giuliorossetti.temperatureblanket.core.t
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

    fun export(resolver: ContentResolver, uri: Uri) = run(t("Fatto: il tuo lavoro è al sicuro. Tieni il file in un posto che non sia questo telefono.", "Done: your work is safe. Keep the file somewhere other than this phone.")) {
        container.backup.export(resolver.openOutputStream(uri, "wt") ?: throw IOException())
    }

    fun restore(resolver: ContentResolver, uri: Uri) = run(t("Bentornati! È tutto al suo posto.", "Welcome back! Everything is in its place.")) {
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
                t("${e.message} I lavori di adesso non sono stati toccati.", "${e.message} Your current projects haven't been touched.")
            } catch (_: IOException) {
                t("Non riesco a usare quel file. Provane un altro.", "I can't use that file. Try another one.")
            } finally {
                busy = false
            }
        }
    }
}

private val dayNames get() = listOf(t("lunedì", "Monday"), t("martedì", "Tuesday"), t("mercoledì", "Wednesday"), t("giovedì", "Thursday"), t("venerdì", "Friday"), t("sabato", "Saturday"), t("domenica", "Sunday"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit, onLanguageChanged: () -> Unit) {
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

    Scaffold(topBar = { BackBar(t("Impostazioni", "Settings"), onBack) }) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Section(t("Metti al sicuro il lavoro", "Keep your work safe")) {
                Text(t("Una copia con lavori, righe fatte, lana e ricordi. Falla ogni tanto, e sempre prima di cambiare telefono.", "A copy with projects, finished rows, yarn and memories. Make one now and then, and always before changing phone."))
                BigButton(t("Salva una copia", "Save a copy"), enabled = !model.busy) { save.launch("temperature-blanket-${LocalDate.now(container.clock)}.zip") }
                SoftButton(t("Recupera da una copia", "Restore from a copy"), Modifier.fillMaxWidth(), enabled = !model.busy) {
                    open.launch(arrayOf("application/zip", "application/octet-stream"))
                }
                model.message?.let { Panel { Text(it) } }
            }
            Section(t("Un promemoria gentile", "A gentle reminder")) {
                val mode = if (!reminder.enabled) t("Mai", "Never") else if (reminder.day == null) t("Ogni giorno", "Every day") else t("Ogni settimana", "Every week")
                Choices(listOf(t("Mai", "Never"), t("Ogni giorno", "Every day"), t("Ogni settimana", "Every week")), mode, { it }) {
                    remind(
                        when (it) {
                            t("Mai", "Never") -> reminder.copy(enabled = false)
                            t("Ogni giorno", "Every day") -> reminder.copy(enabled = true, day = null)
                            else -> reminder.copy(enabled = true, day = reminder.day ?: DayOfWeek.SUNDAY)
                        },
                    )
                }
                if (reminder.enabled) {
                    reminder.day?.let { day ->
                        Choices(DayOfWeek.entries, day, { dayNames[it.value - 1] }) { remind(reminder.copy(day = it)) }
                    }
                    SoftButton(t("Alle ${Texts.time(reminder.time)}", "At ${Texts.time(reminder.time)}")) { pickingTime = true }
                    Muted(t("Arriva solo se c'è qualcosa da lavorare, più o meno a quell'ora.", "It only comes when there's something to work on, around that time."))
                }
            }
            Tucked(t("La tua privacy", "Your privacy")) {
                Text(t("Lavori, note e foto restano sul telefono. Non c'è un account, non c'è pubblicità e nessuno conta che cosa fai nell'app.", "Projects, notes and photos stay on your phone. There's no account, no ads, and nobody tracks what you do in the app."))
                Text(t("Per sapere che tempo ha fatto, l'app manda a Open-Meteo le coordinate del posto scelto e le date. Se cerchi una città, manda anche quello che scrivi. Se usi «Sono qui adesso», la posizione viene prima arrotondata a qualche chilometro.", "To find out what the weather did, the app sends Open-Meteo the coordinates of the place you chose and the dates. If you search for a town, it sends what you type too. If you use “I'm here now”, your location is first rounded to a few kilometres."))
                Text(t("Come ogni servizio in rete, Open-Meteo vede l'indirizzo internet da cui arriva la richiesta. I negozi si aprono nel browser, solo quando li tocchi.", "Like any online service, Open-Meteo sees the internet address the request comes from. Shops open in your browser, only when you tap them."))
                Text(t("Se nel telefono è attivo il backup di Google, una copia dei lavori, senza foto, finisce nel tuo account Google. Per cancellare tutto basta eliminare i lavori o togliere l'app; il backup si gestisce dalle impostazioni del telefono.", "If Google backup is on, a copy of your projects, without photos, goes to your own Google account. To erase everything, delete your projects or remove the app; you manage the backup in your phone's settings."))
            }
            Section(t("In che lingua parliamo?", "Which language shall we speak?")) {
                val context = LocalContext.current
                Choices(
                    listOf(null) + Language.entries, AppLanguage.chosen(context),
                    { it?.ownName ?: t("Quella del telefono", "The phone's language") },
                ) {
                    AppLanguage.choose(context, it)
                    onLanguageChanged()
                }
            }
        }
    }
    restoring?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text(t("Recupero la copia?", "Restore the copy?")) },
            text = { Text(t("Prende il posto di tutti i lavori che ci sono adesso. Se ti servono, salvane prima una copia.", "It takes the place of all your current projects. If you need them, save a copy first.")) },
            confirmButton = {
                TextButton({
                    restoring = null
                    model.restore(resolver, uri)
                }) { Text(t("Recupera", "Restore")) }
            },
            dismissButton = { TextButton({ restoring = null }) { Text(t("Annulla", "Cancel")) } },
        )
    }
    if (pickingTime) {
        val state = rememberTimePickerState(reminder.time.hour, reminder.time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            title = { Text(t("A che ora?", "At what time?")) },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton({
                    pickingTime = false
                    remind(reminder.copy(time = LocalTime.of(state.hour, state.minute)))
                }) { Text(t("Va bene", "OK")) }
            },
            dismissButton = { TextButton({ pickingTime = false }) { Text(t("Annulla", "Cancel")) } },
        )
    }
}
