package org.fuelstat.android.data

import org.fuelstat.core.api.EntryPatch
import org.fuelstat.core.api.FillupPatch
import org.fuelstat.core.api.OdometerWarning
import org.fuelstat.core.api.TripPatch
import org.fuelstat.core.api.createEntry
import org.fuelstat.core.api.createFillup
import org.fuelstat.core.api.createTrip
import java.util.UUID

/** Result of saving a new entry. */
sealed interface SaveResult {
    /** Stored on the server. [warnings] come from the odometer check of the API and are shown to the user. */
    data class Saved(val id: String, val warnings: List<OdometerWarning>) : SaveResult

    /** No network: kept on the device and sent later. */
    data object Queued : SaveResult
}

/**
 * Saves new entries. Every entry gets its ID on the device, so that sending it again after a lost answer does not
 * create it twice (docs/api.md, "Offline-Sync"). Errors of the API are thrown.
 */
interface EntryWriter {
    /** Pass the same [id] when the user presses "Speichern" again after an error. */
    suspend fun createFillup(vehicleId: String, fields: FillupPatch, id: String = newId()): SaveResult
    suspend fun createEntry(vehicleId: String, fields: EntryPatch, id: String = newId()): SaveResult
    suspend fun createTrip(vehicleId: String, fields: TripPatch, id: String = newId()): SaveResult

    companion object {
        fun newId(): String = UUID.randomUUID().toString()
    }
}

/** Sends entries straight to the API. */
class OnlineEntryWriter(private val sessions: SessionRepository, private val changes: DataChanges) : EntryWriter {
    override suspend fun createFillup(vehicleId: String, fields: FillupPatch, id: String): SaveResult =
        sessions.api().createFillup(vehicleId, fields, id).let { saved(it.id, it.warnings) }

    override suspend fun createEntry(vehicleId: String, fields: EntryPatch, id: String): SaveResult =
        sessions.api().createEntry(vehicleId, fields, id).let { saved(it.id, it.warnings) }

    override suspend fun createTrip(vehicleId: String, fields: TripPatch, id: String): SaveResult =
        sessions.api().createTrip(vehicleId, fields, id).let { saved(it.id, it.warnings) }

    private fun saved(id: String, warnings: List<OdometerWarning>): SaveResult {
        changes.notifyChanged()
        return SaveResult.Saved(id, warnings)
    }
}
