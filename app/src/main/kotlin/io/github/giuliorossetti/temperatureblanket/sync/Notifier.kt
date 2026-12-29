package io.github.giuliorossetti.temperatureblanket.sync

import io.github.giuliorossetti.temperatureblanket.core.t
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
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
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
    suspend fun notifyColored(calendarId: Long, dates: List<LocalDate>) {
        if (dates.isEmpty() || !isAllowed()) return
        val view = repository.observe(calendarId).first() ?: return
        // Con una riga a settimana si avvisa quando la settimana è completa, non ogni giorno.
        val rows = dates.mapNotNull(view::rowAt).distinctBy { it.date }
        if (rows.isEmpty()) return
        val single = rows.singleOrNull()
        val text = when {
            single?.value != null && view.scale != null ->
                single.bands.joinToString(t(" e ", " and ")) { view.scale.names[it] }.let { colors ->
                    val day = "${Texts.longDate(single.date)}, ${Texts.degrees(single.value)}"
                    t("$day: tocca a $colors.", "$day: it's time for $colors.")
                }
            else -> t("${rows.size} colori nuovi, dal ${Texts.date(rows.first().date)} al ${Texts.date(rows.last().date)}. Con calma, un punto alla volta.", "${rows.size} new colours, from ${Texts.date(rows.first().date)} to ${Texts.date(rows.last().date)}. No rush, one stitch at a time.")
        }
        post(calendarId, CHANNEL, t("Colori nuovi", "New colours"), calendarId.toInt(), view.calendar.name, text)
    }

    /** Un invito, mai un rimprovero. */
    fun remind(view: CalendarView) {
        val run = view.todo.firstOrNull() ?: return
        val names = view.scale?.names ?: return
        val text = run {
            val work = Texts.work(view.blanket, names, run)
            val verb = if (work.startsWith("un") && "," !in work) "c'è" else "ci sono"
            t("Quando hai voglia $verb $work.", "Whenever you feel like it: $work.")
        }
        post(view.calendar.id, REMINDERS, t("Promemoria", "Reminder"), REMINDER_ID, t("Un po' di tempo per ${view.calendar.name}?", "A little time for ${view.calendar.name}?"), text)
    }

    @SuppressLint("MissingPermission") // isAllowed controlla il permesso.
    private fun post(calendarId: Long, channel: String, channelName: String, id: Int, title: String, text: String) {
        if (!isAllowed()) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_CALENDAR_ID, calendarId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context, calendarId.toInt(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    private companion object {
        const val CHANNEL = "colored-days"
        const val REMINDERS = "reminders"

        /** Fuori dagli identificatori dei calendari, che partono da 1. */
        const val REMINDER_ID = -1
    }
}
