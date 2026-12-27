package org.fuelstat.core.api

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.fuelstat.core.CsvImport
import org.fuelstat.core.CsvTable
import org.junit.Assume.assumeTrue
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Against a real, local backend with throwaway data. Runs only with `BIAZU_TEST_API`, e.g.
 * `BIAZU_TEST_API=http://127.0.0.1:3900/api/v1`; otherwise the tests are skipped.
 */
class LiveVehiclesTest {
    private val base: String? = System.getenv("BIAZU_TEST_API")

    private class FixedToken(private val token: String) : TokenSource {
        override suspend fun accessToken(): String = token
        override suspend fun renew(rejected: String): String? = null
    }

    private fun live(block: suspend (FuelstatApi) -> Unit) {
        assumeTrue("BIAZU_TEST_API is not set", base != null)
        checkNotNull(base)
        runBlocking {
            val anonymous = FuelstatApi(base, OkHttpClient())
            val health = anonymous.health()
            val result = anonymous.register(
                "live-${UUID.randomUUID()}@example.test", "live-pass-1234", health.termsVersion, DeviceInfo("Test", "0"),
            )
            val session = result as? RegisterResult.SignedIn ?: error("The test server must not verify addresses")
            block(FuelstatApi(base, OkHttpClient(), tokens = FixedToken(session.tokens.accessToken)))
        }
    }

    private fun daysAgo(days: Long): String = Instant.now().truncatedTo(ChronoUnit.HOURS).minus(days, ChronoUnit.DAYS).toString()

    private suspend fun FuelstatApi.vehicle(type: FuelType) = createVehicle(
        VehiclePatch().apply { name = type.name; fuelType = type; odometerKm = 1000.0 },
        id = UUID.randomUUID().toString(),
    )

    private suspend fun FuelstatApi.fill(vehicle: Vehicle, days: Long, km: Int?, liters: Double, unitKey: String) =
        createFillup(
            vehicle.id,
            FillupPatch().apply {
                filledAt = daysAgo(days)
                odometerKm = km
                amount = liters
                totalCostEur = liters * 1.5
                unit = unitKey
                station = "Aral & Söhne"
            },
        )

    @Test
    fun `vehicles from create to delete`() = live { api ->
        val id = UUID.randomUUID().toString()
        val fields = VehiclePatch().apply {
            name = "Golf"
            fuelType = FuelType.E5
            fuels = listOf("super_e5", "super_e10")
            defaultFuel = "super_e10"
            licensePlate = "aa-b 1"
            purchaseDate = "2025-01-01"
            purchasePrice = 15900.5
        }
        val vehicle = api.createVehicle(fields, id)
        assertEquals(id, vehicle.id)
        assertEquals(id, api.createVehicle(fields, id).id, "a repeat creates nothing twice")
        assertEquals("AA-B 1", vehicle.licensePlate)

        val changed = api.updateVehicle(
            id,
            vehicle.toPatch().apply { brand = "VW"; purchasePrice = null }.changedFrom(vehicle.toPatch()),
            vehicle.updatedAt,
        )
        assertEquals("VW", changed.brand)
        assertNull(changed.purchasePrice)
        assertEquals("2025-01-01", changed.purchaseDate)
        val conflict = assertFailsWith<ApiException.Http> {
            api.updateVehicle(id, VehiclePatch().apply { brand = "X" }, "2020-01-01T00:00:00.000Z")
        }
        assertEquals("conflict", conflict.code)

        val png = Base64.getDecoder()
            .decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==")
        assertNotNull(api.uploadVehiclePhoto(id, png, "image/png", "a.png").imageUrl)
        assertNull(api.removeVehiclePhoto(id).imageUrl)

        assertEquals(VehicleStatus.SOLD, api.markVehicleSold(id, price = 9000.0, odometerKm = 50000).status)
        assertEquals(listOf(id), api.allVehicles(VehicleFilter.ARCHIVED).map { it.id })
        assertEquals(VehicleStatus.DECOMMISSIONED, api.markVehicleDecommissioned(id).status)
        assertEquals(VehicleStatus.ACTIVE, api.reactivateVehicle(id).status)

        assertEquals(VehicleRole.OWNER, api.vehicleMembers(id).role)
        assertTrue(api.fuels().defaultsFor(FuelType.PHEV).isNotEmpty())
        api.deleteVehicle(id)
        assertTrue(api.allVehicles().isEmpty())
    }

