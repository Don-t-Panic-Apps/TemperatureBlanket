package io.github.giuliorossetti.temperatureblanket.sync

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.giuliorossetti.temperatureblanket.MainActivity
import io.github.giuliorossetti.temperatureblanket.R
import io.github.giuliorossetti.temperatureblanket.data.CalendarRepository
import io.github.giuliorossetti.temperatureblanket.ui.Texts
import java.time.LocalDate
import kotlinx.coroutines.flow.first

class Notifier(private val context: Context, private val repository: CalendarRepository) {

    fun isAllowed(): Boolean {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Una sola notifica per gruppo di giorni; senza permesso resta l'avviso dentro l'app. */
    @SuppressLint("MissingPermission")
    suspend fun notifyColored(calendarId: Long, dates: List<LocalDate>) {
        if (dates.isEmpty() || !isAllowed()) return
        val view = repository.observe(calendarId).first() ?: return
        val single = dates.singleOrNull()?.let { view.days[it] }
        val text = when {
            single?.value != null && single.band != null && view.scale != null ->
                "${Texts.date(single.date)}: ${Texts.temperature(single.value)}, fascia " +
                    Texts.band(view.scale.definition, single.band)
            else -> "${dates.size} nuovi giorni colorati, dal ${Texts.date(dates.first())} al ${Texts.date(dates.last())}"
        }
        createChannel()
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_CALENDAR_ID, calendarId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context, calendarId.toInt(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(view.calendar.name)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(calendarId.toInt(), notification)
    }

    private fun createChannel() {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Nuovi giorni colorati", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    private companion object {
        const val CHANNEL = "colored-days"
    }
}
