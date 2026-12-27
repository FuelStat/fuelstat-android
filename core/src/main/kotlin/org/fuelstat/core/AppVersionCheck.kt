package org.fuelstat.core

import org.fuelstat.core.api.AppVersions

/** Compares the app's version with the versions the server announces in `GET /health` (`apps.android`). */
public object AppVersionCheck {
    public sealed interface Status {
        public data object UpToDate : Status

        /** Works, but a newer app uses all features of this server. */
        public data class UpdateRecommended(val version: String) : Status

        /** The server no longer supports this app version. */
        public data class UpdateRequired(val version: String) : Status
    }

    public fun status(current: String, versions: AppVersions?): Status {
        val minimum = versions?.minimum
        val recommended = versions?.recommended
        return when {
            minimum != null && isOlder(current, minimum) -> Status.UpdateRequired(minimum)
            recommended != null && isOlder(current, recommended) -> Status.UpdateRecommended(recommended)
            else -> Status.UpToDate
        }
    }

    /** Compares `x.y.z` versions numerically; null when one of them has another form. */
    public fun compare(first: String, second: String): Int? {
        val a = parts(first) ?: return null
        val b = parts(second) ?: return null
        return a.zip(b).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0
    }

    private fun isOlder(current: String, other: String): Boolean = (compare(current, other) ?: 0) < 0

    private fun parts(version: String): List<Int>? {
        val parts = version.trim().split('.').map { part -> part.toIntOrNull()?.takeIf { part.all(Char::isDigit) } }
        return parts.filterNotNull().takeIf { parts.size == 3 && it.size == 3 }
    }
}
