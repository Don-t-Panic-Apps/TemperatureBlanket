package io.github.giuliorossetti.temperatureblanket

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.giuliorossetti.temperatureblanket.location.DeviceLocation
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class DeviceLocationTest {
    private val app = ApplicationProvider.getApplicationContext<BlanketApplication>()
    private val manager = app.getSystemService(LocationManager::class.java)
    private val device = DeviceLocation(app)

    @Before
    fun onlyGps() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(manager).setLocationEnabled(true)
        shadowOf(manager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        shadowOf(manager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        // Il telefono è acceso da due giorni.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofDays(2))
    }

    private fun place(age: Duration = Duration.ZERO) = Location(LocationManager.GPS_PROVIDER).apply {
        latitude = 43.72
        longitude = 10.40
        accuracy = 20f
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - age.toNanos()
    }

    private fun ask() = CoroutineScope(Dispatchers.Main.immediate).async { device.current() }

    @Test
    fun `con il solo gps acceso la posizione arriva`() {
        val answer = ask()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(answer.isCompleted)
        shadowOf(manager).simulateLocation(place())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(43.72, answer.getCompleted()!!.latitude, 1e-9)
    }

    @Test
    fun `una posizione di poco fa basta subito e una vecchia fa da riserva`() {
        shadowOf(manager).setLastKnownLocation(LocationManager.GPS_PROVIDER, place(Duration.ofMinutes(30)))
        assertTrue(ask().isCompleted)

        shadowOf(manager).setLastKnownLocation(LocationManager.GPS_PROVIDER, place(Duration.ofHours(20)))
        val answer = ask()
        assertFalse(answer.isCompleted)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31))
        assertEquals(43.72, answer.getCompleted()!!.latitude, 1e-9)
    }

    @Test
    fun `se nessuno risponde si smette di aspettare`() {
        val answer = ask()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31))
        assertNull(answer.getCompleted())
        shadowOf(manager).setLocationEnabled(false)
        assertFalse(device.isEnabled())
    }
}