    @Test
    fun `entries and statistics of a petrol car`() = live { api ->
        val vehicle = api.vehicle(FuelType.E5)
        listOf(90L to 1500, 60L to 2100, 30L to 2700, 5L to 3300).forEach { (days, km) -> api.fill(vehicle, days, km, 38.0, "l") }
        val fillup = api.fill(vehicle, 1, null, 20.0, "l")
        val patched = api.updateFillup(fillup.id, FillupPatch().apply { odometerKm = 100; station = null }, fillup.updatedAt)
        assertNull(patched.station)
        assertEquals(1, api.timeline(vehicle.id, query = "söhne", perPage = 1).data.size)
        api.updateFillup(fillup.id, FillupPatch().apply { odometerKm = null })
        assertTrue(api.fill(vehicle, 0, 10, 1.0, "l").warnings.isNotEmpty())

        val entry = api.createEntry(
            vehicle.id,
            EntryPatch().apply {
                category = "Wartung"
                amountEur = 250.0
                odometerKm = 2650
                occurredAt = daysAgo(31)
                vendor = "Werkstatt Bauer"
                parts = listOf(EntryPart("oil", costShare = 80.0), EntryPart("cabin_filter"))
            },
        )
        assertEquals(setOf("oil", "cabin_filter"), entry.parts.map { it.key }.toSet())
        assertEquals(entry.parts, api.updateEntry(entry.id, EntryPatch().apply { vendor = "Bauer" }, entry.updatedAt).parts)

        val trip = api.createTrip(
            vehicle.id,
            TripPatch().apply { odometerEnd = 3350; distanceKm = 50.0; purpose = TripPurpose.BUSINESS; endPlace = "Ulm"; startedAt = daysAgo(3) },
        )
        assertEquals(3300, trip.odometerStart)
        assertEquals("Test", api.updateTrip(trip.id, TripPatch().apply { note = "Test" }, trip.updatedAt).note)
        assertEquals(50.0, api.tripSummary(vehicle.id).totalKm)
        assertEquals(1, api.trips(vehicle.id, purpose = TripPurpose.BUSINESS).data.size)

        assertEquals(1, api.timeline(vehicle.id, missingOdometer = true).pagination.total)
        assertEquals(listOf(EntryKind.TRIP), api.timeline(vehicle.id, kinds = setOf(EntryKind.TRIP)).data.map { it.kind })
        assertNotNull(api.vehicleStats(vehicle.id).avgConsumption)
        assertTrue(api.vehicleConsumption(vehicle.id).byEnergy.getValue("petrol").segments.isNotEmpty())
        assertEquals(250.0, api.vehicleCosts(vehicle.id).largestExpenses.first().cost)
        assertTrue(!api.totalCostOfOwnership(vehicle.id).complete)
        assertEquals(100.0, api.setBudget(vehicle.id, 100.0, mapOf("fix" to 20.0)).month.budget)
        assertNull(api.setBudget(vehicle.id, null).budget)
        assertTrue(api.reminders(vehicle.id).any { it.category == "Wartung" })

        val part = api.createPart(vehicle.id, "Dachbox")
        assertEquals("Box", api.renamePart(vehicle.id, checkNotNull(part.id), "Box").name)
        assertEquals(PartInterval(12, null), api.setPartInterval(vehicle.id, part.key, 12, null))
        assertTrue(api.partCatalog(vehicle.id).parts.any { it.key == part.key && !it.builtin })
        assertTrue(api.serviceOverview(vehicle.id).parts.any { it.key == "oil" && it.totalCost == 80.0 })
        api.deletePart(vehicle.id, part.id)

        api.deleteTrip(trip.id)
        assertEquals(fillup.id, api.deleteFillup(fillup.id).deletedId)
        assertEquals("fillup_not_found", assertFailsWith<ApiException.Http> { api.fillup(fillup.id) }.code)
        api.deleteEntry(entry.id)
        assertEquals(5, api.fillups(vehicle.id).pagination.total)
        assertEquals(0, api.entries(vehicle.id).pagination.total)
    }

