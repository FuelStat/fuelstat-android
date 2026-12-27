package org.fuelstat.android.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import org.fuelstat.android.AppContainer
import org.fuelstat.android.FuelstatApplication
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.NotificationPreferences
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleFilter
import org.fuelstat.core.api.allVehicles
import org.fuelstat.core.api.notificationPreferences
import org.fuelstat.core.api.reminders
import org.fuelstat.core.api.timeline
import org.fuelstat.core.api.whoami
import java.time.Instant

/** Loads the due dates of the active vehicles once a day and announces what is new. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as FuelstatApplication).container
        val settings = container.localReminders.settings.first()
        // Without permission nothing is marked as announced, so it still comes once the user allows it
        if (!settings.enabled || !ReminderNotifications.allowed(applicationContext)) return Result.success()
        if (container.sessions.awaitSession() == null) return Result.success()
        return try {
            check(container, settings.leadDays, odometerOnly = inputData.getBoolean(ODOMETER_ONLY, false))
            Result.success()
        } catch (e: ApiException) {
            val temporary = e is ApiException.Network || (e is ApiException.Http && (e.status >= 500 || e.status == 429))
            if (temporary && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
        }
    }

    private suspend fun check(container: AppContainer, leadDays: Int, odometerOnly: Boolean) {
        val api = container.sessions.api()
        val preferences = api.notificationPreferences()
        val vehicles = api.allVehicles(VehicleFilter.ACTIVE).filterNot { it.isArchived }
        if (!odometerOnly && !ReminderPlanner.coveredByPush(preferences, NotificationPreferences.REMINDERS)) {
            announceDue(container, vehicles, leadDays, preferences.reminderDays)
        }
        if (!ReminderPlanner.coveredByPush(preferences, NotificationPreferences.ODOMETER)) announceOdometer(container, vehicles)
    }

    private suspend fun announceDue(container: AppContainer, vehicles: List<Vehicle>, leadDays: Int, serverLeadDays: Int) {
        val local = container.localReminders
        var sent = ReminderPlanner.prune(local.sentDue(), vehicles.map { it.id })
        for (vehicle in vehicles) {
            val reminders = container.sessions.api().reminders(vehicle.id)
            val notices = ReminderPlanner.due(vehicle, reminders, leadDays, serverLeadDays, sent)
            notices.forEach { ReminderNotifications.showDue(applicationContext, it) }
            // Saved per vehicle: a later failure must not repeat what was already shown
            sent = sent + notices.map { it.key }
            local.saveSentDue(sent)
        }
    }

    private suspend fun announceOdometer(container: AppContainer, vehicles: List<Vehicle>) {
        val local = container.localReminders
        val api = container.sessions.api()
        val userId = (container.account.user.value ?: api.whoami()).id
        var sent = local.sentOdometer()
        for (vehicle in vehicles) {
            val items = api.timeline(vehicle.id, perPage = 50, missingOdometer = true).data
            val notice = ReminderPlanner.missingOdometer(vehicle, items, userId, Instant.now(), sent) ?: continue
            ReminderNotifications.showOdometer(applicationContext, notice)
            sent = (sent + notice.keys).toList().takeLast(MAX_SENT).toSet()
            local.saveSentOdometer(sent)
        }
    }

    companion object {
        const val ODOMETER_ONLY = "odometer_only"
        private const val MAX_ATTEMPTS = 4
        private const val MAX_SENT = 500
    }
}
