package org.fuelstat.android.ui.capture

import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.core.FillupAmounts.Field
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.CustomCategoryRules
import org.fuelstat.core.api.Fillup
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Trip
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.changedFrom
import java.time.LocalDateTime
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CaptureFormTest {
    private val empty = CaptureForm.empty(LocalDateTime.of(2026, 12, 27, 18, 5, 33))

    @Test
    fun `third value is filled in and typed text stays as typed`() {
        val form = empty.withAmount(Field.AMOUNT, "40", "l").withAmount(Field.PRICE_PER_UNIT, "1,7", "l")
        assertEquals("40", form.amount)
        assertEquals("1,7", form.price)
        assertEquals("68,00", form.total)
        assertTrue(form.amounts().isCalculated(Field.TOTAL))
    }

    @Test
    fun `calculated value disappears when an input is emptied`() {
        val form = empty.withAmount(Field.AMOUNT, "40", "l").withAmount(Field.TOTAL, "68", "l").withAmount(Field.TOTAL, "", "l")
        assertEquals("", form.price)
        assertEquals("40", form.amount)
    }

    @Test
    fun `three typed values that do not match can be adjusted`() {
        val form = empty.withAmount(Field.AMOUNT, "40", "l").withAmount(Field.TOTAL, "68", "l").withAmount(Field.PRICE_PER_UNIT, "1,9", "l")
        assertEquals(1.7, form.amounts().mismatch?.actualPrice)
        assertEquals("1,700", form.withAdjustedPrice().price)
    }

    @Test
    fun `price of a station is only used while it helps`() {
        assertEquals("1,689", empty.withStation("Aral", 1.689, "l").price)
        val complete = empty.withAmount(Field.AMOUNT, "40", "l").withAmount(Field.TOTAL, "68", "l").withStation("Aral", 1.9, "l")
        assertEquals("Aral", complete.station)
        assertEquals("1,700", complete.price)
    }

    @Test
    fun `required inputs per kind`() {
        assertEquals(setOf(CaptureField.AMOUNT, CaptureField.TOTAL), empty.missingFields(CaptureKind.FUEL))
        assertEquals(setOf(CaptureField.CATEGORY, CaptureField.COST), empty.missingFields(CaptureKind.EXPENSE))
        assertEquals(setOf(CaptureField.ODOMETER), empty.missingFields(CaptureKind.ODOMETER))
        assertEquals(setOf(CaptureField.ODOMETER, CaptureField.ODOMETER_START), empty.missingFields(CaptureKind.TRIP))
        assertEquals(setOf(CaptureField.ODOMETER, CaptureField.DISTANCE), empty.copy(byDistance = true).missingFields(CaptureKind.TRIP))
        // Free charging and a fill-up without odometer are fine
        assertTrue(empty.copy(amount = "12", total = "0").missingFields(CaptureKind.CHARGE).isEmpty())
        assertEquals(setOf(CaptureField.ODOMETER), empty.copy(amount = "1", total = "1", odometer = "99999999999").missingFields(CaptureKind.FUEL))
    }

    @Test
    fun `time is sent in UTC and charge fields only for charging`() {
        val fuel = empty.copy(amount = "40", total = "68", fuel = "diesel", chargeMinutes = "30").toFillupPatch(CaptureKind.FUEL, "l")
        assertEquals("2026-12-27T17:05:00Z", fuel.filledAt)
        assertNull(fuel.chargeMinutes)
        assertNull(fuel.unit)
        assertEquals(30, empty.copy(chargeMinutes = "30").toFillupPatch(CaptureKind.CHARGE, "kwh").chargeMinutes)
    }

    @Test
    fun `opening a stored fill-up changes nothing`() {
        val form = Fillup(
            id = "1", amount = 40.385, totalCostEur = 67.99, pricePerUnit = 1.6835, filledAt = "2026-12-20T08:30:41.123Z", station = "Aral",
        ).toForm()
        assertEquals("40,385", form.amount)
        assertEquals("1,684", form.price)
        val patch = form.copy(station = "Shell").toFillupPatch(CaptureKind.FUEL, "l").changedFrom(form.toFillupPatch(CaptureKind.FUEL, "l"))
        assertEquals("Shell", patch.station)
        assertNull(patch.amount)
        assertNull(patch.filledAt)
        assertTrue(form.toFillupPatch(CaptureKind.FUEL, "l").changedFrom(form.toFillupPatch(CaptureKind.FUEL, "l")).isEmpty)
    }

    @Test
    fun `trip without a start opens with its distance`() {
        val form = Trip("1", startedAt = "2026-12-20T08:30:00Z", odometerEnd = 5000, distanceKm = 12.5, purpose = TripPurpose.COMMUTE).toForm()
        assertTrue(form.byDistance)
        assertEquals("12,5", form.distance)
        assertEquals(12.5, form.toTripPatch().distanceKm)
    }

    @Test
    fun `kinds follow the fuels of the vehicle`() {
        fun kinds(type: FuelType, vararg fuels: String) = Vehicle("1", "A", type, fuels = fuels.toList()).energyKinds
        assertEquals(listOf(CaptureKind.FUEL, CaptureKind.CHARGE), kinds(FuelType.PHEV, "super_e5", "electricity"))
        assertEquals(listOf(CaptureKind.CHARGE), kinds(FuelType.ELECTRIC))
        assertEquals(listOf(CaptureKind.FUEL), kinds(FuelType.LPG, "lpg", "super_e5"))
    }

    @Test
    fun `recent stations are distinct and carry a price only for charging`() {
        val fillups = listOf(
            Fillup("1", station = "Zuhause", unit = "kwh", pricePerUnit = 0.31, filledAt = ""),
            Fillup("2", station = "zuhause ", unit = "kwh", pricePerUnit = 0.29, filledAt = ""),
            Fillup("3", station = "Aral", pricePerUnit = 1.7, filledAt = ""),
            Fillup("4", station = " ", filledAt = ""),
        )
        assertEquals(listOf(RecentStation("Zuhause", 0.31)), recentStations(fillups, CaptureKind.CHARGE))
        assertEquals(listOf(RecentStation("Aral")), recentStations(fillups, CaptureKind.FUEL))
    }

    @Test
    fun `locked categories come last and are no target for moving`() {
        val own = Category("custom:1", "Garage", custom = true, selectable = true, available = true, id = "1")
        val catalog = CategoryCatalog(
            categories = listOf(
                Category("Parken", "Parken", selectable = true, available = false),
                Category("TUV", "TÜV", selectable = true, available = true),
                Category("Fahrt", "Fahrt", form = "trip"),
                own,
            ),
            custom = CustomCategoryRules(icons = listOf("fa-tag", "fa-ferry", "fa-star")),
        )
        assertEquals(listOf("TUV", "custom:1", "Parken"), expenseCategories(catalog).map { it.key })
        assertEquals(listOf("TUV"), catalog.moveTargets(own).map { it.key })
        assertEquals(listOf("fa-tag", "fa-star"), catalog.iconChoices(null))
        assertEquals(listOf("fa-ferry", "fa-star"), catalog.iconChoices("fa-ferry"))
    }
}
