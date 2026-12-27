package org.fuelstat.android.data.offline

import android.app.Activity
import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.fuelstat.android.data.DataChanges
import org.fuelstat.core.api.CacheStatus

/**
 * Sends waiting entries at once when the app comes to the foreground or a network appears, and reloads the screens
 * that show stored data. WorkManager covers the time when the app is closed; it also waits for a network with
 * internet access, which a self-hosted server at home does not need.
 */
class ConnectionMonitor(
    private val application: Application,
    private val scope: CoroutineScope,
    private val outbox: OutboxRepository,
    private val cacheStatus: CacheStatus,
    private val changes: DataChanges,
) {
    fun start() {
        application.registerActivityLifecycleCallbacks(object : ForegroundCallbacks() {
            override fun onForeground() = resume()
        })
        application.getSystemService(ConnectivityManager::class.java)
            ?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = resume()
            })
        // The server may come back while the network never went away; then the next successful answer tells.
        scope.launch {
            cacheStatus.servedFromCacheSince.map { it != null }.distinctUntilChanged().drop(1).filter { !it }
                .collect { if (!outbox.entries.first { it != null }.isNullOrEmpty()) outbox.kick() }
        }
    }

    /** Called on any thread. */
    private fun resume() {
        scope.launch {
            // Do not touch the session storage or the network when nothing is waiting.
            if (!outbox.entries.first { it != null }.isNullOrEmpty()) outbox.kick()
            if (cacheStatus.servedFromCacheSince.value != null) changes.notifyChanged()
        }
    }
}

private abstract class ForegroundCallbacks : Application.ActivityLifecycleCallbacks {
    private var started = 0

    abstract fun onForeground()

    override fun onActivityStarted(activity: Activity) {
        if (started++ == 0) onForeground()
    }

    override fun onActivityStopped(activity: Activity) {
        started--
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
