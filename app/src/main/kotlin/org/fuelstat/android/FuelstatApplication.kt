package org.fuelstat.android

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.fuelstat.android.data.AccountRepository
import org.fuelstat.android.data.AppSettings
import org.fuelstat.android.data.DataChanges
import org.fuelstat.android.data.EntryWriter
import org.fuelstat.android.data.OfflineEntryWriter
import org.fuelstat.android.data.SessionRepository
import org.fuelstat.android.data.VehicleRepository
import org.fuelstat.android.data.offline.ConnectionMonitor
import org.fuelstat.android.data.offline.OfflineDatabase
import org.fuelstat.android.data.offline.OutboxRepository
import org.fuelstat.android.data.offline.OutboxSession
import org.fuelstat.android.data.offline.RoomResponseCache
import org.fuelstat.android.data.offline.WorkManagerScheduler
import org.fuelstat.android.reminders.LocalReminders
import org.fuelstat.android.shortcuts.AppShortcuts
import org.fuelstat.android.widget.WidgetUpdates

class FuelstatApplication : Application(), SingletonImageLoader.Factory {
    /** App-wide objects (manual dependency injection; small enough not to need a framework yet). */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        container.localReminders.start()
        container.shortcuts.start()
        container.widgets.start()
    }

    /** Photos use the same HTTP client as the API; see [org.fuelstat.android.ui.ApiPhoto] for the cache key. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { container.sessions.httpClient }))
        }
        .crossfade(true)
        .build()
}

class AppContainer(val application: Application, val scope: CoroutineScope) {
    val settings = AppSettings(application, scope)
    private val offlineDatabase = OfflineDatabase.open(application)
    val sessions = SessionRepository(application, scope) { RoomResponseCache(offlineDatabase.cache(), it) }
    val account = AccountRepository(sessions)
    val vehicles = VehicleRepository(sessions, scope)
    val changes = DataChanges()
    val outbox = OutboxRepository(
        dao = offlineDatabase.outbox(),
        account = sessions.account,
        session = ::outboxSession,
        onSent = changes::notifyChanged,
        scheduler = WorkManagerScheduler(application),
        scope = scope,
    )
    val writer: EntryWriter = OfflineEntryWriter(sessions::api, outbox, changes)

    val localReminders = LocalReminders(this)
    val shortcuts = AppShortcuts(this)
    val widgets = WidgetUpdates(this)

    /** Link or shortcut the app was opened with (`https`, `biazu://`, `fuelstat://`), until a screen handled it. */
    val pendingLink = MutableStateFlow<String?>(null)

    init {
        sessions.onAccountEnded { account, expired ->
            offlineDatabase.cache().clear()
            // The user was warned before signing out. An expired session is no reason to lose entries.
            if (!expired) outbox.clear(account)
        }
        scope.launch {
            sessions.account.filterNotNull().collect { account ->
                runCatching { offlineDatabase.cache().clearOthers(account) }
                outbox.kick()
            }
        }
        ConnectionMonitor(application, scope, outbox, sessions.cacheStatus, changes).start()
    }

    private suspend fun outboxSession(): OutboxSession? {
        sessions.awaitSession() ?: return null
        val account = sessions.account.value ?: return null
        return OutboxSession(account, sessions.api())
    }
}
