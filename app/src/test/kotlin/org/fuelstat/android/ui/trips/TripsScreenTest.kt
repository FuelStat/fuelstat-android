package org.fuelstat.android.ui.trips

import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.transfer.captureScreen
import org.fuelstat.android.ui.transfer.screenVariants
import org.fuelstat.core.api.Pagination
import org.fuelstat.core.api.PurposeSummary
import org.fuelstat.core.api.Trip
import org.fuelstat.core.api.TripMonth
import org.fuelstat.core.api.TripPage
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.TripSummary
import org.fuelstat.core.api.TripSummaryMonth
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private fun trip(id: String, at: String, km: Double, from: String?, to: String?, purpose: TripPurpose, note: String? = null) =
    Trip(id, startedAt = at, distanceKm = km, startPlace = from, endPlace = to, purpose = purpose, note = note)

private val data = TripsData(
    summary = TripSummary(
        count = 22, totalKm = 1149.0, businessShare = 75.2, costPerKm = 0.2722,
        byPurpose = mapOf(
            "private" to PurposeSummary(190.0, 5, 51.72),
            "business" to PurposeSummary(864.0, 12, 235.18),
            "commute" to PurposeSummary(95.0, 5, 25.86),
        ),
        months = (1..12).map { TripSummaryMonth("2026-%02d".format(it), (it % 3) * 19.0, (it % 4) * 40.0, 19.0) },
    ),
    trips = listOf(
        trip("1", "2026-12-11T08:00:00Z", 68.0, "Aalen", "Ulm", TripPurpose.BUSINESS, "Messe"),
        // 23:30 UTC is already the next month in Berlin
        trip("2", "2026-11-30T23:30:00Z", 12.5, null, null, TripPurpose.COMMUTE),
        trip("3", "2026-11-22T08:00:00Z", 76.0, "Aalen", "Stuttgart", TripPurpose.PRIVATE),
    ),
    months = mapOf("2026-12" to TripMonth("2026-12", 2, 80.5), "2026-11" to TripMonth("2026-11", 1, 76.0)),
    years = listOf(2026, 2025), page = 1, hasMore = false, canAdd = true,
)

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h1800dp-xhdpi")
class TripsScreenTest(private val variant: String, private val dark: Boolean, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun trips() = rule.captureScreen("trips", variant, dark, fontScale) {
        TripsContent(TripsState(load = LoadState(data, loading = false)), TripsActions())
    }

    @Test
    fun `months follow the time in Berlin`() =
        assertEquals(mapOf("2026-12" to listOf("1", "2"), "2026-11" to listOf("3")), data.byMonth.mapValues { (_, t) -> t.map { it.id } })

    @Test
    fun `a page that overlaps adds only new trips`() {
        val next = TripPage(
            listOf(data.trips.last(), trip("4", "2026-10-02T08:00:00Z", 5.0, null, null, TripPurpose.PRIVATE)),
            Pagination(hasMore = false), listOf(TripMonth("2026-10", 1, 5.0)),
        )
        val all = data.plus(next)
        assertEquals(listOf("1", "2", "3", "4"), all.trips.map { it.id })
        assertEquals(3, all.months.size)
        assertFalse(all.hasMore)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = screenVariants
    }
}
