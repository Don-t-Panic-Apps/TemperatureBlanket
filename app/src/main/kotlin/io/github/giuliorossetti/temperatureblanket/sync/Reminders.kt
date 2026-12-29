package io.github.giuliorossetti.temperatureblanket.sync

import android.content.Context
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.giuliorossetti.temperatureblanket.BlanketApplication
import io.github.giuliorossetti.temperatureblanket.core.Reminder
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/** Conserva il promemoria e ne pianifica una sola occorrenza alla volta. */
class Reminders(private val context: Context, private val clock: Clock) {
    private val preferences = context.getSharedPreferences("reminder", Context.MODE_PRIVATE)

    var current: Reminder
        get() = Reminder(
            preferences.getBoolean("enabled", Reminder.default.enabled),
            LocalTime.ofSecondOfDay(preferences.getInt("time", Reminder.default.time.toSecondOfDay()).toLong()),
            preferences.getInt("day", DayOfWeek.SUNDAY.value).takeIf { it > 0 }?.let(DayOfWeek::of),
        )
        set(value) {
            preferences.edit {
                putBoolean("enabled", value.enabled)
                putInt("time", value.time.toSecondOfDay())
                putInt("day", value.day?.value ?: 0)
            }
            schedule(ExistingWorkPolicy.REPLACE)
        }

    /** @param policy dall'interno del lavoro stesso si accoda, perché sostituirlo lo interromperebbe */
    fun schedule(policy: ExistingWorkPolicy) {
        val manager = WorkManager.getInstance(context)
        val reminder = current
        if (!reminder.enabled) {
            manager.cancelUniqueWork(NAME)
            return
        }
        val now = ZonedDateTime.ofInstant(clock.instant(), ZoneId.systemDefault())
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(Duration.between(now, reminder.next(now)).toMillis(), TimeUnit.MILLISECONDS).build()
        manager.enqueueUniqueWork(NAME, policy, request)
    }

    private companion object {
        const val NAME = "reminder"
    }
}

class ReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as BlanketApplication).container
        if (!container.reminders.current.enabled) return Result.success()
        val views = container.repository.observeIds().first().mapNotNull { container.repository.observe(it).first() }
        // Chi è in pari non viene disturbato.
        views.maxByOrNull { view -> view.rows.count { !it.marked } }?.takeIf { it.todo.isNotEmpty() }?.let(container.notifier::remind)
        container.reminders.schedule(ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}
