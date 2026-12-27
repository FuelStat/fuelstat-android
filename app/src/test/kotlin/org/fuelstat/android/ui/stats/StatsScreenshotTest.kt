package org.fuelstat.android.ui.stats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** Renders the statistics in light, dark and with a large font to build/outputs/roborazzi. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h4600dp-xhdpi")
class StatsScreenshotTest(private val variant: String, private val dark: Boolean, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun consumptionPhev() = capture("consumption-phev") { StatsContent(Fixtures.state("phev", StatsPart.CONSUMPTION), StatsActions()) }

    @Test
    fun consumptionElectric() =
        capture("consumption-electric") { StatsContent(Fixtures.state("electric", StatsPart.CONSUMPTION), StatsActions()) }

    @Test
    fun costs() = capture("costs") { StatsContent(Fixtures.state("petrol", StatsPart.COSTS), StatsActions()) }

    @Test
    @Config(qualifiers = "de-w400dp-h1400dp-xhdpi")
    fun states() = capture("states") {
        val state = Fixtures.state("phev", StatsPart.COSTS)
        val tco = Fixtures.tco("phev").copy(valueLoss = null, valueBasis = null, complete = false)
        StatsContent(
            state.copy(
                year = 2024,
                data = state.data.copy(
                    tco = LoadState(tco, loading = false),
                    budget = LoadState(loading = false, error = UiText(R.string.error_network)),
                    yearCosts = LoadState(),
                ),
            ),
            StatsActions(),
        )
    }

    @Test
    @Config(qualifiers = "de-w400dp-h1000dp-xhdpi")
    fun budgetForm() = capture("budget-form") {
        BudgetFormContent(
            groups = listOf("fix" to "Fixkosten", "wartung" to "Werkstatt & Wartung"),
            total = "220", onTotal = {}, amounts = mapOf("fix" to "80"), onAmount = { _, _ -> },
            hasBudget = true, form = BudgetFormState(error = UiText(R.string.error_plan_required)), onSave = {}, onClose = {},
        )
    }

    private fun capture(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FuelstatTheme(dark) { Box(Modifier.fillMaxSize().testTag("page")) { content() } }
            }
        }
        rule.onNodeWithTag("page").captureRoboImage("build/outputs/roborazzi/stats-$name-$variant.png")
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
