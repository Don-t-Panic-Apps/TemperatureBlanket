package io.github.giuliorossetti.temperatureblanket.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.giuliorossetti.temperatureblanket.BlanketApplication
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class SyncState { IDLE, WAITING, RUNNING }

class SyncScheduler(private val context: Context) {
    // Creato al primo uso: nei test WorkManager viene inizializzato dopo l'applicazione.
    private val workManager get() = WorkManager.getInstance(context)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Controllo ricorrente: WorkManager lo conserva dopo riavvii e recupera le esecuzioni saltate. */
    fun ensurePeriodic() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(PERIOD_HOURS, TimeUnit.HOURS)
            .setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancelPeriodic() {
        workManager.cancelUniqueWork(PERIODIC)
    }

    /** Aggiornamento di un calendario appena possibile; sostituisce un tentativo in attesa. */
    fun syncNow(calendarId: Long, force: Boolean) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(workDataOf(SyncWorker.CALENDAR_ID to calendarId, SyncWorker.FORCE to force))
            .setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniqueWork(oneTime(calendarId), ExistingWorkPolicy.REPLACE, request)
    }

    /** Recupero all'apertura dell'app, se quello periodico è in ritardo. */
    fun catchUp() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build()
        workManager.enqueueUniqueWork(CATCH_UP, ExistingWorkPolicy.KEEP, request)
    }

    /** Storico per la stima dei gomitoli: parte solo quando serve e si conserva per le volte successive. */
    fun prepareEstimate(calendarId: Long) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(workDataOf(SyncWorker.CALENDAR_ID to calendarId, SyncWorker.ESTIMATE to true))
            .setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniqueWork(estimate(calendarId), ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(calendarId: Long) {
        workManager.cancelUniqueWork(oneTime(calendarId))
        workManager.cancelUniqueWork(estimate(calendarId))
    }

    fun observe(calendarId: Long): Flow<SyncState> =
        workManager.getWorkInfosForUniqueWorkFlow(oneTime(calendarId)).map { infos ->
            when {
                infos.any { it.state == WorkInfo.State.RUNNING } -> SyncState.RUNNING
                infos.any { !it.state.isFinished } -> SyncState.WAITING
                else -> SyncState.IDLE
            }
        }

    private fun estimate(calendarId: Long) = "estimate-$calendarId"
    private fun oneTime(calendarId: Long) = "sync-$calendarId"

    companion object {
        const val PERIODIC = "periodic-sync"
        private const val CATCH_UP = "catch-up"
        private const val PERIOD_HOURS = 6L
        private const val BACKOFF_MINUTES = 1L
    }
}

class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as BlanketApplication).container
        val requested = inputData.getLong(CALENDAR_ID, ALL)
        if (inputData.getBoolean(ESTIMATE, false)) {
            val again = container.engine.prepareEstimate(requested)
            return if (!again) Result.success() else if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
        val ids = if (requested == ALL) container.database.calendars().activeIds() else listOf(requested)
        var retry = false
        for (id in ids) {
            val result = container.engine.sync(id, inputData.getBoolean(FORCE, false))
            retry = retry || result.retry
            if (result.newlyColored.isNotEmpty()) container.notifier.notifyColored(id, result.newlyColored)
        }
        container.refreshWidget()
        // Concluso o interrotto ogni calendario, non resta nulla da pianificare.
        if (!container.repository.hasActive()) container.scheduler.cancelPeriodic()
        return when {
            !retry -> Result.success()
            runAttemptCount < MAX_ATTEMPTS -> Result.retry()
            // Il controllo periodico riprenderà comunque dai giorni mancanti.
            else -> Result.failure()
        }
    }

    companion object {
        const val CALENDAR_ID = "calendarId"
        const val FORCE = "force"
        const val ESTIMATE = "estimate"
        private const val ALL = -1L
        private const val MAX_ATTEMPTS = 6
    }
}
