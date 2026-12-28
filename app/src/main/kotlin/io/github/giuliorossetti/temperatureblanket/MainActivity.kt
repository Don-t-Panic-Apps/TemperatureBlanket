package io.github.giuliorossetti.temperatureblanket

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
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var requestedCalendar by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) readIntent(intent)
        val container = (application as BlanketApplication).container
        setContent {
            BlanketTheme {
                BlanketApp(container, requestedCalendar, onRequestHandled = { requestedCalendar = null })
            }
        }
        lifecycleScope.launch {
            if (container.repository.hasActive()) {
                container.scheduler.ensurePeriodic()
                container.scheduler.catchUp()
            }
        }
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
