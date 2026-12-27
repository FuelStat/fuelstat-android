package org.fuelstat.android.shortcuts

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import org.fuelstat.android.MainActivity
import org.fuelstat.core.AppLink
import org.fuelstat.core.EntryLinkKind

/** Where a shortcut, tile, widget or notification leads inside the signed-in app. */
sealed interface EntryTarget {
    /** [kind] null: tanken or laden, depending on the vehicle; [vehicleId] null: the current vehicle. */
    data class Capture(val kind: EntryLinkKind?, val vehicleId: String?) : EntryTarget
    data class VehicleOverview(val vehicleId: String) : EntryTarget
    data class Service(val vehicleId: String) : EntryTarget
    data class MissingOdometer(val vehicleId: String) : EntryTarget
}

/**
 * Links the app uses to open itself. [AppLink] parses them; the extra views of a vehicle are a query parameter of
 * the vehicle link, so an unknown value still opens the vehicle.
 */
object EntryLinks {
    private const val SCHEME = "biazu"
    private const val VIEW_SERVICE = "ansicht=service"
    private const val VIEW_MISSING = "ansicht=nachtragen"

    fun capture(kind: EntryLinkKind?, vehicleId: String?): String {
        val query = listOfNotNull(kind?.let { "art=${it.value}" }, vehicleId?.let { "fahrzeug=$it" }).joinToString("&")
        return if (query.isEmpty()) "$SCHEME://erfassen" else "$SCHEME://erfassen?$query"
    }

    fun vehicle(vehicleId: String): String = "$SCHEME://vehicle/$vehicleId"
    fun service(vehicleId: String): String = "${vehicle(vehicleId)}?$VIEW_SERVICE"
    fun missingOdometer(vehicleId: String): String = "${vehicle(vehicleId)}?$VIEW_MISSING"

    /** Null for mail links and everything else that is not handled here. */
    fun target(link: String): EntryTarget? = when (val parsed = AppLink.parse(link)) {
        is AppLink.AddEntry -> EntryTarget.Capture(parsed.kind, parsed.vehicleId)
        is AppLink.Vehicle -> when (link.substringAfter('?', "").substringBefore('#')) {
            VIEW_SERVICE -> EntryTarget.Service(parsed.id)
            VIEW_MISSING -> EntryTarget.MissingOdometer(parsed.id)
            else -> EntryTarget.VehicleOverview(parsed.id)
        }
        else -> null
    }

    /** Explicit intent, so no other app can receive it. A running app gets it through `onNewIntent`. */
    fun intent(context: Context, link: String?): Intent =
        Intent(Intent.ACTION_VIEW, link?.toUri(), context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}
