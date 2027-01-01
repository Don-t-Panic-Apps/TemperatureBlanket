package io.github.giuliorossetti.temperatureblanket

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import io.github.giuliorossetti.temperatureblanket.ui.BlanketApp
import io.github.giuliorossetti.temperatureblanket.ui.BlanketTheme
import io.github.giuliorossetti.temperatureblanket.ui.Opening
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
        // Solo partendo da zero: chi arriva da una notifica o dal widget va dritto al suo lavoro.
        val welcome = savedInstanceState == null && requestedCalendar == null && ValueAnimator.areAnimatorsEnabled()
        setContent {
            BlanketTheme {
                var opening by rememberSaveable { mutableStateOf(welcome) }
                Box {
                    BlanketApp(container, requestedCalendar, onRequestHandled = { requestedCalendar = null }, onLanguageChanged = ::recreate)
                    if (opening) Opening { opening = false }
                }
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
