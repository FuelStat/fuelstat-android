package org.fuelstat.android.ui.vehicles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.R
import org.fuelstat.android.ui.UiText
import org.fuelstat.core.api.Energy
import org.fuelstat.core.api.Fuel
import org.fuelstat.core.api.FuelCatalog
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Invitation
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleInvitation
import org.fuelstat.core.api.VehicleMember
import org.fuelstat.core.api.VehicleMembers
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.VehicleStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h1700dp-xhdpi")
class VehiclesScreenshotTest(private val variant: String, private val dark: Boolean, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    private val golf = Vehicle(
        "1", "Golf", FuelType.E5, "VW", "Golf 1.5 TSI", 2019, licensePlate = "AA-MK 219", fuels = listOf("super_e5", "super_e10"),
        defaultFuel = "super_e10", tankCapacity = 50.0, odometerKm = 48200.0, firstRegistration = "2019-05-14",
        purchaseDate = "2025-10-28", purchasePrice = 15900.0, residualValue = 12800.0, serviceIntervalMonths = 12,
        serviceIntervalKm = 15000, insuranceCompany = "HUK-COBURG", insurancePremium = 486.2, insuranceDueMonth = 1,
    )
    private val id3 = Vehicle("2", "Familienauto mit langem Namen", FuelType.ELECTRIC, "VW", "ID.3", licensePlate = "AA-E 33E")
    private val shared = Vehicle("3", "Firmenwagen", FuelType.DIESEL, role = VehicleRole.EDITOR, ownerName = "Kim")
    private val sold = Vehicle("4", "Polo", FuelType.E10, status = VehicleStatus.SOLD, saleDate = "2026-03-12", salePrice = 4200.0)
    private val catalog = FuelCatalog(
        listOf(Energy("petrol", "Benzin", "l", 2.37), Energy("electricity", "Strom", "kwh", 0.363)),
        listOf(
            Fuel("super_e5", "Super E5", "petrol", "l"), Fuel("super_e10", "Super E10", "petrol", "l"),
            Fuel("super_plus", "Super Plus (98)", "petrol", "l"), Fuel("electricity", "Strom", "electricity", "kwh"),
        ),
        mapOf("e5" to listOf("super_e5"), "electric" to listOf("electricity")),
    )

    @Test
    fun list() = capture("list") { List(VehiclesState(listOf(golf, id3, shared, sold), loading = false)) }

    @Test
    fun sorting() = capture("sorting") { List(VehiclesState(listOf(golf, id3, shared), loading = false), sorting = true) }

    @Test
    fun onlyArchive() = capture("archive") { List(VehiclesState(listOf(sold), loading = false)) }

    @Test
    fun empty() = capture("empty") { List(VehiclesState(emptyList(), loading = false)) }

    @Test
    fun page() = capture("page") { VehiclePageScreen(golf, null, false, null, {}, {}, {}, {}, {}, {}) }

    @Test
    fun data() = capture("data") { VehicleDataScreen(VehicleDataState(golf, catalog, loading = false), null, VehicleDataActions()) }

    @Test
    fun dataArchived() = capture("data-archived") {
        VehicleDataScreen(VehicleDataState(sold, catalog, loading = false), null, VehicleDataActions())
    }

    @Test
    fun form() = capture("form") {
        val values = golf.toFormValues()
        VehicleFormScreen(
            VehicleFormState(
                isNew = false,
                values = values + ("year" to "20199"),
                original = values,
                catalog = catalog,
                fieldErrors = mapOf("year" to fieldErrorText("year", null)),
                forcedOpen = setOf(FormSection.MODEL),
            ),
            VehicleFormActions(),
        )
    }

    @Test
    fun formConflict() = capture("form-conflict") {
        VehicleFormScreen(
            VehicleFormState(
                isNew = false, values = id3.toFormValues(), catalog = catalog,
                error = UiText(R.string.error_conflict), conflict = true,
            ),
            VehicleFormActions(),
        )
    }

    @Test
    fun sharing() = capture("sharing") {
        VehicleSharingScreen(
            SharingState(
                VehicleMembers(
                    VehicleRole.OWNER,
                    VehicleMember("u1", "Alex", role = VehicleRole.OWNER),
                    listOf(VehicleMember("u2", "Kim", role = VehicleRole.EDITOR)),
                    listOf(VehicleInvitation("i1", "robin@example.test", VehicleRole.VIEWER, "2027-01-08T10:00:00Z")),
                ),
                ownUserId = "u1",
                loading = false,
            ),
            SharingActions(),
        )
    }

    @Test
    fun invitations() = capture("invitations") {
        InvitationsScreen(
            InvitationsState(
                listOf(Invitation("i1", "v1", "Golf", "editor", "Kim", "2027-01-08T10:00:00Z")),
                loading = false,
            ),
            {}, {}, { _, _ -> }, {},
        )
    }

    /** The ViewModel clears the message when it was shown; that must not close the snackbar early. */
    @Test
    fun message() {
        var state by mutableStateOf(VehiclesState(listOf(golf), loading = false, message = UiText("Gespeichert")))
        rule.setContent {
            FuelstatTheme(dark) {
                VehiclesScreen(state, { null }, {}, {}, {}, {}, { _, _ -> }, { state = state.copy(message = null) })
            }
        }
        rule.onNodeWithText("Gespeichert").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Gespeichert").assertIsDisplayed()
    }

    @Composable
    private fun List(state: VehiclesState, sorting: Boolean = false) =
        VehiclesScreen(state, { null }, {}, {}, {}, {}, { _, _ -> }, {}, initiallySorting = sorting)

    private fun capture(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FuelstatTheme(dark, content)
            }
        }
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/vehicles-$name-$variant.png")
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
