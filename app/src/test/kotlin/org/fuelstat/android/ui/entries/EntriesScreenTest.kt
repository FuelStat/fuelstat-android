package org.fuelstat.android.ui.entries

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.captureRoboImage
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.ui.LoadState
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.ChargeType
import org.fuelstat.core.api.EntryKind
import org.fuelstat.core.api.EntryPart
import org.fuelstat.core.api.ExpenseEntry
import org.fuelstat.core.api.Fillup
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Pagination
import org.fuelstat.core.api.Timeline
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.api.TimelineMonth
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.VehicleStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

object SampleEntries {
    val golf = Vehicle(id = "v1", name = "VW Golf", fuelType = FuelType.E10, licensePlate = "B-FS 1234")
    val lookups = EntryLookups(
        CategoryCatalog(
            categories = listOf(
                Category("Werkstatt", "Werkstatt", "fa-tools", "#fd7e14"),
                Category("TUV", "TÜV", "fa-calendar-check", "#d63384"),
                Category("Versicherung", "Versicherung", "fa-shield-alt", "#6f42c1"),
            ),
        ),
    )
    val items = listOf(
        TimelineItem(
            "fillup", EntryKind.FUEL, "1", "2026-11-08T09:00:00Z", category = "Tankfuellung", cost = 62.3,
            amount = 36.9, unit = "l", odometerKm = 84312, isFull = true, place = "Aral Hauptstraße", consumption = 6.43,
        ),
        TimelineItem(
            "entry", EntryKind.EXPENSE, "2", "2026-11-02T09:00:00Z", category = "Werkstatt", cost = 149.0,
            description = "Ölwechsel",
        ),
        TimelineItem(
            "trip", EntryKind.TRIP, "3", "2026-10-31T09:00:00Z", purpose = TripPurpose.BUSINESS, distanceKm = 124.0,
            startPlace = "Aalen", endPlace = "Ulm", countsAsCost = false,
        ),
        TimelineItem(
            "fillup", EntryKind.CHARGE, "4", "2026-10-20T09:00:00Z", cost = 18.4, amount = 40.0, unit = "kwh",
            isFull = false, place = "Stadtwerke", chargeType = ChargeType.DC, socBeforePct = 20, socAfterPct = 80,
            createdBy = "other", createdByName = "Kim",
        ),
        TimelineItem(
            "entry", EntryKind.ODOMETER, "5", "2026-10-01T09:00:00Z", category = "Kilometerstand", cost = 0.0,
            odometerKm = 83000, countsAsCost = false,
        ),
    )
    val timeline = Timeline(
        items,
        Pagination(total = 5),
        listOf(TimelineMonth("2026-11", 2, 211.3), TimelineMonth("2026-10", 3, 18.4)),
        listOf(2026, 2025),
        mapOf("fuel" to 1, "charge" to 1, "expense" to 1, "trip" to 1, "odometer" to 1),
        1,
    )
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h900dp-xhdpi")
class EntriesScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val resources get() = RuntimeEnvironment.getApplication().resources
    private val state = EntriesUiState(
        vehicle = SampleEntries.golf, userId = "me", lookups = SampleEntries.lookups,
        pages = EntryPages.of(SampleEntries.timeline), loading = false,
    )

    @Test
    fun listLight() = capture("entries-light") { List(state) }

    @Test
    fun listDark() = capture("entries-dark", dark = true) { List(state) }

    @Test
    fun nothingFound() = capture("entries-empty") {
        List(
            state.copy(
                filter = EntryFilter(query = "xyz"),
                pages = state.pages!!.copy(items = emptyList(), total = 0),
            ),
        )
    }

    @Test
    fun chargeDetail() = capture("entry-charge") {
        Detail(
            EntryRecord.Refuel(
                Fillup(
                    "4", amount = 40.0, unit = "kwh", totalCostEur = 18.4, pricePerUnit = 0.46, station = "Stadtwerke",
                    filledAt = "2026-10-20T09:00:00Z", isFull = false, chargeType = ChargeType.DC, socBeforePct = 20,
                    socAfterPct = 80, chargeMinutes = 85, createdByName = "Kim",
                ),
            ),
        )
    }

    @Test
    fun expenseDetailDark() = capture("entry-expense-dark", dark = true) {
        Detail(
            EntryRecord.Expense(
                ExpenseEntry(
                    "2", category = "Werkstatt", amountEur = 389.9, odometerKm = 84000, vendor = "Autohaus Bauer",
                    occurredAt = "2026-11-02T09:00:00Z", description = "Große Inspektion mit Ölwechsel und Bremsflüssigkeit",
                    parts = listOf(EntryPart("oil", "Motoröl & Filter", 96.5), EntryPart("x")),
                ),
            ),
        )
    }

    @Test
    fun pagesAreMergedWithoutDuplicates() {
        val first = EntryPages.of(SampleEntries.timeline.copy(data = SampleEntries.items.take(3), pagination = Pagination(1, 3, 5, 2, true)))
        val all = first + SampleEntries.timeline.copy(
            data = SampleEntries.items.drop(2), pagination = Pagination(2, 3, 5, 2, false),
            months = listOf(TimelineMonth("2026-10", 3, 18.4)),
        )
        assertEquals(listOf("1", "2", "3", "4", "5"), all.items.map { it.id })
        assertEquals(listOf("2026-11", "2026-10"), all.byMonth.keys.toList())
        assertEquals(setOf("2026-11", "2026-10"), all.months.keys)
        assertFalse(all.hasMore)
    }

    @Test
    fun textsOfRows() {
        fun subtitle(index: Int) = SampleEntries.items[index].subtitleText(SampleEntries.golf, SampleEntries.lookups, "me", resources)
            .replace('\u00A0', ' ').replace("\u2060", "")
        assertEquals("08.11.2026 · 84.312 km · 6,4 l/100 km", subtitle(0))
        assertEquals("20.10.2026 · Schnelllader, DC · 20 % auf 80 % · Teilladung · von Kim", subtitle(3))
        assertEquals("Fahrt · dienstlich", SampleEntries.items[2].titleText(SampleEntries.lookups, resources))
        assertEquals("124 km", SampleEntries.items[2].amountText())
        assertEquals(null, SampleEntries.items[4].amountText())
        assertEquals("Uraltes", SampleEntries.items[1].copy(category = "Uraltes").titleText(SampleEntries.lookups, resources))
    }

    @Test
    fun editRights() {
        val shared = SampleEntries.golf.copy(role = VehicleRole.EDITOR)
        assertTrue(canEditEntry(SampleEntries.golf, "other", "me"))
        assertTrue(canEditEntry(shared, "me", "me"))
        assertFalse(canEditEntry(shared, "other", "me"))
        assertFalse(canEditEntry(shared.copy(role = VehicleRole.VIEWER), "me", "me"))
        assertFalse(canEditEntry(SampleEntries.golf.copy(status = VehicleStatus.SOLD), "me", "me"))
        assertFalse(canEditEntry(null, "me", "me"))
    }

    @Composable
    private fun List(state: EntriesUiState) = EntriesContent(state, {}, {}, {}, {}, {})

    @Composable
    private fun Detail(record: EntryRecord) = EntryDetailContent(
        EntryDetailUiState(SampleEntries.golf, "me", SampleEntries.lookups, LoadState(record, false)), {}, {}, {}, {},
    )

    private fun capture(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            FuelstatTheme(dark) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                    Box(Modifier.testTag("page").background(MaterialTheme.colorScheme.background)) { content() }
                }
            }
        }
        rule.onNodeWithTag("page").captureRoboImage("build/outputs/roborazzi/$name.png")
    }
}
