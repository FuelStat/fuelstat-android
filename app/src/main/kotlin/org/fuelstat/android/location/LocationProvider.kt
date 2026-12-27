package org.fuelstat.android.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

sealed interface LocationResult {
    data class Found(val lat: Double, val lng: Double) : LocationResult
    data object NoPermission : LocationResult

    /** Location is switched off in the system settings. */
    data object Disabled : LocationResult
    data object NotFound : LocationResult
}

/**
 * One-time position for the search nearby, from the system's LocationManager (no Google Play Services).
 * Only called after a tap; the position is not stored.
 */
class LocationProvider(context: Context) {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(LocationManager::class.java)

    fun hasPermission(): Boolean = PERMISSIONS.any(::granted)

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    suspend fun current(): LocationResult {
        if (!hasPermission()) return LocationResult.NoPermission
        if (!LocationManagerCompat.isLocationEnabled(manager)) return LocationResult.Disabled
        val location = try {
            find()
        } catch (_: SecurityException) {
            // The permission can be withdrawn while the app is running
            return LocationResult.NoPermission
        }
        return location?.let { LocationResult.Found(it.latitude, it.longitude) } ?: LocationResult.NotFound
    }

    private suspend fun find(): Location? {
        val providers = providers()
        lastKnown(providers)?.takeIf { it.age() < RECENT.inWholeNanoseconds }?.let { return it }
        // Whichever source answers first; indoors GPS may never do
        val fresh = withTimeoutOrNull(TIMEOUT) {
            channelFlow {
                providers.forEach { provider -> launch { request(provider)?.let { send(it) } } }
            }.firstOrNull()
        }
        return fresh ?: lastKnown(providers)?.takeIf { it.age() < STALE.inWholeNanoseconds }
    }

    private fun providers(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        // Before Android 12 GPS needs the exact permission
        if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) add(LocationManager.GPS_PROVIDER)
    }.filter { it in manager.allProviders && manager.isProviderEnabled(it) }

    @SuppressLint("MissingPermission")
    private fun lastKnown(providers: List<String>): Location? =
        providers.mapNotNull { manager.getLastKnownLocation(it) }.minByOrNull { it.age() }

    private fun Location.age(): Long = SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos

    @SuppressLint("MissingPermission")
    private suspend fun request(provider: String): Location? = suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) {
            if (continuation.isActive) continuation.resume(it)
        }
    }

    companion object {
        /** Asked together; the user may grant only the approximate position. */
        val PERMISSIONS = listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        private val TIMEOUT = 12.seconds
        private val RECENT = 2.minutes
        private val STALE = 30.minutes
    }
}
