package org.fuelstat.android.ui

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import org.fuelstat.android.R
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.core.api.FuelType

@get:StringRes
val FuelType.label: Int
    get() = when (this) {
        FuelType.DIESEL -> R.string.fuel_diesel
        FuelType.E5 -> R.string.fuel_e5
        FuelType.E10 -> R.string.fuel_e10
        FuelType.LPG -> R.string.fuel_lpg
        FuelType.CNG -> R.string.fuel_cng
        FuelType.ELECTRIC -> R.string.fuel_electric
        FuelType.HYBRID -> R.string.fuel_hybrid
        FuelType.PHEV -> R.string.fuel_phev
        FuelType.HYDROGEN -> R.string.fuel_hydrogen
        FuelType.OTHER -> R.string.fuel_other
    }

/** Energy colour of a vehicle for icons and placeholders (shared design 3.3), never behind text. */
val FuelType.energyColor: Color
    @Composable @ReadOnlyComposable
    get() = with(FuelstatTheme.colors) {
        when (this@energyColor) {
            FuelType.ELECTRIC -> energyElectric
            FuelType.DIESEL -> energyDiesel
            FuelType.LPG, FuelType.CNG -> energyGas
            FuelType.HYDROGEN -> energyHydrogen
            FuelType.E5, FuelType.E10, FuelType.HYBRID, FuelType.PHEV, FuelType.OTHER -> energyPetrol
        }
    }

/** Colour of an energy kind of the API (`petrol`, `diesel`, `lpg`, `cng`, `electricity`, `hydrogen`, `other`). */
@Composable
@ReadOnlyComposable
fun energyColor(energy: String?): Color = with(FuelstatTheme.colors) {
    when (energy) {
        "electricity" -> energyElectric
        "diesel" -> energyDiesel
        "lpg", "cng" -> energyGas
        "hydrogen" -> energyHydrogen
        "petrol", "other" -> energyPetrol
        else -> MaterialTheme.colorScheme.primary
    }
}
