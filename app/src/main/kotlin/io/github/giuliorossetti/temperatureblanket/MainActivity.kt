package io.github.giuliorossetti.temperatureblanket

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import io.github.giuliorossetti.temperatureblanket.ui.BlanketApp
import io.github.giuliorossetti.temperatureblanket.ui.BlanketTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Sopravvive alla schermata: aggiorna il widget anche mentre l'activity si chiude. */
private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)

class MainActivity : ComponentActivity() {
    private var requestedCalendar by mutableStateOf<Long?>(null)

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) readIntent(intent)
        val container = (application as BlanketApplication).container
        setContent {
            BlanketTheme {
                BlanketApp(container, requestedCalendar, onRequestHandled = { requestedCalendar = null }, onLanguageChanged = ::recreate)
            }
        }
        lifecycleScope.launch {
            if (container.repository.hasActive()) {
                container.scheduler.ensurePeriodic()
                container.scheduler.catchUp()
            }
        }
    }

    /** Uscendo dall'app il widget riflette subito le righe appena fatte. */
    override fun onStop() {
        super.onStop()
        val container = (application as BlanketApplication).container
        background.launch { container.refreshWidget() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent) {
        requestedCalendar = intent.getLongExtra(EXTRA_CALENDAR_ID, -1L).takeIf { it >= 0 }
    }

    companion object {
        const val EXTRA_CALENDAR_ID = "calendarId"
    }
}
