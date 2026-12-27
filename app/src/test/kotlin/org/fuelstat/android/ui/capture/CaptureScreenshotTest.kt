package org.fuelstat.android.ui.capture

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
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
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.core.FillupAmounts.Field
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.CategoryGroup
import org.fuelstat.core.api.ChargeType
import org.fuelstat.core.api.ChargingStation
import org.fuelstat.core.api.CustomCategoryRules
import org.fuelstat.core.api.FuelStation
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.PartCatalog
import org.fuelstat.core.api.PartGroup
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehiclePart
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h1300dp-xhdpi")
class CaptureScreenshotTest(private val variant: String, private val dark: Boolean, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    private val empty = CaptureForm.empty(LocalDateTime.of(2026, 12, 27, 18, 5))

    private fun state(kind: CaptureKind, form: CaptureForm) = CaptureState(
        CaptureDraft(kind, form, empty),
        vehicle = golf,
        currentOdometer = 84312,
        fuelCatalog = fuelCatalog,
        categories = categoryCatalog,
        recentStations = listOf(RecentStation("Aral Hauptstraße"), RecentStation("Shell Ring")),
        allowedPurposes = listOf(TripPurpose.PRIVATE, TripPurpose.BUSINESS),
        parts = PartCatalog(listOf(PartGroup("motor", "Motor")), listOf(VehiclePart("oel", "Motoröl", group = "motor"), VehiclePart("filter", "Ölfilter", group = "motor"))),
    )

    @Test
    fun fuel() = form("fuel", state(CaptureKind.FUEL, empty.copy(fuel = "super_e10", odometer = "84950").withAmount(Field.AMOUNT, "40,12", "l").withAmount(Field.PRICE_PER_UNIT, "1,689", "l")))

    @Test
    fun fuelErrors() = form(
        "fuel-errors",
        state(CaptureKind.FUEL, empty.copy(fuel = "super_e10", station = "Aral")).copy(
            errors = mapOf(CaptureField.AMOUNT to UiText(R.string.capture_error_amount), CaptureField.TOTAL to UiText(R.string.capture_error_total)),
            message = UiText(R.string.error_network),
        ),
    )

    @Test
    fun charge() = form(
        "charge",
        state(CaptureKind.CHARGE, empty.copy(fuel = "electricity", station = "Zuhause", chargeType = ChargeType.HOME, socBefore = "20", socAfter = "80")).let {
            it.copy(draft = it.draft.copy(editId = "1", unit = "kwh"), vehicle = Vehicle("v2", "ID.3", FuelType.ELECTRIC, fuels = listOf("electricity")))
        },
    )

    @Test
    fun expense() = form("expense", state(CaptureKind.EXPENSE, empty))

    @Test
    fun expenseParts() = form("expense-parts", state(CaptureKind.EXPENSE, empty.copy(category = "Werkstatt", cost = "149", parts = mapOf("oel" to "60"))))

    @Test
    fun odometer() = form("odometer", state(CaptureKind.ODOMETER, empty))

    @Test
    fun trip() = form("trip", state(CaptureKind.TRIP, empty.copy(from = "Köln")))

    @Test
    fun oldFillup() = form(
        "old",
        state(CaptureKind.FUEL, empty).let { it.copy(draft = CaptureDraft(CaptureKind.FUEL, empty, empty.copy(amount = "40", total = "68", station = "Aral"), "1", onlyOdometer = true)) },
    )

    @Test
    fun choice() = capture("choice") {
        CaptureChoice(Vehicle("v", "Passat GTE", FuelType.PHEV, fuels = listOf("super_e5", "electricity"))) {}
    }

    @Test
    fun stations() = capture("stations") {
        StationList(
            StationSearch(
                loading = false,
                fuel = listOf(
                    FuelStation("1", "ARAL", "Aral", "Hauptstraße", place = "Köln", distanceKm = 0.35, isOpen = true, prices = mapOf("e10" to 1.689)),
                    FuelStation("2", "Freie Tankstelle Müller und Söhne", null, "Am Alten Bahnhof", place = "Köln", distanceKm = 1.2, isOpen = false, prices = mapOf("e10" to 1.659)),
                ),
                charging = listOf(ChargingStation("3", "EnBW Schnellladepark", street = "Ring 5", place = "Köln", distanceKm = 2.4, points = 8, maxKw = 300.0, connectors = listOf("CCS", "Typ 2"), usageCost = "0,59 €/kWh")),
                source = "Tankerkönig",
            ),
            "e10", {}, { _, _ -> },
        )
    }

    private val catalog = categoryCatalog.copy(
        groups = listOf(CategoryGroup("fix", "Fixkosten"), CategoryGroup("wartung", "Werkstatt & Wartung"), CategoryGroup("unterwegs", "Parken & Maut")),
        categories = categoryCatalog.categories + Category("custom:1", "Garage", "fa-key", "#0d6efd", "fix", selectable = true, available = true, custom = true, id = "1"),
        custom = CustomCategoryRules(20, 1, true, listOf("fa-tag", "fa-key", "fa-star", "fa-ferry"), listOf("#0d6efd", "#ffc107", "#343a40")),
    )

    @Test
    fun categories() = capture("categories") { CategoriesContent(CategoriesState(LoadState(catalog, false)), {}, {}, {}, {}) }

    @Test
    fun categoryForm() = capture("category-form") {
        CategoryForm(catalog, CategoryEditor("1", "Garage", "fa-key", "#ffc107", "fix"), CategoriesState(), {}, {}, {}, {}, {})
    }

    private fun form(name: String, state: CaptureState) = capture(name) { CaptureContent(state, CaptureActions(), {}, {}) }

    private fun capture(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FuelstatTheme(dark) { Surface { Box(Modifier.testTag("page")) { content() } } }
            }
        }
        rule.onNodeWithTag("page").captureRoboImage("build/outputs/roborazzi/capture-$name-$variant.png")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = listOf(
            arrayOf<Any>("light", false, 1f),
            arrayOf<Any>("dark", true, 1f),
            arrayOf<Any>("font200", false, 2f),
        )
    }
}