    @Test
    fun `electric and plug-in hybrid`() = live { api ->
        val electric = api.vehicle(FuelType.ELECTRIC)
        val charge = api.createFillup(
            electric.id,
            FillupPatch().apply {
                amount = 40.0; totalCostEur = 12.0; odometerKm = 1300; chargeType = ChargeType.HOME
                socBeforePct = 20; socAfterPct = 80; chargeMinutes = 240
            },
        )
        assertTrue(charge.isCharge)
        assertEquals(ChargeType.HOME, api.fillup(charge.id).chargeType)
        assertEquals(1, api.timeline(electric.id).count(EntryKind.CHARGE))

        val hybrid = api.vehicle(FuelType.PHEV)
        listOf(40L to 1500, 20L to 2300, 2L to 3100).forEach { (days, km) ->
            api.fill(hybrid, days, km, 30.0, "l")
            api.fill(hybrid, days - 1, km + 40, 12.0, "kwh")
        }
        val consumption = api.vehicleConsumption(hybrid.id)
        assertEquals(setOf("petrol", "electricity"), consumption.byEnergy.keys)
        assertEquals("costPer100km", api.vehicleStats(hybrid.id).primary?.metric)
    }

    @Test
    fun `own categories, export and import`() = live { api ->
        val catalog = api.categories()
        val own = api.createCategory("Fähre", catalog.custom.icons.first(), catalog.custom.colors.first(), catalog.groups.last().key)
        val vehicle = api.vehicle(FuelType.E5)
        api.fill(vehicle, 10, 1400, 30.0, "l")
        api.createEntry(vehicle.id, EntryPatch().apply { category = own.key; amountEur = 45.0; description = "Föhr; \"hin\"" })
        api.createTrip(vehicle.id, TripPatch().apply { odometerStart = 1400; odometerEnd = 1420 })

        val file = api.exportEntries(vehicle.id)
        assertTrue(file.fileName.orEmpty().endsWith(".csv"))
        assertTrue(api.exportTrips(vehicle.id).bytes.isNotEmpty())
        val table = CsvTable.read(file.bytes)
        val target = api.vehicle(FuelType.E5)
        val plan = CsvImport.plan(table, CsvImport.detectMapping(table.header), api.categories().categories, api.fuels().fuels)
        assertEquals(0, plan.problemCount)
        assertEquals("Föhr; \"hin\"", plan.rows.entries.first { it.category == own.key }.description)
        val preview = api.importEntries(target.id, plan.rows.fillups, plan.rows.entries, dryRun = true)
        assertTrue(preview.dryRun && preview.imported.fillups == 1)
        assertEquals(0, api.timeline(target.id).pagination.total)
        assertEquals(preview.imported, api.importEntries(target.id, plan.rows.fillups, plan.rows.entries).imported)
        val again = api.importEntries(target.id, plan.rows.fillups, plan.rows.entries)
        assertEquals(0, again.imported.total)
        assertEquals(again.skipped.total, again.duplicates.size)

        val inUse = assertFailsWith<ApiException.Http> { api.deleteCategory(checkNotNull(own.id)) }
        assertEquals("category_in_use", inUse.code)
        assertEquals(2, inUse.body?.entries)
        assertEquals("Reederei", api.updateCategory(checkNotNull(own.id), name = "Reederei").name)
        assertEquals(2, api.deleteCategory(own.id, moveTo = "Sonstiges").moved)
    }
}
