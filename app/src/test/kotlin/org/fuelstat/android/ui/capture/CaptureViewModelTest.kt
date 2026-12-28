package org.fuelstat.android.ui.capture

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.fuelstat.android.R
import org.fuelstat.android.data.SaveResult
import org.fuelstat.android.location.LocationResult
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.core.FillupAmounts.Field
import org.fuelstat.core.api.ApiErrorBody
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.EntryPatch
import org.fuelstat.core.api.FillupPatch
import org.fuelstat.core.api.OdometerWarning
import org.fuelstat.core.api.TripPatch
import org.junit.After
import org.junit.Before
import java.io.IOException
import java.time.LocalDateTime
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CaptureViewModelTest {
    private val gateway = FakeCaptureGateway()
    private val handle = SavedStateHandle()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(kind: CaptureKind, editId: String? = null, part: String? = null) =
        CaptureViewModel(gateway, CaptureRoute(kind, "v1", editId, part = part), handle) { LocalDateTime.of(2026, 12, 27, 18, 0) }

    private val CaptureViewModel.now get() = state.value

    private fun CaptureViewModel.fillIn() {
        setAmount(Field.AMOUNT, "40")
        setAmount(Field.TOTAL, "68")
    }

    @Test
    fun `new fill-up starts with the default fuel and is not dirty`() {
        val model = viewModel(CaptureKind.FUEL)
        assertEquals("super_e10", model.now.form.fuel)
        assertFalse(model.now.dirty || model.now.loading)
        assertEquals(84312, model.now.currentOdometer)
        assertEquals(listOf("Aral"), model.now.recentStations.map { it.name })
    }

    @Test
    fun `missing values are shown at the fields and nothing is sent`() {
        val model = viewModel(CaptureKind.FUEL)
        model.save()
        assertEquals(setOf(CaptureField.AMOUNT, CaptureField.TOTAL), model.now.errors.keys)
        model.fillIn()
        assertTrue(model.now.errors.isEmpty())
        assertTrue(gateway.created.isEmpty())
    }

    @Test
    fun `retry after a lost connection keeps the ID`() {
        val model = viewModel(CaptureKind.FUEL)
        model.fillIn()
        gateway.failure = ApiException.Network(IOException())
        model.save()
        assertEquals(R.string.error_network, model.now.message?.id)
        val id = model.now.draft.newId
        model.save()
        assertEquals(id, gateway.created.single().first)
        assertEquals(CaptureDone.SAVED, model.now.done)
    }

    @Test
    fun `entry stored by a lost attempt is changed instead of doubled`() {
        val model = viewModel(CaptureKind.FUEL)
        model.fillIn()
        model.edit { it.copy(station = "Shell") }
        gateway.failure = httpError(422, "idempotency_key_reused")
        model.save()
        val (id, patch, expected) = gateway.updated.single()
        assertEquals(model.now.draft.newId.ifEmpty { model.now.draft.editId }, id)
        assertEquals("Shell", (patch as FillupPatch).station)
        assertEquals("u1", expected)
        assertEquals(CaptureDone.SAVED, model.now.done)
    }

    @Test
    fun `queued entries finish with their own text`() {
        gateway.result = { SaveResult.Queued }
        val model = viewModel(CaptureKind.FUEL)
        model.fillIn()
        model.save()
        assertEquals(CaptureDone.QUEUED, model.now.done)
    }

    @Test
    fun `warnings can be accepted or corrected in the stored entry`() {
        gateway.result = { SaveResult.Saved(it, listOf(OdometerWarning("lower", "Niedriger als zuvor."))) }
        val model = viewModel(CaptureKind.FUEL)
        model.fillIn()
        model.save()
        assertEquals(listOf("Niedriger als zuvor."), model.now.warnings)
        assertNull(model.now.done)
        val id = gateway.created.single().first

        model.correctAfterWarning()
        assertEquals(id, model.now.draft.editId)
        model.edit { it.copy(odometer = "84400") }
        model.save()
        assertEquals(id, gateway.updated.single().first)
        assertEquals(1, gateway.created.size)
        assertEquals(CaptureDone.SAVED, model.now.done)
    }

    @Test
    fun `draft survives process death`() {
        viewModel(CaptureKind.FUEL, editId = "f1").edit { it.copy(station = "Jet") }
        val restored = viewModel(CaptureKind.FUEL, editId = "f1")
        assertEquals("Jet", restored.now.form.station)
        assertTrue(restored.now.dirty)
    }

    @Test
    fun `old fill-up sends only the odometer`() {
        gateway.fillup = gateway.fillup.copy(filledAt = "2026-11-01T08:00:00Z", odometerKm = null)
        val model = viewModel(CaptureKind.FUEL, editId = "f1")
        assertTrue(model.now.draft.onlyOdometer)
        model.edit { it.copy(odometer = "990", odometerEstimated = true) }
        model.save()
        val patch = gateway.updated.single().second as FillupPatch
        assertEquals(990, patch.odometerKm)
        assertEquals(true, patch.odometerEstimated)
        assertNull(patch.amount)
    }

    @Test
    fun `API can close the edit window`() {
        val model = viewModel(CaptureKind.FUEL, editId = "f1")
        model.edit { it.copy(station = "Jet", odometer = "1001") }
        gateway.failure = httpError(409, "fillup_edit_window_expired")
        model.save()
        assertTrue(model.now.draft.onlyOdometer)
        assertEquals("", model.now.form.station)
        assertEquals("1001", model.now.form.odometer)
    }

    @Test
    fun `conflict keeps the own input after reloading`() {
        val model = viewModel(CaptureKind.EXPENSE, editId = "e1")
        val vendor = "Werkstatt am Eck"
        model.edit { it.copy(cost = "120") }
        gateway.failure = httpError(409, "conflict")
        model.save()
        assertTrue(model.now.conflict)
        assertEquals("120", model.now.form.cost)
        gateway.entry = gateway.entry.copy(amountEur = 110.0, vendor = vendor, updatedAt = "u2")
        model.reloadAfterConflict()
        assertEquals("120", model.now.form.cost)
        assertEquals("110,00", model.now.draft.baseline.cost)
        assertEquals(vendor, model.now.form.vendor)
        assertEquals("u2", model.now.draft.updatedAt)
        assertTrue(model.now.dirty)
        assertTrue(model.now.reloaded)
        assertFalse(model.now.conflict)
    }

    @Test
    fun `reloading after a conflict can be tried again`() {
        val model = viewModel(CaptureKind.EXPENSE, editId = "e1")
        model.edit { it.copy(cost = "120") }
        gateway.failure = httpError(409, "conflict")
        model.save()
        gateway.loadFailure = httpError(500, "internal_error")
        model.reloadAfterConflict()
        assertTrue(model.now.conflict)
        assertFalse(model.now.loading)
        assertEquals("120", model.now.form.cost)
    }

    @Test
    fun `values that belong together are kept together`() {
        val base = CaptureForm(at = "2026-01-01T10:00", amount = "40", price = "1,500", total = "60,00", distance = "20", byDistance = true)
        val fresh = base.copy(amount = "42", price = "1,600", total = "67,20", odometerStart = "100", byDistance = false, from = "Aalen")
        val typed = base.copy(total = "61,00", price = "1,525", to = "Ulm").rebasedOn(fresh, base)
        assertEquals(listOf("40", "1,525", "61,00"), listOf(typed.amount, typed.price, typed.total))
        assertEquals("100" to false, typed.odometerStart to typed.byDistance)
        assertEquals("Aalen" to "Ulm", typed.from to typed.to)
        assertEquals(fresh, base.rebasedOn(fresh, base))
    }

    @Test
    fun `unchanged entry is not sent`() {
        val model = viewModel(CaptureKind.TRIP, editId = "t1")
        model.save()
        assertTrue(gateway.updated.isEmpty())
        assertEquals(CaptureDone.SAVED, model.now.done)
    }

    @Test
    fun `trip changes from odometer to distance`() {
        val model = viewModel(CaptureKind.TRIP, editId = "t1")
        model.edit { it.copy(byDistance = true, distance = "12,5") }
        model.save()
        val patch = gateway.updated.single().second as TripPatch
        assertFalse(patch.isEmpty)
        assertEquals(12.5, patch.distanceKm)
        assertNull(patch.odometerEnd)
    }

    @Test
    fun `API errors land at the field with limit or message`() {
        val model = viewModel(CaptureKind.EXPENSE, editId = "e1")
        model.edit { it.copy(vendor = "x") }
        gateway.failure = httpError(400, "invalid_vendor", ApiErrorBody("invalid_vendor", max = 200))
        model.save()
        assertEquals(listOf<Any>(200), model.now.errors[CaptureField.VENDOR]?.args)
        gateway.failure = httpError(403, "plan_required", ApiErrorBody("plan_required", message = "Mit Plus.", feature = "premiumCategories"))
        model.save()
        assertEquals("Mit Plus.", model.now.errors[CaptureField.CATEGORY]?.plain)
    }

    @Test
    fun `odometer reading has its category and no costs`() {
        val model = viewModel(CaptureKind.ODOMETER)
        model.edit { it.copy(odometer = "84400") }
        model.save()
        val patch = gateway.created.single().second as EntryPatch
        assertEquals("Kilometerstand", patch.category)
        assertEquals(0.0, patch.amountEur)
    }

    @Test
    fun `shortcut with a part chooses a category that allows parts`() {
        val model = viewModel(CaptureKind.EXPENSE, part = "oel")
        assertEquals("Wartung", model.now.form.category)
        model.edit { it.copy(cost = "50", parts = mapOf("oel" to "20,5")) }
        model.save()
        val part = (gateway.created.single().second as EntryPatch).parts?.single()
        assertEquals("oel", part?.key)
        assertEquals(20.5, part?.costShare)
    }

    @Test
    fun `station search uses the grade and takes over name and price`() {
        val model = viewModel(CaptureKind.FUEL)
        model.searchNearby()
        assertEquals("e10", gateway.stationType)
        val station = assertNotNull(model.now.search).fuel.single()
        model.setStation(station.title, station.prices["e10"])
        assertEquals("Aral Hauptstraße", model.now.form.station)
        assertEquals("1,689", model.now.form.price)
        assertNull(model.now.search)
    }

    @Test
    fun `station search explains refusal and quota`() {
        val model = viewModel(CaptureKind.FUEL)
        gateway.location = LocationResult.NoPermission
        model.searchNearby()
        assertEquals(R.string.capture_location_denied, model.now.search?.error?.id)
        gateway.location = LocationResult.Found(1.0, 1.0)
        gateway.stationsFailure = httpError(429, "external_quota_exceeded")
        model.searchNearby()
        assertEquals(R.string.error_external_quota, model.now.search?.error?.id)
        assertEquals(false, model.now.search?.canRetry)
    }

    @Test
    fun `fuel form waits for the vehicle`() {
        gateway.vehicle = null
        val model = viewModel(CaptureKind.FUEL)
        assertNotNull(model.now.loadError)
        gateway.vehicle = golf
        model.load()
        assertNull(model.now.loadError)
        assertEquals("super_e10", model.now.form.fuel)
    }
}
