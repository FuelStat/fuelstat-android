package org.fuelstat.android.reminders

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.data.SessionState
import java.time.Duration
import java.time.ZonedDateTime

data class LocalReminderSettings(val enabled: Boolean = false, val leadDays: Int = DEFAULT_LEAD_DAYS) {
    companion object {
        const val DEFAULT_LEAD_DAYS = 7
    }
}

/** Reminders this device shows by itself, without a push service. Off until the user switches them on. */
class LocalReminders(private val container: AppContainer) {
    private val context: Context = container.application
    private val store = container.settings.store

    val settings: Flow<LocalReminderSettings> = store.data.map {
        LocalReminderSettings(it[ENABLED] ?: false, it[LEAD_DAYS] ?: LocalReminderSettings.DEFAULT_LEAD_DAYS)
    }.distinctUntilChanged()

    fun start() {
        container.sessions.onSignOut {
            cancelWork()
            ReminderNotifications.cancelAll(context)
            store.edit {
                it.remove(SENT_DUE)
                it.remove(SENT_ODOMETER)
            }
        }
        container.scope.launch {
            container.sessions.sessionState.collect {
                if (it is SessionState.SignedIn && settings.first().enabled) scheduleDaily(ExistingPeriodicWorkPolicy.KEEP)
            }
        }
        container.scope.launch {
            // Something was recorded: look later whether an odometer value is missing. One check for many changes.
            container.changes.version.drop(1).collect { if (settings.first().enabled) scheduleOdometerCheck() }
        }
    }

    suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[ENABLED] = enabled }
        if (enabled) {
            ReminderNotifications.createChannels(context)
            scheduleDaily(ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE)
        } else {
            cancelWork()
            ReminderNotifications.cancelAll(context)
        }
    }

    suspend fun setLeadDays(days: Int) {
        store.edit { it[LEAD_DAYS] = days }
    }

    internal suspend fun sentDue(): Set<String> = store.data.first()[SENT_DUE].orEmpty()
    internal suspend fun sentOdometer(): Set<String> = store.data.first()[SENT_ODOMETER].orEmpty()

    internal suspend fun saveSentDue(keys: Set<String>) {
        store.edit { it[SENT_DUE] = keys }
    }

    internal suspend fun saveSentOdometer(keys: Set<String>) {
        store.edit { it[SENT_ODOMETER] = keys }
    }

    private fun scheduleDaily(policy: ExistingPeriodicWorkPolicy) {
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(Duration.ofDays(1))
            .setInitialDelay(ReminderPlanner.delayUntilNextRun(ZonedDateTime.now()))
            .setConstraints(ONLINE)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofMinutes(10))
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(DAILY, policy, request)
    }

    private fun scheduleOdometerCheck() {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            // A little later than the limit, so that the entry just saved counts
            .setInitialDelay(ReminderPlanner.ODOMETER_DELAY.plusMinutes(5))
            .setConstraints(ONLINE)
            .setInputData(workDataOf(ReminderWorker.ODOMETER_ONLY to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(ODOMETER, ExistingWorkPolicy.REPLACE, request)
    }

    private fun cancelWork() {
        WorkManager.getInstance(context).run {
            cancelUniqueWork(DAILY)
            cancelUniqueWork(ODOMETER)
        }
    }

    private companion object {
        const val DAILY = "reminders-daily"
        const val ODOMETER = "reminders-odometer"
        val ONLINE = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val ENABLED = booleanPreferencesKey("reminders_enabled")
        val LEAD_DAYS = intPreferencesKey("reminders_lead_days")
        val SENT_DUE = stringSetPreferencesKey("reminders_sent_due")
        val SENT_ODOMETER = stringSetPreferencesKey("reminders_sent_odometer")
    }
}
