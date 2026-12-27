package org.fuelstat.android.ui.start

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.fuelstat.android.R
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.entries.SampleEntries
import org.fuelstat.core.api.CostPerKm
import org.fuelstat.core.api.CostSum
import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.PlanFeatures
import org.fuelstat.core.api.PrimaryMetric
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.api.User
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.VehicleStats
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h1500dp-xhdpi")
class StartScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val resources get() = RuntimeEnvironment.getApplication().resources

    private val golf = SampleEntries.golf
    private val tesla = golf.copy(id = "v2", name = "Tesla Model 3", fuelType = FuelType.ELECTRIC, licensePlate = "B-FS 5678")

    private val reminders = listOf(
        Reminder("TÜV", "TUV", dueDate = "2026-11-23", status = DueStatus.SOON, days = 12, group = "deadline"),
        Reminder("Versicherung", "Versicherung", dueDate = "2027-03-01", status = DueStatus.OK, days = 110),
        Reminder("Inspektion", "Wartung", dueDate = "2026-11-06", dueKm = 90000, status = DueStatus.OVERDUE, days = -5),
        Reminder("Bremsen", "part:brakes", dueDate = "2028-03-01", status = DueStatus.OK, days = 500, group = "estimate"),
        Reminder("Reifen", "Reifen", kind = "info"),
    )

    private fun summary(primary: PrimaryMetric) = VehicleSummary(
        stats = LoadState(VehicleStats(currentOdo = 84312, missingOdometer = 2, primary = primary), false),
        costs = LoadState(
            VehicleCosts(costPerKm = CostPerKm(total = 0.142), currentMonth = CostSum(total = 182.4)), false,
        ),
        reminders = LoadState(reminders, false),
        recent = LoadState(SampleEntries.items.take(5), false),
    )

    private val state = StartUiState(
        user = User(id = "me", email = "a@example.test", pendingInvitations = 1),
        active = listOf(golf),
        selected = golf,
        lookups = SampleEntries.lookups,
        summaries = mapOf(
            golf.id to summary(PrimaryMetric("consumption", "l", 6.43)),
            tesla.id to summary(PrimaryMetric("consumption", "kwh", 16.8)),
        ),
    )

    private val fleet = state.copy(
        user = User(id = "me", email = "a@example.test", features = PlanFeatures(fleet = true)),
        active = listOf(golf, tesla),
    )

    @Test
    fun light() = capture("light", state)

    @Test
    fun dark() = capture("dark", state, dark = true)

    @Test
    fun largeType() = capture("font200", state, fontScale = 2f)

    @Test
    fun fleetList() = capture("fleet", fleet)

    @Test
    @Config(qualifiers = "de-w1000dp-h800dp-xhdpi")
    fun wide() = capture("wide", fleet.copy(hasChoice = true), twoColumns = true)

    @Test
    fun oneSectionFails() = capture(
        "error",
        state.copy(
            summaries = mapOf(
                golf.id to state.summary(golf.id).copy(reminders = LoadState(null, false, UiText(R.string.error_network))),
            ),
        ),
    )

    @Test
    fun mostUrgentDueDatesFirst() {
        assertEquals(listOf("Inspektion", "TÜV", "Versicherung"), nextDue(reminders).map { it.title })
    }

    @Test
    fun dueTextFollowsStatusOfTheApi() {
        fun text(days: Int?, status: DueStatus, km: Int? = null, group: String? = null) =
            dueText(Reminder("x", "neu", dueKm = km, status = status, days = days, group = group), resources)
        assertEquals("in 12 Tagen", text(12, DueStatus.SOON))
        assertEquals("seit 1 Tag überfällig", text(-1, DueStatus.OVERDUE))
        assertEquals("seit 5 Tagen überfällig", text(-5, DueStatus.OVERDUE))
        assertEquals("heute fällig", text(0, DueStatus.SOON))
        assertEquals("in 4 Monaten", text(110, DueStatus.OK))
        assertEquals("ca. in 4 Monaten", text(110, DueStatus.OK, group = "estimate"))
        // Kilometres reached before the date
        assertEquals("überfällig", text(135, DueStatus.OVERDUE, km = 70000))
        assertEquals("bald fällig", text(135, DueStatus.SOON, km = 70000))
        assertEquals("Datum fehlt", text(null, DueStatus.UNKNOWN))
    }

    private fun capture(
        name: String,
        state: StartUiState,
        dark: Boolean = false,
        fontScale: Float = 1f,
        twoColumns: Boolean = false,
    ) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FuelstatTheme(dark) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.testTag("page").background(MaterialTheme.colorScheme.background)) {
                            StartContent(state, StartActions(), twoColumns) { null }
                        }
                    }
                }
            }
        }
        rule.onNodeWithTag("page").captureRoboImage("build/outputs/roborazzi/start-$name.png")
    }
}
