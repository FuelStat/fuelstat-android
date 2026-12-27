package org.fuelstat.android.shortcuts

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.core.EntryLinkKind
import org.fuelstat.core.api.Vehicle

internal enum class ShortcutAction(
    val kind: EntryLinkKind,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
) {
    FUEL(EntryLinkKind.FUEL, R.string.shortcut_fuel, R.drawable.ic_shortcut_fuel),
    CHARGE(EntryLinkKind.CHARGE, R.string.shortcut_charge, R.drawable.ic_shortcut_charge),
    EXPENSE(EntryLinkKind.EXPENSE, R.string.shortcut_expense, R.drawable.ic_shortcut_expense),
    ODOMETER(EntryLinkKind.ODOMETER, R.string.shortcut_odometer, R.drawable.ic_shortcut_odometer),
}

/** What the long press on the app icon offers for a vehicle; nothing when the account may only read it. */
internal fun shortcutActions(vehicle: Vehicle): List<ShortcutAction> =
    if (!vehicle.canAddEntries) emptyList() else ShortcutAction.entries.filter {
        when (it) {
            ShortcutAction.FUEL -> vehicle.canFuel
            ShortcutAction.CHARGE -> vehicle.canCharge
            else -> true
        }
    }

/** Keeps the app shortcuts in step with the vehicle used last; removes them on sign-out. */
class AppShortcuts(private val container: AppContainer) {
    private val context: Context = container.application
    private val lastVehicle = stringPreferencesKey("shortcuts_vehicle")

    fun start() {
        container.sessions.onSignOut { clear() }
        container.scope.launch {
            // The switcher forgets the choice on restart, the shortcuts must not
            combine(container.vehicles.active, container.vehicles.selected, container.vehicles.hasChoice) { active, selected, chosen ->
                // Not loaded yet or signed out: keep what is there, clear() takes care of the sign-out
                if (active == null) return@combine null
                if (chosen && selected != null) store(selected.id)
                val stored = container.settings.store.data.first()[lastVehicle]
                val vehicle = active.firstOrNull { it.id == stored } ?: selected ?: active.firstOrNull()
                vehicle to active.map { it.id }
            }.distinctUntilChanged().filterNotNull().collect { (vehicle, active) -> runCatching { publish(vehicle, active) } }
        }
    }

    private suspend fun store(vehicleId: String) {
        container.settings.store.edit { it[lastVehicle] = vehicleId }
    }

    private fun publish(vehicle: Vehicle?, activeIds: List<String>) {
        val pinned = pinned()
        val (usable, gone) = pinned.partition { shortcut -> activeIds.any { shortcut.id.endsWith(it) } }
        if (gone.isNotEmpty()) disable(gone.map { it.id })
        if (usable.isNotEmpty()) ShortcutManagerCompat.enableShortcuts(context, usable)
        val shortcuts = vehicle?.let { v -> shortcutActions(v).mapIndexed { rank, action -> shortcut(v, action, rank) } }.orEmpty()
        ShortcutManagerCompat.setDynamicShortcuts(
            context,
            shortcuts.take(ShortcutManagerCompat.getMaxShortcutCountPerActivity(context)),
        )
    }

    private fun shortcut(vehicle: Vehicle, action: ShortcutAction, rank: Int): ShortcutInfoCompat {
        val label = context.getString(action.label)
        // The vehicle is part of the ID: a pinned shortcut stays with its vehicle when another one is chosen
        return ShortcutInfoCompat.Builder(context, "${action.kind.value}:${vehicle.id}")
            .setShortLabel(label)
            .setLongLabel(context.getString(R.string.shortcut_long, label, vehicle.name))
            .setIcon(IconCompat.createWithResource(context, action.icon))
            .setIntent(EntryLinks.intent(context, EntryLinks.capture(action.kind, vehicle.id)))
            .setRank(rank)
            .build()
    }

    private suspend fun clear() {
        ShortcutManagerCompat.removeAllDynamicShortcuts(context)
        disable(pinned().map { it.id })
        container.settings.store.edit { it.remove(lastVehicle) }
    }

    private fun pinned() = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)

    private fun disable(ids: List<String>) {
        if (ids.isNotEmpty()) ShortcutManagerCompat.disableShortcuts(context, ids, context.getString(R.string.shortcut_disabled))
    }
}
