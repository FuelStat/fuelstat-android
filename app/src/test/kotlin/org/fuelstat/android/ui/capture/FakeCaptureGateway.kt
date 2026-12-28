package org.fuelstat.android.ui.capture

import org.fuelstat.android.data.SaveResult
import org.fuelstat.android.location.LocationResult
import org.fuelstat.core.api.ApiErrorBody
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.ChargingStation
import org.fuelstat.core.api.EntryPatch
import org.fuelstat.core.api.ExpenseEntry
import org.fuelstat.core.api.Fillup
import org.fuelstat.core.api.FillupPatch
import org.fuelstat.core.api.Fuel
import org.fuelstat.core.api.FuelCatalog
import org.fuelstat.core.api.FuelStation
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.OdometerWarning
import org.fuelstat.core.api.PartCatalog
import org.fuelstat.core.api.PartGroup
import org.fuelstat.core.api.StationList
import org.fuelstat.core.api.Trip
import org.fuelstat.core.api.TripPatch
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehiclePart

internal fun httpError(status: Int, code: String, body: ApiErrorBody = ApiErrorBody(code)) = ApiException.Http(status, code, body)

internal val golf = Vehicle(
    "v1", "VW Golf", FuelType.E10, fuels = listOf("super_e10", "super_e5"), defaultFuel = "super_e10",
)
internal val fuelCatalog = FuelCatalog(
    fuels = listOf(
        Fuel("super_e5", "Super E5", "petrol", "l", tankerkoenig = "e5"),
        Fuel("super_e10", "Super E10", "petrol", "l", tankerkoenig = "e10"),
        Fuel("electricity", "Strom", "electricity", "kwh"),
    ),
)
internal val categoryCatalog = CategoryCatalog(
    categories = listOf(
        Category("Versicherung", "Versicherung", "fa-shield-alt", "#6f42c1", "fix", selectable = true, available = true),
        Category("Steuer", "Steuer", "fa-money-bill-wave", "#a370f7", "fix", selectable = true, available = true),
        Category("Werkstatt", "Werkstatt", "fa-tools", "#fd7e14", "wartung", selectable = true, available = true, allowsParts = true),
        Category("Wartung", "Wartung", "fa-cogs", "#e8590c", "wartung", selectable = true, available = true, allowsParts = true),
        Category("Parken", "Parken", "fa-square-parking", "#0dcaf0", "unterwegs", selectable = true, plan = "plus"),
    ),
)

/** Answers from memory; [failure] is thrown by the next saving call, [loadFailure] by the next loading of an entry. */
internal class FakeCaptureGateway(var vehicle: Vehicle? = golf) : CaptureGateway {
    val created = mutableListOf<Pair<String, Any>>()
    val updated = mutableListOf<Triple<String, Any, String?>>()
    var failure: Exception? = null
    var loadFailure: Exception? = null
    var result: (String) -> SaveResult = { SaveResult.Saved(it, emptyList()) }
    var updateWarnings = emptyList<OdometerWarning>()
    var fillup = Fillup("f1", amount = 40.0, totalCostEur = 68.0, filledAt = "2026-12-20T08:00:00Z", updatedAt = "u1", fuel = "super_e10", odometerKm = 1000)
    var entry = ExpenseEntry("e1", category = "Werkstatt", amountEur = 100.0, occurredAt = "2026-12-20T08:00:00Z", updatedAt = "u1")
    var trip = Trip("t1", startedAt = "2026-12-20T08:00:00Z", odometerStart = 900, odometerEnd = 1000, distanceKm = 100.0, updatedAt = "u1")
    var location: LocationResult = LocationResult.Found(52.5, 13.4)
    var stationsFailure: Exception? = null
    var stationType: String? = null

    private fun failOnce() = failure?.let { failure = null; throw it }

    override suspend fun vehicle(id: String) = vehicle
    override suspend fun fuels() = fuelCatalog
    override suspend fun recentFillups(vehicleId: String) = listOf(fillup.copy(station = "Aral"))
    override suspend fun currentOdometer(vehicleId: String) = 84312
    override suspend fun categories() = categoryCatalog
    override suspend fun parts(vehicleId: String) =
        PartCatalog(listOf(PartGroup("motor", "Motor")), listOf(VehiclePart("oel", "Motoröl", group = "motor"), VehiclePart("filter", "Ölfilter", group = "motor")))

    override suspend fun allowedPurposes(vehicleId: String) = listOf(TripPurpose.PRIVATE, TripPurpose.BUSINESS)
    override suspend fun fillup(id: String) = fillup.copy(id = id)
    override suspend fun entry(id: String) = loadFailure?.let { loadFailure = null; throw it } ?: entry.copy(id = id)
    override suspend fun trip(id: String) = trip.copy(id = id)

    private fun create(id: String, fields: Any): SaveResult {
        failOnce()
        created += id to fields
        return result(id)
    }

    override suspend fun createFillup(vehicleId: String, fields: FillupPatch, id: String) = create(id, fields)
    override suspend fun createEntry(vehicleId: String, fields: EntryPatch, id: String) = create(id, fields)
    override suspend fun createTrip(vehicleId: String, fields: TripPatch, id: String) = create(id, fields)

    private fun update(id: String, fields: Any, expected: String?) {
        failOnce()
        updated += Triple(id, fields, expected)
    }

    override suspend fun updateFillup(id: String, fields: FillupPatch, expectedUpdatedAt: String?): Fillup {
        update(id, fields, expectedUpdatedAt)
        return fillup.copy(id = id, warnings = updateWarnings)
    }

    override suspend fun updateEntry(id: String, fields: EntryPatch, expectedUpdatedAt: String?): ExpenseEntry {
        update(id, fields, expectedUpdatedAt)
        return entry
    }

    override suspend fun updateTrip(id: String, fields: TripPatch, expectedUpdatedAt: String?): Trip {
        update(id, fields, expectedUpdatedAt)
        return trip
    }

    override suspend fun locate() = location
    override suspend fun fuelStations(lat: Double, lng: Double, type: String?): StationList<FuelStation> {
        stationType = type
        stationsFailure?.let { throw it }
        return StationList(listOf(FuelStation("s1", "ARAL AG", "Aral", "Hauptstraße", prices = mapOf("e10" to 1.689))), "Tankerkönig")
    }

    override suspend fun chargingStations(lat: Double, lng: Double) = StationList(listOf(ChargingStation("c1", "EnBW")))
}
