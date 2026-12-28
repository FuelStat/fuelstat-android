package org.fuelstat.android.ui.capture

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.fuelstat.android.data.SaveResult
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.core.BERLIN
import org.fuelstat.core.FillupAmounts.Field
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.ChargeType
import org.fuelstat.core.api.DeviceInfo
import org.fuelstat.core.api.EntryPatch
import org.fuelstat.core.api.FillupPatch
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.RegisterResult
import org.fuelstat.core.api.TokenPair
import org.fuelstat.core.api.TokenSource
import org.fuelstat.core.api.TripPatch
import org.fuelstat.core.api.VehiclePatch
import org.fuelstat.core.api.categories
import org.fuelstat.core.api.createCategory
import org.fuelstat.core.api.createEntry
import org.fuelstat.core.api.createFillup
import org.fuelstat.core.api.createTrip
import org.fuelstat.core.api.createVehicle
import org.fuelstat.core.api.deleteAccount
import org.fuelstat.core.api.deleteCategory
import org.fuelstat.core.api.entry
import org.fuelstat.core.api.fillup
import org.fuelstat.core.api.fillups
import org.fuelstat.core.api.fuels
import org.fuelstat.core.api.health
import org.fuelstat.core.api.partCatalog
import org.fuelstat.core.api.register
import org.fuelstat.core.api.serviceOverview
import org.fuelstat.core.api.trip
import org.fuelstat.core.api.tripSummary
import org.fuelstat.core.api.updateEntry
import org.fuelstat.core.api.updateFillup
import org.fuelstat.core.api.updateTrip
import org.fuelstat.core.api.vehicle
import org.junit.Test
import java.net.URI
import java.time.LocalDateTime
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The forms against a real backend when `BIAZU_TEST_API` names a local one; otherwise nothing happens. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveCaptureTest {
    private val baseUrl = System.getenv("BIAZU_TEST_API").orEmpty()
    private var tokens: TokenPair? = null
    private lateinit var api: FuelstatApi
    private lateinit var vehicleId: String

    private inner class Gateway : CaptureGateway by FakeCaptureGateway() {
        override suspend fun vehicle(id: String) = api.vehicle(id)
        override suspend fun fuels() = api.fuels()
        override suspend fun recentFillups(vehicleId: String) = api.fillups(vehicleId).data
        override suspend fun currentOdometer(vehicleId: String) = api.serviceOverview(vehicleId).currentOdometerKm
        override suspend fun categories() = api.categories()
        override suspend fun parts(vehicleId: String) = api.partCatalog(vehicleId)
        override suspend fun allowedPurposes(vehicleId: String) = api.tripSummary(vehicleId).allowedPurposes
        override suspend fun fillup(id: String) = api.fillup(id)
        override suspend fun entry(id: String) = api.entry(id)
        override suspend fun trip(id: String) = api.trip(id)
        override suspend fun createFillup(vehicleId: String, fields: FillupPatch, id: String) =
            api.createFillup(vehicleId, fields, id).let { SaveResult.Saved(it.id, it.warnings) }
        override suspend fun createEntry(vehicleId: String, fields: EntryPatch, id: String) =
            api.createEntry(vehicleId, fields, id).let { SaveResult.Saved(it.id, it.warnings) }
        override suspend fun createTrip(vehicleId: String, fields: TripPatch, id: String) =
            api.createTrip(vehicleId, fields, id).let { SaveResult.Saved(it.id, it.warnings) }
        override suspend fun updateFillup(id: String, fields: FillupPatch, expectedUpdatedAt: String?) =
            api.updateFillup(id, fields, expectedUpdatedAt)
        override suspend fun updateEntry(id: String, fields: EntryPatch, expectedUpdatedAt: String?) =
            api.updateEntry(id, fields, expectedUpdatedAt)
        override suspend fun updateTrip(id: String, fields: TripPatch, expectedUpdatedAt: String?) =
            api.updateTrip(id, fields, expectedUpdatedAt)
    }

    private suspend fun open(kind: CaptureKind, editId: String? = null): CaptureViewModel =
        CaptureViewModel(Gateway(), CaptureRoute(kind, vehicleId, editId), SavedStateHandle()).also { model ->
            model.awaitState { !it.loading && (it.kind != CaptureKind.EXPENSE || it.categories != null) }
            assertNull(model.state.value.loadError)
        }

    private suspend fun CaptureViewModel.awaitState(condition: (CaptureState) -> Boolean): CaptureState =
        withTimeout(10_000) { state.first(condition) }

    private suspend fun CaptureViewModel.saveAndWait(): CaptureState {
        save()
        return awaitState { !it.saving }
    }

    private suspend fun CaptureViewModel.saveDone(): String {
        val state = saveAndWait()
        assertEquals(CaptureDone.SAVED, state.done, "${state.errors} ${state.message} ${state.warnings}")
        return state.draft.editId ?: state.draft.newId
    }

    @Test
    fun forms() = runBlocking {
        if (baseUrl.isEmpty()) return@runBlocking
        check(URI(baseUrl).host in setOf("127.0.0.1", "localhost")) { "Only a local backend is allowed" }
        Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1))
        val source = object : TokenSource {
            override suspend fun accessToken() = tokens?.accessToken
            override suspend fun renew(rejected: String): String? = null
        }
        api = FuelstatApi(baseUrl, OkHttpClient(), tokens = source)
        val email = "live-${UUID.randomUUID()}@example.org"
        val account = assertIs<RegisterResult.SignedIn>(
            api.register(email, "Startwert-4711", api.health().termsVersion, DeviceInfo("Live-Test", "0.3.0")),
        )
        tokens = account.tokens
        try {
            vehicleId = api.createVehicle(VehiclePatch().apply { name = "GTE"; fuelType = FuelType.PHEV }).id
            fillups()
            charge()
            expense()
            trip()
            categories()
        } finally {
            api.deleteAccount(account.user.id)
            Dispatchers.resetMain()
        }
    }

    private suspend fun fillups() {
        val model = open(CaptureKind.FUEL)
        model.edit { it.copy(odometer = "50000", station = "Aral") }
        model.setAmount(Field.AMOUNT, "40")
        model.setAmount(Field.PRICE_PER_UNIT, "1,7")
        val id = model.saveDone()
        assertEquals(68.0, api.fillup(id).totalCostEur)
        assertEquals("super_e5", api.fillup(id).fuel)

        // A lower odometer value is stored with a warning and corrected in the same entry
        val second = open(CaptureKind.FUEL)
        assertEquals(50000, second.awaitState { it.currentOdometer != null }.currentOdometer)
        second.edit { it.copy(odometer = "4000") }
        second.setAmount(Field.AMOUNT, "30")
        second.setAmount(Field.TOTAL, "50")
        assertTrue(second.saveAndWait().warnings.isNotEmpty())
        second.correctAfterWarning()
        second.awaitState { !it.loading && it.editing }
        second.edit { it.copy(odometer = "50400") }
        assertEquals(50400, api.fillup(second.saveDone()).odometerKm)
        assertEquals(2, api.fillups(vehicleId).data.size)

        // Older than 14 days: only the odometer
        val old = open(CaptureKind.FUEL)
        old.edit { it.copy(at = LocalDateTime.now(BERLIN).minusDays(20).withNano(0).toString()) }
        old.setAmount(Field.AMOUNT, "20")
        old.setAmount(Field.TOTAL, "34")
        val oldId = old.saveDone()
        val late = open(CaptureKind.FUEL, oldId)
        assertTrue(late.state.value.draft.onlyOdometer)
        late.edit { it.copy(odometer = "49000", odometerEstimated = true) }
        late.saveDone()
        assertEquals(49000 to true, api.fillup(oldId).let { it.odometerKm to it.odometerEstimated })

        conflict(id)
    }

    private suspend fun conflict(id: String) {
        val model = open(CaptureKind.FUEL, id)
        api.updateFillup(id, FillupPatch().apply { station = "Shell" })
        model.edit { it.copy(station = "Jet") }
        val state = model.saveAndWait()
        assertTrue(state.conflict)
        model.reloadAfterConflict()
        val reloaded = model.awaitState { !it.loading && !it.conflict }
        assertEquals("Jet" to "Shell", reloaded.form.station to reloaded.draft.baseline.station)
    }

    private suspend fun charge() {
        val model = open(CaptureKind.CHARGE)
        assertEquals("kwh", model.state.value.unit)
        model.edit { it.copy(chargeType = ChargeType.HOME, socBefore = "80", socAfter = "20", chargeMinutes = "90") }
        model.setAmount(Field.AMOUNT, "9,5")
        model.setAmount(Field.TOTAL, "0")
        assertEquals(setOf(CaptureField.SOC_AFTER), model.saveAndWait().errors.keys)
        model.edit { it.copy(socAfter = "95") }
        val stored = api.fillup(model.saveDone())
        assertEquals("electricity", stored.fuel)
        assertEquals(95, stored.socAfterPct)
        assertEquals(0.0, stored.totalCostEur)
    }

    private suspend fun expense() {
        val model = open(CaptureKind.EXPENSE)
        model.awaitState { it.parts != null }
        val part = model.state.value.parts!!.parts.first().key
        model.edit { it.copy(category = "Werkstatt", cost = "100", vendor = "Meister Müller", parts = mapOf(part to "120")) }
        assertEquals(setOf(CaptureField.PARTS), model.saveAndWait().errors.keys)
        model.edit { it.copy(parts = mapOf(part to "60,5")) }
        val id = model.saveDone()
        assertEquals(60.5, api.entry(id).parts.single().costShare)

        // A category without parts removes them
        val change = open(CaptureKind.EXPENSE, id)
        change.edit { it.copy(category = "Steuer") }
        change.saveDone()
        assertEquals("Steuer" to 0, api.entry(id).let { it.category to it.parts.size })

        val reading = open(CaptureKind.ODOMETER)
        reading.edit { it.copy(odometer = "50500", description = "Parkhaus") }
        val readingId = reading.saveDone()
        assertEquals(CaptureKind.ODOMETER, open(CaptureKind.EXPENSE, readingId).state.value.kind)
    }

    private suspend fun trip() {
        val model = open(CaptureKind.TRIP)
        model.edit { it.copy(odometerStart = "50700", odometer = "50600", from = "Köln", to = "Bonn") }
        assertEquals(setOf(CaptureField.ODOMETER_START), model.saveAndWait().errors.keys)
        model.edit { it.copy(odometerStart = "50500") }
        val id = model.saveDone()
        assertEquals(100.0, api.trip(id).distanceKm)
        val change = open(CaptureKind.TRIP, id)
        change.edit { it.copy(byDistance = true, distance = "30") }
        change.saveDone()
        assertEquals(30.0, api.trip(id).distanceKm)
    }

    private suspend fun categories() {
        val rules = api.categories().custom
        if (!rules.canCreate) return
        val own = api.createCategory("Garage", rules.icons.first(), rules.colors.first(), "fix")
        val id = open(CaptureKind.EXPENSE).let { model ->
            model.edit { it.copy(category = own.key, cost = "80") }
            model.saveDone()
        }
        val error = assertFailsWith<ApiException.Http> { api.deleteCategory(own.id!!) }
        assertEquals("category_in_use" to 1, error.code to error.body?.entries)
        api.deleteCategory(own.id!!, "Sonstiges")
        assertEquals("Sonstiges", api.entry(id).category)
    }
}
