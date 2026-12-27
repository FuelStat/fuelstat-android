package org.fuelstat.android.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Counter that grows whenever something on the server was changed from this app. Screens collect [version] and
 * reload, so a saved entry shows up on Start, Einträge and Statistik without the screens knowing each other.
 */
class DataChanges {
    private val counter = MutableStateFlow(0)
    val version: StateFlow<Int> = counter.asStateFlow()

    fun notifyChanged() = counter.update { it + 1 }
}
