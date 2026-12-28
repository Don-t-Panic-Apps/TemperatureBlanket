package io.github.giuliorossetti.temperatureblanket

import android.app.Application
import android.content.Context
import io.github.giuliorossetti.temperatureblanket.api.OpenMeteoClient
import io.github.giuliorossetti.temperatureblanket.api.WeatherApi
import io.github.giuliorossetti.temperatureblanket.data.AppDatabase
import io.github.giuliorossetti.temperatureblanket.data.CalendarRepository
import io.github.giuliorossetti.temperatureblanket.location.DeviceLocation
import io.github.giuliorossetti.temperatureblanket.sync.Notifier
import io.github.giuliorossetti.temperatureblanket.sync.SyncEngine
import io.github.giuliorossetti.temperatureblanket.sync.SyncScheduler
import java.time.Clock

/** Dipendenze dell'app, costruite a mano: sono poche e non giustificano un framework. */
class AppContainer(
    context: Context,
    val database: AppDatabase = AppDatabase.open(context),
    val api: WeatherApi = OpenMeteoClient(),
    val clock: Clock = Clock.systemUTC(),
) {
    val repository = CalendarRepository(database, clock)
    val engine = SyncEngine(database, api, clock)
    val scheduler = SyncScheduler(context)
    val notifier = Notifier(context, repository)
    val deviceLocation = DeviceLocation(context)
}

class BlanketApplication : Application() {
    private var override: AppContainer? = null
    private val default by lazy { AppContainer(this) }

    var container: AppContainer
        get() = override ?: default
        set(value) {
            override = value
        }
}
