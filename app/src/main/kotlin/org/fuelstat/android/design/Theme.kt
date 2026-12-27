package org.fuelstat.android.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Spacing in multiples of 4 dp (docs/design.md). */
object Spacing {
    val xxs = 4.dp
    val xs = 8.dp
    val s = 12.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp

    /** Screen margin, gap between cards and padding inside cards. */
    val screen = m
}

private val FuelstatShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

private val Default = Typography()

// Type roles of the shared document, section 4: titles bold, headings with a line height of 1.2.
private val FuelstatTypography = Typography(
    headlineLarge = Default.headlineLarge.copy(fontWeight = FontWeight.Bold),
    headlineMedium = Default.headlineMedium.copy(fontWeight = FontWeight.Bold, lineHeight = 34.sp),
    headlineSmall = Default.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = Default.titleLarge.copy(fontWeight = FontWeight.Bold, lineHeight = 27.sp),
    titleMedium = Default.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = Default.labelSmall.copy(fontWeight = FontWeight.SemiBold),
)

/** Same style with digits of equal width, for figures, amounts and tables. */
val TextStyle.tabular: TextStyle
    get() = copy(fontFeatureSettings = "tnum")

/**
 * App theme: brand colour scheme in light and dark, Material type scale (sp, follows the system font size).
 * Dynamic colour is off on purpose so the brand stays recognisable (docs/design.md).
 */
@Composable
fun FuelstatTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFuelstatColors provides if (darkTheme) DarkFuelstatColors else LightFuelstatColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            shapes = FuelstatShapes,
            typography = FuelstatTypography,
            content = content,
        )
    }
}

/** Access to the colours that [MaterialTheme] has no role for. */
object FuelstatTheme {
    val colors: FuelstatColors
        @Composable @ReadOnlyComposable
        get() = LocalFuelstatColors.current
}
