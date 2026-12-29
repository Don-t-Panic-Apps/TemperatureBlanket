package io.github.giuliorossetti.temperatureblanket.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import io.github.giuliorossetti.temperatureblanket.AppContainer

/**
 * Pila di schermate salvabile: "home", "new/<visita>", "calendar/<id>", "scale/<id>/<visita>",
 * "shades/<id>", "work/<id>", "settings".
 * La visita distingue le aperture successive, che devono ripartire da un modulo pulito.
 */
@Composable
fun BlanketApp(container: AppContainer, requestedCalendar: Long?, onRequestHandled: () -> Unit, onLanguageChanged: () -> Unit = {}) {
    var stack by rememberSaveable { mutableStateOf<List<String>>(arrayListOf("home")) }
    val holder = rememberSaveableStateHolder()
    fun open(route: String) {
        stack = ArrayList(stack + route)
    }
    fun back() {
        if (stack.size > 1) {
            holder.removeState(stack.last())
            stack = ArrayList(stack.dropLast(1))
        }
    }

    LaunchedEffect(requestedCalendar) {
        if (requestedCalendar != null) {
            stack = arrayListOf("home", "calendar/$requestedCalendar")
            onRequestHandled()
        }
    }
    BackHandler(enabled = stack.size > 1) { back() }

    val route = stack.last()
    val id = route.split('/').getOrNull(1)?.toLongOrNull()
    // Tornando indietro ogni schermata ritrova scheda, scorrimento e testo com'erano.
    holder.SaveableStateProvider(route) {
        when {
            route.startsWith("new/") -> NewCalendarScreen(
                container,
                key = route,
                onBack = ::back,
                onCreated = { stack = arrayListOf("home", "calendar/$it") },
            )
            route.startsWith("calendar/") && id != null -> CalendarScreen(
                container, id, onBack = ::back, onEditScale = { open("scale/$id/${System.nanoTime()}") },
                onShades = { open("shades/$id") }, onWork = { open("work/$id") },
            )
            route == "settings" -> SettingsScreen(container, onBack = ::back, onLanguageChanged)
            route.startsWith("work/") && id != null -> WorkScreen(container, id, onBack = ::back)
            route.startsWith("shades/") && id != null -> ShadesScreen(container, id, onBack = ::back)
            route.startsWith("scale/") && id != null -> ScaleScreen(container, id, key = route, onBack = ::back)
            else -> HomeScreen(
                container, onOpen = { open("calendar/$it") }, onNew = { open("new/${System.nanoTime()}") },
                onSettings = { open("settings") },
            )
        }
    }
}
