package org.fuelstat.android.ui.vehicles

import org.fuelstat.android.R
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.VehicleStatus
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VehicleFormValuesTest {
    private val golf = Vehicle(
        id = "1", name = "Golf", fuelType = FuelType.E5, fuels = listOf("super_e5"), defaultFuel = "super_e5",
        tankCapacity = 50.0, purchasePrice = 15900.5, serviceIntervalKm = 15000, brand = "VW",
    )

    @Test
    fun `an untouched form changes nothing`() {
        val values = golf.toFormValues()
        assertTrue(values.changedFrom(golf.toFormValues()).isEmpty())
        assertTrue(values.changedFrom(values).toPatch().isEmpty)
        assertEquals("15900,5", values["purchasePrice"])
    }

    @Test
    fun `only touched fields are in the request`() {
        val original = golf.toFormValues()
        val changes = (original + ("purchasePrice" to "16000,25") + ("brand" to " ")).changedFrom(original)
        assertEquals(setOf("purchasePrice", "brand"), changes.keys)
        val patch = changes.toPatch()
        assertEquals(16000.25, patch.purchasePrice)
        assertNull(patch.brand)
        assertNull(patch.name)
    }

    @Test
    fun `fuels without a known list are left to the API`() {
        val patch = mapOf("fuelType" to "electric", "fuels" to "", "defaultFuel" to "").toPatch()
        assertEquals(FuelType.ELECTRIC, patch.fuelType)
        assertNull(patch.fuels)
        assertTrue(mapOf("fuels" to "", "defaultFuel" to "").toPatch().isEmpty)
    }

    @Test
    fun `a far too large number is not turned into a cleared value`() {
        assertEquals(Int.MAX_VALUE, mapOf("year" to "99999999999").toPatch().year)
    }

    @Test
    fun `every form field belongs to a section, so its error can be shown`() {
        golf.toFormValues().keys.forEach { assertTrue(FormSection.of(it) != null, it) }
        assertNull(FormSection.of("expectedUpdatedAt"))
        assertEquals(R.string.vehicles_invalid_too_long, fieldErrorText("name", 100).id)
        assertEquals(R.string.vehicles_invalid_interval_km, fieldErrorText("oilIntervalKm", null).id)
    }

    @Test
    fun `moving keeps archived and shared vehicles in place`() {
        fun vehicle(id: String, role: VehicleRole = VehicleRole.OWNER, status: VehicleStatus = VehicleStatus.ACTIVE) =
            Vehicle(id, id, role = role, status = status)
        val list = listOf(
            vehicle("a"), vehicle("old", status = VehicleStatus.SOLD), vehicle("b"), vehicle("shared", VehicleRole.EDITOR),
        )
        assertEquals(listOf("b", "old", "a", "shared"), arrange(list, listOf("b", "a")).map { it.id })
        assertEquals(listOf("a", "b"), VehiclesState(list).movable.map { it.id })
        // A vehicle deleted elsewhere while its new place is saved.
        assertEquals(listOf("b", "old", "a", "shared"), arrange(list, listOf("b", "gone", "a")).map { it.id })
    }
}
