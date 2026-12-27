package org.fuelstat.android.ui.service

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.transfer.captureScreen
import org.fuelstat.android.ui.transfer.screenVariants
import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.NextChange
import org.fuelstat.core.api.PartCatalog
import org.fuelstat.core.api.PartChange
import org.fuelstat.core.api.PartInterval
import org.fuelstat.core.api.PartLifetime
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.api.ServiceOverview
import org.fuelstat.core.api.ServicePart
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehiclePart
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

private val data = ServiceData(
    vehicle = Vehicle("v", "Golf"),
    reminders = listOf(
        Reminder("TÜV", "TUV", last = "2026-01-31", lastOdometerKm = 51720, lastDescription = "Ohne Mängel", dueDate = "2028-01-31", status = DueStatus.OK, days = 400, group = "deadline"),
        Reminder("Versicherung", "Versicherung", dueDate = "2027-01-01", status = DueStatus.SOON, days = 5, source = "faelligkeitsmonat", group = "deadline"),
        Reminder("Kfz-Steuer", "Steuer", dueDate = "2026-12-01", status = DueStatus.OVERDUE, days = -26, source = "faelligkeitsmonat", group = "deadline"),
        Reminder("Motoröl & Filter", "part:oil", last = "2026-05-11", lastOdometerKm = 55320, dueDate = "2028-05-11", dueKm = 85320, status = DueStatus.OK, days = 501, source = "bauteil", group = "part", partKey = "oil", icon = "fa-oil-can"),
        Reminder("Batterie (12 V)", "part:battery_12v", dueDate = "2026-11-20", status = DueStatus.OVERDUE, days = -37, source = "lebensdauer", group = "estimate", partKey = "battery_12v", icon = "fa-car-battery"),
        Reminder("Reifen", "Reifen", kind = "info", last = "2025-11-22", lastOdometerKm = 49200, group = "info"),
    ),
    overview = ServiceOverview(
        63492,
        parts = listOf(
            ServicePart(
                "oil", "Motoröl & Filter", "fa-oil-can", interval = PartInterval(24, 30000), changes = 2,
                last = PartChange("a", date = "2026-05-11", odometerKm = 55320), lifetime = PartLifetime(28400, 23.5),
                next = NextChange("2028-05-11", 85320, 501, DueStatus.OK, "interval"), totalCost = 183.4,
                history = listOf(
                    PartChange("a", "Wartung", "2026-05-11", 55320, 96.5, "Autohaus Bauer", "Große Inspektion"),
                    PartChange("b", "Wartung", "2024-05-30", 26920, null, "Autohaus Bauer"),
                ),
            ),
        ),
    ),
    catalog = PartCatalog(parts = listOf(VehiclePart("oil", "Motoröl & Filter"), VehiclePart("custom:1", "Dachbox", builtin = false, id = "1"), VehiclePart("tires_summer", "Sommerreifen"))),
)

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h1900dp-xhdpi")
class ServiceScreenTest(private val variant: String, private val dark: Boolean, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun service() = rule.captureScreen("service", variant, dark, fontScale, before = {
        onNodeWithText("Lebensdauer und Historie").performClick()
        // The estimate has passed, but only the fixed date is overdue
        onNodeWithText("ca. jetzt").assertExists()
    }) { ServiceContent(ServiceState(LoadState(data, loading = false)), ServiceActions()) }

    @Test
    fun `a due part opens the expense form with this part`() {
        var opened: Pair<String, String?>? = null
        rule.captureScreen("service-tap", variant, dark, fontScale) {
            ServiceContent(ServiceState(LoadState(data, loading = false)), ServiceActions(onCapture = { c, p -> opened = c to p }))
        }
        rule.onAllNodesWithText("Batterie (12 V)").onFirst().performClick()
        assertEquals("Wartung" to "battery_12v", opened)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = screenVariants
    }
}
