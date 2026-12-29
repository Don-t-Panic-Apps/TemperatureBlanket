package io.github.giuliorossetti.temperatureblanket.widget

import io.github.giuliorossetti.temperatureblanket.core.t
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import io.github.giuliorossetti.temperatureblanket.BlanketApplication
import io.github.giuliorossetti.temperatureblanket.MainActivity
import io.github.giuliorossetti.temperatureblanket.R
import io.github.giuliorossetti.temperatureblanket.data.CalendarRepository
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.ui.Texts
import io.github.giuliorossetti.temperatureblanket.ui.sheepBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** La pecorella sulla schermata iniziale, con la sciarpa del prossimo colore. */
class BlanketWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                refresh(context, (context.applicationContext as BlanketApplication).container.repository)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val BERRY = 0xFFB24A6C.toInt()

        suspend fun refresh(context: Context, repository: CalendarRepository) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, BlanketWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, render(context, repository))
        }

        suspend fun render(context: Context, repository: CalendarRepository): RemoteViews {
            val views = repository.observeIds().first().mapNotNull { repository.observe(it).first() }
            // Prima una coperta con qualcosa da fare, altrimenti la più recente.
            val view = views.firstOrNull { it.nextRow != null } ?: views.firstOrNull()
            val (title, text) = describe(view)
            val scarf = view?.let { it.nextRow ?: it.rows.lastOrNull() }?.colors?.lastOrNull() ?: BERRY
            val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            view?.let { open.putExtra(MainActivity.EXTRA_CALENDAR_ID, it.calendar.id) }
            return RemoteViews(context.packageName, R.layout.widget_blanket).apply {
                setImageViewBitmap(R.id.widget_sheep, sheepBitmap(240, scarf))
                setTextViewText(R.id.widget_title, title)
                setTextViewText(R.id.widget_text, text)
                setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(context, -2, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
            }
        }

        private fun describe(view: CalendarView?): Pair<String, String> {
            if (view == null) return t("Cominciamo?", "Shall we begin?") to t("Tocca per il tuo primo lavoro", "Tap for your first project")
            val next = view.nextRow ?: return view.calendar.name to if (view.rows.isEmpty()) t("Aspetta il primo colore", "Waiting for the first colour") else t("Sei in pari", "All caught up")
            val names = view.scale?.names.orEmpty()
            return Texts.capitalize(next.bands.joinToString(t(" e ", " and ")) { names[it] }) to "${Texts.degrees(next.value ?: 0.0)}, ${Texts.shortDate(next.date)}"
        }
    }
}
