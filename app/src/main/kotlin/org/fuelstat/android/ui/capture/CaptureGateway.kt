package org.fuelstat.android.ui.capture

import org.fuelstat.android.AppContainer
import org.fuelstat.android.data.SaveResult
import org.fuelstat.android.location.LocationProvider
import org.fuelstat.android.location.LocationResult
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.ChargingStation
import org.fuelstat.core.api.EntryPatch
import org.fuelstat.core.api.ExpenseEntry
import org.fuelstat.core.api.Fillup
import org.fuelstat.core.api.FillupPatch
import org.fuelstat.core.api.FuelCatalog
import org.fuelstat.core.api.FuelStation
import org.fuelstat.core.api.PartCatalog
import org.fuelstat.core.api.StationList
import org.fuelstat.core.api.Trip
import org.fuelstat.core.api.TripPatch
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.categories
import org.fuelstat.core.api.chargingStations
import org.fuelstat.core.api.entry
import org.fuelstat.core.api.fillup
import org.fuelstat.core.api.fillups
import org.fuelstat.core.api.fuelStations
import org.fuelstat.core.api.fuels
import org.fuelstat.core.api.partCatalog
import org.fuelstat.core.api.serviceOverview
import org.fuelstat.core.api.trip
import org.fuelstat.core.api.tripSummary
import org.fuelstat.core.api.updateEntry
import org.fuelstat.core.api.updateFillup
import org.fuelstat.core.api.updateTrip

/** What the entry forms need from the rest of the app; replaced by a fake in tests. */
interface CaptureGateway {
    suspend fun vehicle(id: String): Vehicle?
    suspend fun fuels(): FuelCatalog
    suspend fun recentFillups(vehicleId: String): List<Fillup>
    suspend fun currentOdometer(vehicleId: String): Int?
    suspend fun categories(): CategoryCatalog
    suspend fun parts(vehicleId: String): PartCatalog
    suspend fun allowedPurposes(vehicleId: String): List<TripPurpose>

    suspend fun fillup(id: String): Fillup
    suspend fun entry(id: String): ExpenseEntry
    suspend fun trip(id: String): Trip

    suspend fun createFillup(vehicleId: String, fields: FillupPatch, id: String): SaveResult
    suspend fun createEntry(vehicleId: String, fields: EntryPatch, id: String): SaveResult
    suspend fun createTrip(vehicleId: String, fields: TripPatch, id: String): SaveResult
    suspend fun updateFillup(id: String, fields: FillupPatch, expectedUpdatedAt: String?): Fillup
    suspend fun updateEntry(id: String, fields: EntryPatch, expectedUpdatedAt: String?): ExpenseEntry
    suspend fun updateTrip(id: String, fields: TripPatch, expectedUpdatedAt: String?): Trip

    suspend fun locate(): LocationResult
    suspend fun fuelStations(lat: Double, lng: Double, type: String?): StationList<FuelStation>
    suspend fun chargingStations(lat: Double, lng: Double): StationList<ChargingStation>
}

class AppCaptureGateway(private val container: AppContainer) : CaptureGateway {
    private val api get() = container.sessions.api()
    private val location = LocationProvider(container.application)

    override suspend fun vehicle(id: String): Vehicle? {
        container.vehicles.loadIfNeeded()
        return container.vehicles.find(id)
    }

    override suspend fun fuels() = api.fuels()
    override suspend fun recentFillups(vehicleId: String) = api.fillups(vehicleId, perPage = 50).data
    override suspend fun currentOdometer(vehicleId: String) = api.serviceOverview(vehicleId).currentOdometerKm
    override suspend fun categories() = api.categories()
    override suspend fun parts(vehicleId: String) = api.partCatalog(vehicleId)
    override suspend fun allowedPurposes(vehicleId: String) = api.tripSummary(vehicleId).allowedPurposes

    override suspend fun fillup(id: String) = api.fillup(id)
    override suspend fun entry(id: String) = api.entry(id)
    override suspend fun trip(id: String) = api.trip(id)

    override suspend fun createFillup(vehicleId: String, fields: FillupPatch, id: String) =
        container.writer.createFillup(vehicleId, fields, id)

    override suspend fun createEntry(vehicleId: String, fields: EntryPatch, id: String) =
        container.writer.createEntry(vehicleId, fields, id)

    override suspend fun createTrip(vehicleId: String, fields: TripPatch, id: String) =
        container.writer.createTrip(vehicleId, fields, id)

    override suspend fun updateFillup(id: String, fields: FillupPatch, expectedUpdatedAt: String?) =
        api.updateFillup(id, fields, expectedUpdatedAt).also { container.changes.notifyChanged() }

    override suspend fun updateEntry(id: String, fields: EntryPatch, expectedUpdatedAt: String?) =
        api.updateEntry(id, fields, expectedUpdatedAt).also { container.changes.notifyChanged() }

    override suspend fun updateTrip(id: String, fields: TripPatch, expectedUpdatedAt: String?) =
        api.updateTrip(id, fields, expectedUpdatedAt).also { container.changes.notifyChanged() }

    override suspend fun locate() = location.current()
    override suspend fun fuelStations(lat: Double, lng: Double, type: String?) = api.fuelStations(lat, lng, type = type)
    override suspend fun chargingStations(lat: Double, lng: Double) = api.chargingStations(lat, lng)
}
