package org.fuelstat.android.widget

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.fuelstat.android.data.AppSettings
import org.fuelstat.android.lock.lockSettings

/** True while amounts must not appear outside the app: whoever locks the app does not want them on the home screen. */
val AppSettings.hideAmounts: Flow<Boolean>
    get() = lockSettings.map { it.enabled }
