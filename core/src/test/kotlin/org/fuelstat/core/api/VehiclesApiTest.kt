package org.fuelstat.core.api

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Requests and answers around vehicles; the JSON files are shortened answers of backend 0.16.1. */
class VehiclesApiTest {
    private val server = MockWebServer()
    private val api by lazy { FuelstatApi(server.url("/api/v1").toString(), OkHttpClient()) }

    @BeforeTest
    fun setUp() = server.start()

    @AfterTest
    fun tearDown() = server.close()

    private fun respond(body: String, code: Int = 200) =
        server.enqueue(MockResponse.Builder().code(code).body(body).build())

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResource("/api/$name.json")) { "Missing fixture $name" }.readText()

    private fun sentBody(): JsonObject =
        FuelstatJson.parseToJsonElement(checkNotNull(server.takeRequest().body).utf8()).jsonObject

    @Test
    fun `vehicle with all fields`() = runTest {
        respond(fixture("vehicle"))
        val vehicle = api.vehicle("v1")
        assertEquals("Golf", vehicle.name)
        assertEquals(listOf("super_e5", "super_e10"), vehicle.fuels)
        assertEquals("super_e10", vehicle.defaultFuel)
        assertEquals(15900.0, vehicle.purchasePrice)
        assertEquals(486.2, vehicle.insurancePremium)
        assertEquals(VehicleStatus.ACTIVE, vehicle.status)
        assertTrue(vehicle.canEditVehicle)
        assertNotNull(vehicle.updatedAt)
    }

    @Test
    fun `text numbers and unknown values do not break decoding`() {
        val vehicle = FuelstatJson.decodeFromString<Vehicle>(
            """{"id":"1","name":"A","fuel_type":"new","status":"parked","role":"driver","purchase_price":"15900.00","sale_odometer_km":"12"}""",
        )
        assertEquals(15900.0, vehicle.purchasePrice)
        assertEquals(12, vehicle.saleOdometerKm)
        assertEquals(VehicleRole.VIEWER, vehicle.role, "an unknown role must not allow anything")
        assertEquals(FuelType.OTHER, vehicle.fuelType)
    }

    @Test
    fun `allVehicles walks all pages`() = runTest {
        respond("""{"data":[{"id":"1","name":"A"}],"pagination":{"current_page":1,"total_pages":2,"has_more":true}}""")
        respond("""{"data":[{"id":"2","name":"B"}],"pagination":{"current_page":2,"total_pages":2,"has_more":false}}""")
        assertEquals(listOf("1", "2"), api.allVehicles(VehicleFilter.ACTIVE).map { it.id })
        assertEquals("page=1&per_page=100&status=active", server.takeRequest().url.query)
        assertEquals("2", server.takeRequest().url.queryParameter("page"))
    }

    @Test
    fun `a patch sends only assigned fields, null clears`() = runTest {
        respond(fixture("vehicle"))
        api.updateVehicle("v1", VehiclePatch().apply { name = "Neu"; salePrice = null }, expectedUpdatedAt = "2026-01-01T00:00:00Z")
        assertEquals(
            JsonObject(
                mapOf(
                    "name" to JsonPrimitive("Neu"),
                    "salePrice" to JsonNull,
                    "expectedUpdatedAt" to JsonPrimitive("2026-01-01T00:00:00Z"),
                ),
            ),
            sentBody(),
        )
    }

    @Test
    fun `changedFrom keeps only differences`() {
        val vehicle = FuelstatJson.decodeFromString<Vehicle>(fixture("vehicle"))
        assertTrue(vehicle.toPatch().changedFrom(vehicle.toPatch()).isEmpty)
        val changes = vehicle.toPatch().apply { model = "Golf 2.0"; vin = null }.changedFrom(vehicle.toPatch())
        assertEquals(setOf("model", "vin"), changes.toJson().keys)
        assertNull(changes.name)
    }

    @Test
    fun `create sends the client id also as idempotency key`() = runTest {
        respond("""{"id":"f1","filled_at":"2026-01-01T10:00:00Z","amount":"40.000","warnings":[{"code":"jump","message":"Text","refKm":5}]}""", 201)
        val fillup = api.createFillup("v1", FillupPatch().apply { amount = 40.0; chargeType = ChargeType.DC }, id = "f1")
        assertEquals(40.0, fillup.amount)
        assertEquals("Text", fillup.warnings.single().message)
        val request = server.takeRequest()
        assertEquals("f1", request.headers["Idempotency-Key"])
        val body = FuelstatJson.parseToJsonElement(checkNotNull(request.body).utf8()).jsonObject
        assertEquals(setOf("amount", "chargeType", "vehicleId", "id"), body.keys)
        assertEquals(JsonPrimitive("dc"), body["chargeType"])
    }

    @Test
    fun `adding only the odometer leaves out expectedUpdatedAt`() = runTest {
        respond("""{"id":"f1","filled_at":"2026-01-01T10:00:00Z"}""")
        api.updateFillup("f1", FillupPatch().apply { odometerKm = 5 }, expectedUpdatedAt = "x")
        assertEquals(setOf("odometerKm"), sentBody().keys)
    }

    @Test
    fun `timeline with filters`() = runTest {
        respond(fixture("timeline"))
        val timeline = api.timeline("v1", kinds = setOf(EntryKind.FUEL, EntryKind.TRIP), year = 2026, query = " ", missingOdometer = true)
        assertEquals("page=1&per_page=25&type=fuel,trip&year=2026&missing_odometer=1", server.takeRequest().url.query)
        assertEquals(EntryKind.ODOMETER, timeline.data[0].kind)
        assertEquals(1, timeline.missingOdometer)
        assertEquals(25, timeline.count(EntryKind.FUEL))
        assertTrue(timeline.months.isNotEmpty() && timeline.years.isNotEmpty() && timeline.pagination.hasMore)
        assertTrue(timeline.data.any { it.consumption != null })
    }

    @Test
    fun `statistics answers`() = runTest {
        respond(fixture("stats"))
        assertEquals("consumption", api.vehicleStats("v").primary?.metric)
        respond(fixture("consumption_phev"))
        val consumption = api.vehicleConsumption("v")
        assertEquals(listOf("petrol", "electricity"), consumption.energies)
        assertEquals("kwh", consumption.byEnergy.getValue("electricity").unit)
        assertEquals(ChargeType.HOME, consumption.chargeTypes?.types?.first()?.type)
        assertNotNull(consumption.costPer100kmPeriods?.best?.costPer100km)
        respond(fixture("costs"))
        val costs = api.vehicleCosts("v", 2026)
        assertNotNull(costs.months.first().byGroup["kraftstoff"])
        assertNotNull(costs.byYear.first().byGroup["fix"])
        assertNotNull(costs.costPerKm?.total)
        respond(fixture("tco"))
        assertEquals("wertverlust", api.totalCostOfOwnership("v").shares.first().key)
        respond(fixture("budget"))
        val budget = api.budget("v")
        assertEquals("2026", budget.year.period)
        assertEquals(220.0, budget.budget?.monthlyTotal)
        assertEquals("previous_year", budget.forecast.items.first().basis)
        respond(fixture("reminders"))
        assertEquals(DueStatus.OK, api.reminders("v").first().status)
        respond(fixture("service"))
        val part = api.serviceOverview("v").parts.single()
        assertEquals(PartInterval(24, 30000), part.interval)
        assertEquals("interval", part.next?.source)
        respond(fixture("trips_summary"))
        assertTrue(api.tripSummary("v").byPurpose.getValue("business").count > 0)
    }

    @Test
    fun `stations with source and missing prices`() = runTest {
        respond("""{"stations":[{"id":"1","name":"JET","distanceKm":0.8,"isOpen":true,"prices":{"e5":1.719,"diesel":null}}],"source":"Tankerkönig"}""")
        val list = api.fuelStations(48.83751234, 10.00001, type = "e5")
        assertEquals("lat=48.8375&lng=10.0000&radius=5&type=e5", server.takeRequest().url.query)
        assertEquals(1.719, list.stations.single().prices["e5"])
        assertNull(list.stations.single().prices["diesel"])
        respond("""{"stations":[{"id":"1","name":"EnBW","maxKw":300,"connectors":["CCS"],"operator":null}],"source":"Open Charge Map"}""")
        assertEquals(300.0, api.chargingStations(48.8, 10.0).stations.single().maxKw)
    }

    @Test
    fun `rejected import rows`() = runTest {
        respond("""{"error":"invalid_rows","rows":[{"type":"entry","index":2,"error":"unknown_category","category":"X"}]}""", 400)
        val error = assertFailsWith<ApiException.Http> { api.importEntries("v", emptyList(), emptyList()) }
        assertEquals(listOf(ImportRowError("entry", 2, "unknown_category", "X")), error.body?.rows)
    }
}
