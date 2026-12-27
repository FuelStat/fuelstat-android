package org.fuelstat.android.design

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Values from the shared token table (FuelStat/fuelstat docs/design.md, section 3). Never change them here first.
// Screens use MaterialTheme.colorScheme or FuelstatTheme.colors, never these values directly.

private val LightCard = Color.White
private val LightCardTint = Color(0xFFE2F1F2)
private val LightBackground = Color(0xFFF2F6F8)
private val LightText = Color(0xFF14202E)
private val LightTextSecondary = Color(0xFF4A5868)
private val LightSeparator = Color(0xFFD5DEE6)
private val LightBrand = Color(0xFF0A717A)
private val Navy = Color(0xFF0A1C33)
private val LightOverdue = Color(0xFFB93A0C)

private val DarkCard = Color(0xFF1A2230)
private val DarkCardTint = Color(0xFF22303A)
private val DarkBackground = Color(0xFF0E1624)
private val DarkText = Color(0xFFE6EDF5)
private val DarkTextSecondary = Color(0xFFA3B1C2)
private val DarkSeparator = Color(0xFF2E3B48)
private val DarkBrand = Color(0xFF5ED3CF)
private val NavyLight = Color(0xFFDCE8F5)
private val DarkOverdue = Color(0xFFFF8A5B)

/** Scrim over photos and the text on it are the same in both modes (section 5.4). */
internal val PhotoScrim = Navy
internal val OnPhotoScrim = Color.White

/**
 * Material looks up the text colour of a surface by its colour value. An error container with exactly the card colour
 * would turn the text of every sheet and dialog into the error colour, so it differs by an invisible step.
 */
private val LightErrorContainer = LightCard.copy(blue = LightCard.blue - 1 / 255f)
private val DarkErrorContainer = DarkCard.copy(blue = DarkCard.blue + 1 / 255f)

internal val LightColors = lightColorScheme(
    primary = LightBrand,
    onPrimary = Color.White,
    primaryContainer = LightCardTint,
    onPrimaryContainer = Navy,
    inversePrimary = DarkBrand,
    secondary = LightBrand,
    onSecondary = Color.White,
    secondaryContainer = LightCardTint,
    onSecondaryContainer = Navy,
    tertiary = LightBrand,
    onTertiary = Color.White,
    tertiaryContainer = LightCardTint,
    onTertiaryContainer = Navy,
    background = LightBackground,
    onBackground = LightText,
    surface = LightBackground,
    onSurface = LightText,
    surfaceVariant = LightCardTint,
    onSurfaceVariant = LightTextSecondary,
    surfaceTint = LightBrand,
    inverseSurface = Navy,
    inverseOnSurface = NavyLight,
    outline = LightTextSecondary,
    outlineVariant = LightSeparator,
    surfaceBright = LightCard,
    surfaceDim = LightCardTint,
    surfaceContainerLowest = LightCard,
    surfaceContainerLow = LightCard,
    surfaceContainer = LightCard,
    surfaceContainerHigh = LightCard,
    surfaceContainerHighest = LightCardTint,
    error = LightOverdue,
    onError = Color.White,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOverdue,
)

internal val DarkColors = darkColorScheme(
    primary = DarkBrand,
    onPrimary = Navy,
    primaryContainer = DarkCardTint,
    onPrimaryContainer = NavyLight,
    inversePrimary = LightBrand,
    secondary = DarkBrand,
    onSecondary = Navy,
    secondaryContainer = DarkCardTint,
    onSecondaryContainer = NavyLight,
    tertiary = DarkBrand,
    onTertiary = Navy,
    tertiaryContainer = DarkCardTint,
    onTertiaryContainer = NavyLight,
    background = DarkBackground,
    onBackground = DarkText,
    surface = DarkBackground,
    onSurface = DarkText,
    surfaceVariant = DarkCardTint,
    onSurfaceVariant = DarkTextSecondary,
    surfaceTint = DarkBrand,
    inverseSurface = NavyLight,
    inverseOnSurface = Navy,
    outline = DarkTextSecondary,
    outlineVariant = DarkSeparator,
    surfaceBright = DarkCardTint,
    surfaceDim = DarkBackground,
    surfaceContainerLowest = DarkCard,
    surfaceContainerLow = DarkCard,
    surfaceContainer = DarkCard,
    surfaceContainerHigh = DarkCard,
    surfaceContainerHighest = DarkCardTint,
    error = DarkOverdue,
    onError = Navy,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOverdue,
)

