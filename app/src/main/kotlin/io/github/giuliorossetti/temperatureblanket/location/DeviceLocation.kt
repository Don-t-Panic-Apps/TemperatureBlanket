package io.github.giuliorossetti.temperatureblanket.location

import android.Manifest
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Lettura singola della posizione, senza Google Play Services. */
class DeviceLocation(private val context: Context) {
    private val manager: LocationManager? = context.getSystemService(LocationManager::class.java)

    fun isEnabled(): Boolean = manager?.let(LocationManagerCompat::isLocationEnabled) == true

    /**
     * Interroga insieme tutti i sensori accesi e tiene la prima risposta: su molti telefoni la rete non dà
     * posizioni e c'è solo il GPS, mentre al chiuso è il GPS a tacere. Se nessuno risponde vale l'ultima
     * posizione nota, più che sufficiente per il meteo.
     */
    @RequiresPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
    suspend fun current(): Location? {
        val manager = manager ?: return null
        val known = manager.allProviders.mapNotNull { allowed { manager.getLastKnownLocation(it) } }
            .maxByOrNull { it.elapsedRealtimeNanos }
        if (known != null && SystemClock.elapsedRealtimeNanos() - known.elapsedRealtimeNanos < RECENT_NANOS) return known
        val providers = manager.getProviders(true) - LocationManager.PASSIVE_PROVIDER
        val fresh = withTimeoutOrNull(TIMEOUT_MILLIS) {
            channelFlow {
                for (provider in providers) launch { read(manager, provider)?.let { send(it) } }
            }.firstOrNull()
        }
        return fresh ?: known
    }

    @RequiresPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
    private suspend fun read(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            val started = allowed {
                LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) {
                    if (continuation.isActive) continuation.resume(it)
                }
            }
            if (started == null && continuation.isActive) continuation.resume(null)
        }

    /** Un sensore che il permesso concesso non copre, o sparito nel frattempo, non deve fermare gli altri. */
    private fun <T> allowed(block: () -> T): T? = try {
        block()
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    companion object {
        private const val TIMEOUT_MILLIS = 30_000L
        private const val RECENT_NANOS = 2 * 3_600_000_000_000L

        /**
         * Da Android 12 basta la posizione approssimativa per ogni sensore. Prima il GPS richiede quella precisa.
         */
        val permission: String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Manifest.permission.ACCESS_COARSE_LOCATION
            else Manifest.permission.ACCESS_FINE_LOCATION
    }
}
