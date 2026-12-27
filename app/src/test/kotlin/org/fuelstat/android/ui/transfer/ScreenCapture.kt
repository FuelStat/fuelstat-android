package org.fuelstat.android.ui.transfer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.fuelstat.android.design.FuelstatTheme

/** Light, dark and doubled font size for screenshot tests of the service, trips and transfer areas. */
internal val screenVariants = listOf(
    arrayOf<Any>("light", false, 1f),
    arrayOf<Any>("dark", true, 1f),
    arrayOf<Any>("font200", false, 2f),
)

internal fun ComposeContentTestRule.captureScreen(
    name: String,
    variant: String,
    dark: Boolean,
    fontScale: Float,
    before: ComposeContentTestRule.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            FuelstatTheme(dark) { Surface(color = MaterialTheme.colorScheme.background, content = content) }
        }
    }
    before()
    onRoot().captureRoboImage("build/outputs/roborazzi/$name-$variant.png")
}