/** Colours that Material has no slot for: due status, energy types, purposes and trips. */
@Immutable
data class FuelstatColors(
    val brandDeep: Color,
    val statusOk: Color,
    val statusSoon: Color,
    val statusOverdue: Color,
    val energyElectric: Color,
    val energyPetrol: Color,
    val energyDiesel: Color,
    val energyGas: Color,
    val energyHydrogen: Color,
    val purposeExpense: Color,
    val purposeOdometer: Color,
    val tripPrivate: Color,
    val tripBusiness: Color,
    val tripCommute: Color,
)

internal val LightFuelstatColors = FuelstatColors(
    brandDeep = Navy,
    statusOk = Color(0xFF18723A),
    statusSoon = Color(0xFF8A5A00),
    statusOverdue = LightOverdue,
    energyElectric = Color(0xFF0F883B),
    energyPetrol = Color(0xFF8A6D00),
    energyDiesel = Color(0xFFC0501A),
    energyGas = Color(0xFF2563EB),
    energyHydrogen = Color(0xFF0E7490),
    purposeExpense = Color(0xFF6D4FC2),
    purposeOdometer = Color(0xFF5B6675),
    tripPrivate = Color(0xFF5B6675),
    tripBusiness = LightBrand,
    tripCommute = Color(0xFF0E7490),
)

internal val DarkFuelstatColors = FuelstatColors(
    brandDeep = NavyLight,
    statusOk = Color(0xFF4ADE80),
    statusSoon = Color(0xFFF5C542),
    statusOverdue = DarkOverdue,
    energyElectric = Color(0xFF3DD17A),
    energyPetrol = Color(0xFFF2C230),
    energyDiesel = Color(0xFFFF9A52),
    energyGas = Color(0xFF6CA8FF),
    energyHydrogen = Color(0xFF3FD6EE),
    purposeExpense = Color(0xFFB9A3FF),
    purposeOdometer = DarkTextSecondary,
    tripPrivate = DarkTextSecondary,
    tripBusiness = DarkBrand,
    tripCommute = Color(0xFF3FD6EE),
)

internal val LocalFuelstatColors = staticCompositionLocalOf { LightFuelstatColors }

/** Energy colour for an API energy key (`petrol`, `electricity` …) or a German fuel type (`Diesel`, `PHEV` …). */
@Composable
fun energyColor(energyOrFuelType: String?): Color {
    val colors = FuelstatTheme.colors
    return when (energyOrFuelType?.trim()?.lowercase()) {
        "electricity", "electric", "elektro", "strom" -> colors.energyElectric
        "diesel" -> colors.energyDiesel
        "lpg", "cng", "gas", "autogas", "erdgas" -> colors.energyGas
        "hydrogen", "wasserstoff" -> colors.energyHydrogen
        else -> colors.energyPetrol
    }
}

/** Parses `#RGB`, `#RRGGBB` or `#AARRGGBB` colours sent by the API; null when missing or invalid. */
fun parseColor(hex: String?): Color? {
    val digits = hex?.trim()?.removePrefix("#") ?: return null
    if (digits.any { it.digitToIntOrNull(16) == null }) return null
    val argb = when (digits.length) {
        3 -> "FF" + digits.map { "$it$it" }.joinToString("")
        6 -> "FF$digits"
        8 -> digits
        else -> return null
    }
    return Color(argb.toLong(16))
}
