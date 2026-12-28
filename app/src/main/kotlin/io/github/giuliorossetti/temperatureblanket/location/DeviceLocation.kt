package io.github.giuliorossetti.temperatureblanket.location

import android.Manifest
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Lettura singola della posizione approssimativa, senza Google Play Services. */
class DeviceLocation(private val context: Context) {

    @RequiresPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
    suspend fun current(): Location? {
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = manager.getProviders(true)
        // Con il solo permesso approssimativo il GPS non è utilizzabile su tutte le versioni.
        val provider = listOf("fused", LocationManager.NETWORK_PROVIDER).firstOrNull(providers::contains)
        val fresh = provider?.let { withTimeoutOrNull(TIMEOUT_MILLIS) { read(manager, it) } }
        return fresh ?: provider?.let(manager::getLastKnownLocation)
    }

    @RequiresPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
    private suspend fun read(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) {
                if (continuation.isActive) continuation.resume(it)
            }
        }

    private companion object {
        const val TIMEOUT_MILLIS = 20_000L
    }
}
