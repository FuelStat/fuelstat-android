package org.fuelstat.android.lock

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.fuelstat.android.data.AppSettings

private val KEY_ENABLED = booleanPreferencesKey("app_lock_enabled")
private val KEY_DELAY = stringPreferencesKey("app_lock_delay")

/** Also for widgets and notifications: with [LockSettings.enabled] they must not show amounts. */
val AppSettings.lockSettings: Flow<LockSettings>
    get() = store.data.map { prefs ->
        LockSettings(
            enabled = prefs[KEY_ENABLED] ?: false,
            delay = LockDelay.entries.firstOrNull { it.name == prefs[KEY_DELAY] } ?: LockDelay.ONE_MINUTE,
        )
    }.distinctUntilChanged()

suspend fun AppSettings.setLockEnabled(enabled: Boolean) {
    store.edit { it[KEY_ENABLED] = enabled }
}

suspend fun AppSettings.setLockDelay(delay: LockDelay) {
    store.edit { it[KEY_DELAY] = delay.name }
}
