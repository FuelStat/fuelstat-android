package org.fuelstat.android.ui.stats

import kotlinx.serialization.json.Json
import org.fuelstat.android.ui.LoadState
import org.fuelstat.core.api.BudgetStatus
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.TotalCostOfOwnership
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleConsumption
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.VehicleStats

/** Answers of a local backend with demo data (`petrol`, `electric`, `phev`). */
internal object Fixtures {
    private val json = Json { ignoreUnknownKeys = true }

    private fun text(name: String) = checkNotNull(javaClass.getResource("/stats/$name.json")) { name }.readText()

    fun consumption(name: String) = json.decodeFromString(VehicleConsumption.serializer(), text("$name-consumption"))
    fun stats(name: String) = json.decodeFromString(VehicleStats.serializer(), text("$name-stats"))
    fun costs(name: String) = json.decodeFromString(VehicleCosts.serializer(), text("$name-costs"))
    fun tco(name: String) = json.decodeFromString(TotalCostOfOwnership.serializer(), text("$name-tco"))
    fun budget(name: String) = json.decodeFromString(BudgetStatus.serializer(), text("$name-budget"))
    fun catalog() = json.decodeFromString(CategoryCatalog.serializer(), text("categories"))

    fun state(name: String, part: StatsPart): StatsState {
        val vehicle = Vehicle("1", "Golf", fuelType = mapOf("electric" to FuelType.ELECTRIC, "phev" to FuelType.PHEV)[name] ?: FuelType.E5)
        return StatsState(
            vehicles = LoadState(listOf(vehicle), loading = false),
            vehicle = vehicle,
            part = part,
            data = StatsData(
                consumption = LoadState(consumption(name), loading = false),
                stats = LoadState(stats(name), loading = false),
                costs = LoadState(costs(name), loading = false),
                tco = LoadState(tco(name), loading = false),
                budget = LoadState(budget(name), loading = false),
                catalog = LoadState(catalog(), loading = false),
            ),
        )
    }
}
