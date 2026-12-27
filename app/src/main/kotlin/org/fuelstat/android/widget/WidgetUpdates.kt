package org.fuelstat.android.widget

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.BuildConfig
import org.fuelstat.android.FuelstatApplication
import org.fuelstat.android.data.SessionState
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.VehicleFilter
import org.fuelstat.core.api.allVehicles
import org.fuelstat.core.api.reminders
import org.fuelstat.core.api.vehicleCosts
import org.fuelstat.core.api.vehicleStats
import java.time.Duration

/** Keeps the widgets current: a few times a day, after changes in the app and on sign-in and sign-out. */
class WidgetUpdates(private val container: AppContainer) {
    private val context: Context = container.application
    val store = WidgetStore(context)

    fun start() {
        container.sessions.onSignOut {
            WorkManager.getInstance(context).cancelUniqueWork(NOW)
            store.clearAccount()
        }
        container.scope.launch {
            container.sessions.sessionState.collect {
                if (it == SessionState.Loading || !hasWidgets()) return@collect
                if (it is SessionState.SignedIn) refreshSoon(Duration.ZERO)
                VehicleWidget().updateAll(context)
            }
        }
        container.scope.launch {
            // Some delay, so that several entries in a row cause one update
            container.changes.version.drop(1).collect { if (hasWidgets()) refreshSoon(Duration.ofSeconds(15)) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) container.scope.launch { publishPreview() }
    }

    private suspend fun hasWidgets(): Boolean =
        GlanceAppWidgetManager(context).getGlanceIds(VehicleWidget::class.java).isNotEmpty()

    fun refreshSoon(delay: Duration) {
        val request = OneTimeWorkRequestBuilder<WidgetWorker>().setConstraints(ONLINE).setInitialDelay(delay).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<WidgetWorker>(Duration.ofHours(6)).setConstraints(ONLINE).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancelPeriodic() {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    /** The system limits how often a preview may be set, so only once per app version. */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private suspend fun publishPreview() {
        if (store.previewVersion() == BuildConfig.VERSION_CODE) return
        runCatching { GlanceAppWidgetManager(context).setWidgetPreviews(VehicleWidgetReceiver::class) }
            .onSuccess { if (it == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS) store.savePreviewVersion(BuildConfig.VERSION_CODE) }
    }

    private companion object {
        const val NOW = "widget-refresh"
        const val PERIODIC = "widget-periodic"
        val ONLINE = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    }
}

/** Loads the figures of the vehicles shown in widgets, one request set per vehicle. */
class WidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as FuelstatApplication).container
        val store = container.widgets.store
        if (container.sessions.awaitSession() == null) {
            VehicleWidget().updateAll(applicationContext)
            return Result.success()
        }
        val result = try {
            load(container)
            Result.success()
        } catch (_: ApiException) {
            // Signed out while loading: nothing of the account may be written back
            if (container.sessions.sessionState.value is SessionState.SignedIn) store.markFailed()
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
        }
        VehicleWidget().updateAll(applicationContext)
        return result
    }

    private suspend fun load(container: AppContainer) = coroutineScope {
        val store = container.widgets.store
        val api = container.sessions.api()
        val vehicles = api.allVehicles(VehicleFilter.ACTIVE).filterNot { it.isArchived }
        val manager = GlanceAppWidgetManager(applicationContext)
        val widgetIds = manager.getGlanceIds(VehicleWidget::class.java).map(manager::getAppWidgetId)
        val choices = store.cache.first().choices
        val shown = widgetIds.mapNotNull { id -> vehicles.firstOrNull { it.id == choices[id] } ?: vehicles.firstOrNull() }.distinctBy { it.id }
        val snapshots = shown.map { vehicle ->
            val stats = async { api.vehicleStats(vehicle.id) }
            val costs = async { api.vehicleCosts(vehicle.id) }
            val reminders = async { api.reminders(vehicle.id) }
            snapshotOf(vehicle, stats.await(), costs.await(), reminders.await(), System.currentTimeMillis())
        }
        if (container.sessions.sessionState.value is SessionState.SignedIn) store.save(snapshots, vehicles.firstOrNull()?.id)
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
