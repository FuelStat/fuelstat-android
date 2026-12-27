package org.fuelstat.android.ui.offline

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.fuelstat.android.R
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.core.sync.NewEntryKind
import org.fuelstat.core.sync.NewEntryRequest
import org.fuelstat.core.sync.OutboxEntry
import org.fuelstat.core.sync.OutboxError
import org.fuelstat.core.sync.OutboxStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h1100dp-xhdpi")
class OutboxScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val entries = listOf(
        entry("1", NewEntryKind.FILLUP, """{"amount":40.5,"unit":"l","totalCostEur":70.2,"filledAt":"2026-12-24T17:05:00Z"}"""),
        entry("2", NewEntryKind.FILLUP, """{"amount":31,"fuel":"electricity","filledAt":"2026-12-24T18:05:00Z"}""")
            .copy(status = OutboxStatus.SENDING),
        entry("3", NewEntryKind.TRIP, """{"startPlace":"Aalen","endPlace":"Ulm","startedAt":"2026-12-23T07:00:00Z"}""")
            .copy(status = OutboxStatus.FAILED, error = OutboxError(409, "vehicle_archived", "x")),
    )

    @Test
    fun light() = capture("light", false) { Screen() }

    @Test
    fun dark() = capture("dark", true) { Screen() }

    @Test
    @Config(qualifiers = "de-w400dp-h2400dp-xhdpi")
    fun largeFont() = capture("font200", false, 2f) { Screen() }

    @Test
    fun empty() = capture("empty", false) { OutboxContent(OutboxState(emptyList()), {}, {}, {}) }

    @Test
    fun `discarding asks first`() {
        val discarded = mutableListOf<String>()
        rule.setContent { FuelstatTheme(false) { OutboxContent(OutboxState(listOf(entries[0].toItem("Golf"))), {}, {}, discarded::add) } }
        rule.onNodeWithText("Verwerfen").performClick()
        assertEquals(emptyList(), discarded)
        rule.onNodeWithText("Eintrag verwerfen?").assertExists()
        rule.onAllNodesWithText("Verwerfen")[1].performClick()
        assertEquals(listOf("1"), discarded)
    }

    @Test
    fun `items name what was captured`() {
        val fuel = entries[0].toItem("Golf")
        assertEquals("40,5 l", fuel.detail?.plain)
        assertEquals("70,20 €", fuel.cost)
        assertEquals("24.12.2026, 18:05", fuel.time)
        assertEquals("31 kWh", entries[1].toItem(null).detail?.plain)
        assertEquals(R.string.offline_error_vehicle_archived, entries[2].toItem(null).error?.id)

        val odometer = entry("4", NewEntryKind.ENTRY, """{"category":"Kilometerstand","amountEur":0,"odometerKm":125430}""").toItem(null)
        assertEquals(R.string.offline_kind_odometer, odometer.kind)
        assertEquals("125.430 km", odometer.detail?.plain)
        assertNull(odometer.cost)
        // Broken data must not break the list.
        assertNull(entry("5", NewEntryKind.ENTRY, "x").toItem(null).detail)
    }

    @Composable
    private fun Screen() = Column {
        OfflineBannerContent(OfflineBannerState("24.12.2026, 18:05", waiting = 2, failed = 1)) {}
        Box(Modifier.weight(1f)) { OutboxContent(OutboxState(entries.map { it.toItem("Golf Variant") }), {}, {}, {}) }
    }

    private fun entry(id: String, kind: NewEntryKind, body: String) =
        OutboxEntry(NewEntryRequest(kind, "v", id, body), createdAtMillis = 1_798_000_000_000)

    private fun capture(name: String, dark: Boolean, fontScale: Float = 1f, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FuelstatTheme(dark) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content) }
            }
        }
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/offline-$name.png")
    }
}
