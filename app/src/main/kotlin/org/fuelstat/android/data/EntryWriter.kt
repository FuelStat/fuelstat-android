package org.fuelstat.android.data

import kotlinx.coroutines.withTimeoutOrNull
import org.fuelstat.android.data.offline.OutboxRepository
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.EntryPatch
import org.fuelstat.core.api.FillupPatch
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.OdometerWarning
import org.fuelstat.core.api.TripPatch
import org.fuelstat.core.sync.NewEntryRequest
import org.fuelstat.core.sync.create
import org.fuelstat.core.sync.toRequest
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

/**
 * Sends new entries to the API and keeps them in the outbox when there is no connection. A request that takes too long
 * (one bar of signal at the pump) also goes to the outbox; if the server got it anyway, the ID prevents a second entry.
 */
class OfflineEntryWriter(
    private val api: () -> FuelstatApi,
    private val outbox: OutboxRepository,
    private val changes: DataChanges,
    private val timeoutMillis: Long = 12_000,
) : EntryWriter {
    override suspend fun createFillup(vehicleId: String, fields: FillupPatch, id: String): SaveResult =
        save(fields.toRequest(vehicleId, id))

    override suspend fun createEntry(vehicleId: String, fields: EntryPatch, id: String): SaveResult =
        save(fields.toRequest(vehicleId, id))

    override suspend fun createTrip(vehicleId: String, fields: TripPatch, id: String): SaveResult =
        save(fields.toRequest(vehicleId, id))

    private suspend fun save(request: NewEntryRequest): SaveResult {
        val created = try {
            withTimeoutOrNull(timeoutMillis) { api().create(request) }
        } catch (_: ApiException.Network) {
            null
        }
        if (created == null) {
            outbox.enqueue(request)
            return SaveResult.Queued
        }
        // An earlier attempt with this ID may still be waiting.
        outbox.remove(request.id)
        changes.notifyChanged()
        return SaveResult.Saved(created.id, created.warnings)
    }
}
