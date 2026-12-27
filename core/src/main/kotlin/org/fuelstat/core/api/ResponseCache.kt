package org.fuelstat.core.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** An answer of the API exactly as it was received. */
public class CachedResponse(public val body: String, public val storedAtMillis: Long)

/** Stores answers for offline reading. One instance belongs to one account on one server. */
public interface ResponseCache {
    public suspend fun read(key: String): CachedResponse?
    public suspend fun write(key: String, body: String)
}

/** Tells the app whether what it shows comes from the server or from the [ResponseCache]. */
public class CacheStatus {
    private val since = MutableStateFlow<Long?>(null)

    /** Time (epoch milliseconds) of the oldest stored answer shown since the connection was lost; null while online. */
    public val servedFromCacheSince: StateFlow<Long?> = since.asStateFlow()

    public fun reset(): Unit = since.update { null }

    internal fun servedFromCache(storedAtMillis: Long) = since.update { minOf(it ?: storedAtMillis, storedAtMillis) }
}

/**
 * Paths that may be stored on the device. A list of allowed paths, so that a new endpoint with secrets, settings or
 * data of other people is never stored by accident.
 */
private val CACHEABLE = Regex(
    "whoami|fuels|categories|vehicles|(vehicles|fillups|entries|trips)/[^/]+|" +
        "vehicles/[^/]+/(timeline|fillups|entries|trips|trips/summary|stats|consumption|costs|tco|budget|reminders|service|parts)",
)

/** Key of an answer, or null when it must not be stored. */
internal fun cacheKey(path: String, query: Map<String, Any?>): String? {
    // Every search text would be an entry of its own.
    if (!CACHEABLE.matches(path) || query["q"] != null) return null
    val parameters = query.filterValues { it != null }.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
    return if (parameters.isEmpty()) path else "$path?$parameters"
}
