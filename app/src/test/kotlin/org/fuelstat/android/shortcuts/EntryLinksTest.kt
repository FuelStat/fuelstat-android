package org.fuelstat.android.shortcuts

import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.core.EntryLinkKind
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleRole
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EntryLinksTest {
    @Test
    fun ownLinksLeadToTheirTarget() {
        assertEquals(EntryTarget.Capture(null, null), EntryLinks.target(EntryLinks.capture(null, null)))
        EntryLinkKind.entries.forEach {
            assertEquals(EntryTarget.Capture(it, "a-1"), EntryLinks.target(EntryLinks.capture(it, "a-1")))
        }
        assertEquals(EntryTarget.VehicleOverview("a-1"), EntryLinks.target(EntryLinks.vehicle("a-1")))
        assertEquals(EntryTarget.Service("a-1"), EntryLinks.target(EntryLinks.service("a-1")))
        assertEquals(EntryTarget.MissingOdometer("a-1"), EntryLinks.target(EntryLinks.missingOdometer("a-1")))
        assertEquals(EntryTarget.VehicleOverview("a-1"), EntryLinks.target("biazu://vehicle/a-1?ansicht=neu"))
    }

    @Test
    fun mailLinksAndForeignLinksAreLeftAlone() {
        assertNull(EntryLinks.target("biazu://email-bestaetigt"))
        assertNull(EntryLinks.target("biazu://reset-password?token=abc"))
        assertNull(EntryLinks.target("https://biazu.de/pages/email_bestaetigen.php?token=abc"))
        assertNull(EntryLinks.target("biazu://erfassen?art=unbekannt"))
        assertNull(EntryLinks.target("https://example.org"))
    }

    @Test
    fun kindFollowsTheVehicle() {
        val electric = Vehicle(id = "e", name = "ID.3", fuelType = FuelType.ELECTRIC)
        assertEquals(CaptureKind.CHARGE, captureKind(null, electric))
        assertEquals(CaptureKind.FUEL, captureKind(null, electric.copy(fuelType = FuelType.PHEV)))
        assertEquals(CaptureKind.ODOMETER, captureKind(EntryLinkKind.ODOMETER, electric))
    }

    @Test
    fun shortcutsFitThePowertrainAndTheRole() {
        val car = Vehicle(id = "c", name = "Golf", fuelType = FuelType.DIESEL)
        fun actions(vehicle: Vehicle) = shortcutActions(vehicle).map { it.name }
        assertEquals(listOf("FUEL", "EXPENSE", "ODOMETER"), actions(car))
        assertEquals(listOf("CHARGE", "EXPENSE", "ODOMETER"), actions(car.copy(fuelType = FuelType.ELECTRIC)))
        assertEquals(listOf("FUEL", "CHARGE", "EXPENSE", "ODOMETER"), actions(car.copy(fuelType = FuelType.PHEV)))
        assertEquals(emptyList(), actions(car.copy(role = VehicleRole.VIEWER)))
    }
}
