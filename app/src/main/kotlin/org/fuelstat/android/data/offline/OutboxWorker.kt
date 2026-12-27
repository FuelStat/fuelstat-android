package org.fuelstat.android.data.offline

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.fuelstat.android.FuelstatApplication
import org.fuelstat.core.sync.OutboxRun
import java.util.concurrent.TimeUnit

/** Sends waiting entries when there is a network, also while the app is closed. */
class OutboxWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as FuelstatApplication).container
        return when (container.outbox.flush(plan = false).end) {
            // A pause the server asked for is stored with the entry, so a repetition that comes too early sends nothing.
            OutboxRun.End.Offline, is OutboxRun.End.Paused -> Result.retry()
            // After signing in again the app starts the next run itself.
            OutboxRun.End.Done, OutboxRun.End.SignedOut -> Result.success()
        }
    }
}

class WorkManagerScheduler(private val context: Context) : OutboxScheduler {
    override fun schedule(delaySeconds: Long, restart: Boolean) {
        val request = OneTimeWorkRequestBuilder<OutboxWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .build()
        val policy = if (restart) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, policy, request)
    }

    override fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    private companion object {
        const val WORK_NAME = "outbox"
    }
}
