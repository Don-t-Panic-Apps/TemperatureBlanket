package io.github.giuliorossetti.temperatureblanket

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import io.github.giuliorossetti.temperatureblanket.api.OpenMeteoClient
import io.github.giuliorossetti.temperatureblanket.api.WeatherApi
import io.github.giuliorossetti.temperatureblanket.core.YarnCatalog
import io.github.giuliorossetti.temperatureblanket.data.AppDatabase
import io.github.giuliorossetti.temperatureblanket.data.Backup
import io.github.giuliorossetti.temperatureblanket.data.CalendarRepository
import io.github.giuliorossetti.temperatureblanket.data.PhotoStore
import io.github.giuliorossetti.temperatureblanket.location.DeviceLocation
import io.github.giuliorossetti.temperatureblanket.sync.Notifier
import io.github.giuliorossetti.temperatureblanket.sync.Reminders
import io.github.giuliorossetti.temperatureblanket.sync.SyncEngine
import io.github.giuliorossetti.temperatureblanket.sync.SyncScheduler
import io.github.giuliorossetti.temperatureblanket.ui.Exporter
import io.github.giuliorossetti.temperatureblanket.widget.BlanketWidget
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Dipendenze dell'app, costruite a mano: sono poche e non giustificano un framework. */
class AppContainer(
    private val context: Context,
    val database: AppDatabase = AppDatabase.open(context),
    val api: WeatherApi = OpenMeteoClient(),
    val clock: Clock = Clock.systemUTC(),
) {
    val repository = CalendarRepository(database, clock)
    val engine = SyncEngine(database, api, clock)
    val scheduler = SyncScheduler(context)
    val notifier = Notifier(context, repository)
    val deviceLocation = DeviceLocation(context)
    val photos = PhotoStore(context)
    val backup = Backup(database, photos, repository, clock)
    val reminders = Reminders(context, clock)
    val exporter = Exporter(context)

    suspend fun refreshWidget() = BlanketWidget.refresh(context, repository)

    private val catalog by lazy { context.assets.open("filati.tsv").bufferedReader().useLines(YarnCatalog::parse) }

    /** Cartelle colori dei filati in commercio, lette la prima volta che servono. */
    suspend fun yarnCatalog(): YarnCatalog = withContext(Dispatchers.Default) { catalog }
}

class BlanketApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLanguage.apply(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLanguage.apply(this, newConfig)
    }

    private var override: AppContainer? = null
    private val default by lazy { AppContainer(this) }

    var container: AppContainer
        get() = override ?: default
        set(value) {
            override = value
        }
}
