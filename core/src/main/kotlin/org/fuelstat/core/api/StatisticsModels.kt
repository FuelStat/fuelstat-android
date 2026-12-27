package org.fuelstat.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Key figure the API suggests to show first: consumption, or costs per 100 km for vehicles with two energies. */
@Serializable
public data class PrimaryMetric(
    /** `consumption` or `costPer100km`. */
    val metric: String,
    /** `l`, `kwh`, `kg` or `eur_per_100km`. */
    val unit: String? = null,
    val value: LenientDouble = null,
)

/** Answer of `GET /vehicles/:id/stats`. */
@Serializable
public data class VehicleStats(
    val currentOdo: LenientInt = null,
    val missingOdometer: Int = 0,
    val distance: Distance? = null,
    val avgPricePerLiter: LenientDouble = null,
    val avgConsumption: LenientDouble = null,
    val trend: ConsumptionTrend? = null,
    val units: Map<String, EnergyStats> = emptyMap(),
    val energies: Map<String, EnergyStats> = emptyMap(),
    val primary: PrimaryMetric? = null,
)

/** Distance driven; [since] is `purchase` or `first_entry`. */
@Serializable
public data class Distance(val km: LenientInt = null, val since: String? = null)

@Serializable
public data class ConsumptionTrend(
    val current: LenientDouble = null,
    val avgPrev: LenientDouble = null,
    val diff: LenientDouble = null,
)

@Serializable
public data class EnergyStats(
    val unit: String? = null,
    val energy: String? = null,
    val avgPrice: LenientDouble = null,
    val avgConsumption: LenientDouble = null,
    val avgMethod: String? = null,
    val trend: ConsumptionTrend? = null,
    /** Hardly used next to another energy: no meaningful consumption. */
    val minor: Boolean = false,
)

/** Answer of `GET /vehicles/:id/consumption`. */
@Serializable
public data class VehicleConsumption(
    val fuelType: FuelType = FuelType.OTHER,
    val fuels: List<String> = emptyList(),
    val defaultFuel: String? = null,
    val units: List<String> = emptyList(),
    val byUnit: Map<String, EnergyConsumption> = emptyMap(),
    /** Keys of [byEnergy] in display order. */
    val energies: List<String> = emptyList(),
    val byEnergy: Map<String, EnergyConsumption> = emptyMap(),
    val byFuel: Map<String, FuelUsage> = emptyMap(),
    val energyCost: LenientDouble = null,
    val costPer100km: LenientDouble = null,
    val costPer100kmPeriods: CostPer100kmPeriods? = null,
    /** Only for vehicles that charge. */
    val chargeTypes: ChargeTypes? = null,
    val primary: PrimaryMetric? = null,
    /** Percent of electricity (plug-in hybrid). */
    val electricShare: LenientDouble = null,
    val co2: Co2? = null,
)

@Serializable
public data class EnergyConsumption(
    val energy: String? = null,
    val name: String? = null,
    val unit: String,
    val avg: LenientDouble = null,
    /** `segments` (between full fill-ups) or an estimate from sums. */
    val avgMethod: String? = null,
    val min: LenientDouble = null,
    val max: LenientDouble = null,
    val kmConsumed: LenientDouble = null,
    val amountConsumed: LenientDouble = null,
    val amountBought: LenientDouble = null,
    val cost: LenientDouble = null,
    val avgPrice: LenientDouble = null,
    val fillCount: Int = 0,
    val costShare: LenientDouble = null,
    val minor: Boolean = false,
    val co2: Co2? = null,
    val segments: List<ConsumptionSegment> = emptyList(),
    val months: List<ConsumptionMonth> = emptyList(),
    val years: List<ConsumptionYear> = emptyList(),
)

@Serializable
public data class ConsumptionSegment(
    val fullId: String? = null,
    val date: String,
    val month: String? = null,
    val km: LenientDouble = null,
    val amount: LenientDouble = null,
    val consumption: LenientDouble = null,
    val method: String? = null,
)

@Serializable
public data class ConsumptionMonth(
    val month: String,
    val km: LenientDouble = null,
    val amount: LenientDouble = null,
    val consumption: LenientDouble = null,
)

@Serializable
public data class ConsumptionYear(
    val year: Int,
    val fillCount: Int = 0,
    val amountBought: LenientDouble = null,
    val cost: LenientDouble = null,
    val amountConsumed: LenientDouble = null,
    val kmConsumed: LenientDouble = null,
    val consumption: LenientDouble = null,
    val co2Kg: LenientDouble = null,
)

/** Purchases of one fuel grade. */
@Serializable
public data class FuelUsage(
    val fuel: String,
    val name: String? = null,
    val energy: String? = null,
    val unit: String? = null,
    val premium: Boolean = false,
    val fillCount: Int = 0,
    val amount: LenientDouble = null,
    val cost: LenientDouble = null,
    val avgPrice: LenientDouble = null,
    val shareOfEnergy: LenientDouble = null,
    /** Only for premium grades: difference to the other grades of the same energy. */
    val markup: FuelMarkup? = null,
)

@Serializable
public data class FuelMarkup(val perUnit: LenientDouble = null, val percent: LenientDouble = null)

@Serializable
public data class CostPer100kmPeriods(
    val months: List<CostPer100kmPeriod> = emptyList(),
    val years: List<CostPer100kmPeriod> = emptyList(),
    val best: CostPer100kmPeriod? = null,
    val worst: CostPer100kmPeriod? = null,
    /** Periods with less distance have no value. */
    val minPeriodKm: LenientInt = null,
)

@Serializable
public data class CostPer100kmPeriod(
    val period: String,
    val cost: LenientDouble = null,
    val distanceKm: LenientDouble = null,
    val costPer100km: LenientDouble = null,
)

@Serializable
public data class ChargeTypes(
    val total: ChargeTotal? = null,
    val types: List<ChargeTypeUsage> = emptyList(),
    /** Percent of the energy with a known type. */
    val typedShare: LenientDouble = null,
    val homeShare: LenientDouble = null,
)

@Serializable
public data class ChargeTotal(val count: Int = 0, val amount: LenientDouble = null, val cost: LenientDouble = null)

@Serializable
public data class ChargeTypeUsage(
    /** Null: charges without a type. */
    val type: ChargeType? = null,
    val count: Int = 0,
    val amount: LenientDouble = null,
    val cost: LenientDouble = null,
    val avgPrice: LenientDouble = null,
    val share: LenientDouble = null,
    val avgPowerKw: LenientDouble = null,
)

@Serializable
public data class Co2(
    val totalKg: LenientDouble = null,
    val gPerKm: LenientDouble = null,
    val factor: LenientDouble = null,
    /** `default` or `vehicle` (own value for electricity). */
    val source: String? = null,
)

/** Answer of `GET /vehicles/:id/costs`. */
@Serializable
public data class VehicleCosts(
    val year: Int? = null,
    val currency: String = "EUR",
    val total: CostSum = CostSum(),
    val distanceKm: LenientDouble = null,
    val costPerKm: CostPerKm? = null,
    val perMonth: LenientDouble = null,
    val monthCount: Int = 0,
    val currentMonth: CostSum? = null,
    val previousMonth: CostSum? = null,
    val categories: List<CostShare> = emptyList(),
    val groups: List<CostShare> = emptyList(),
    val maintenancePer10000Km: LenientDouble = null,
    val largestExpenses: List<LargestExpense> = emptyList(),
    val byYear: List<YearCosts> = emptyList(),
    val energies: List<EnergyCost> = emptyList(),
    val years: List<Int> = emptyList(),
    val months: List<MonthCosts> = emptyList(),
)

@Serializable
public data class CostSum(
    val month: String? = null,
    val energy: LenientDouble = null,
    val expenses: LenientDouble = null,
    val total: LenientDouble = null,
)

/** Null while the distance is unknown. */
@Serializable
public data class CostPerKm(val energy: LenientDouble = null, val total: LenientDouble = null)

/**
 * Sum of a category or cost group. Fill-ups are split by unit (`Tankfuellung:l`, `Tankfuellung:kwh`);
 * the total costs also know the key `wertverlust`.
 */
@Serializable
public data class CostShare(
    val key: String,
    val total: LenientDouble = null,
    val count: Int = 0,
    val share: LenientDouble = null,
)

@Serializable
public data class LargestExpense(
    val id: String,
    val at: String,
    val category: String,
    val cost: LenientDouble = null,
    val vendor: String? = null,
    val description: String? = null,
)

@Serializable
public data class YearCosts(
    val year: Int,
    val total: LenientDouble = null,
    val count: Int = 0,
    val byGroup: Map<String, LenientDouble> = emptyMap(),
)

@Serializable
public data class EnergyCost(
    val energy: String,
    val name: String? = null,
    val total: LenientDouble = null,
    val count: Int = 0,
    val share: LenientDouble = null,
)

@Serializable
public data class MonthCosts(
    val month: String,
    val energy: LenientDouble = null,
    val expenses: LenientDouble = null,
    val total: LenientDouble = null,
    val count: Int = 0,
    val counts: Map<String, Int> = emptyMap(),
    val byType: Map<String, LenientDouble> = emptyMap(),
    val byCategory: Map<String, LenientDouble> = emptyMap(),
    val byGroup: Map<String, LenientDouble> = emptyMap(),
)

/** Answer of `GET /vehicles/:id/tco`: running costs plus loss of value. */
@Serializable
public data class TotalCostOfOwnership(
    val currency: String = "EUR",
    val status: VehicleStatus = VehicleStatus.ACTIVE,
    val from: String? = null,
    val to: String? = null,
    val ownershipDays: LenientInt = null,
    val ownershipMonths: LenientDouble = null,
    val distanceKm: LenientDouble = null,
    val purchase: DatedPrice? = null,
    val sale: DatedPrice? = null,
    val residualValue: LenientDouble = null,
    /** `sale`, `residual` or null. */
    val valueBasis: String? = null,
    val valueLoss: LenientDouble = null,
    val valueLossPerYear: LenientDouble = null,
    val running: RunningCosts = RunningCosts(),
    val total: LenientDouble = null,
    /** False while the loss of value is missing. */
    val complete: Boolean = false,
    val perMonth: LenientDouble = null,
    val perKm: LenientDouble = null,
    val shares: List<CostShare> = emptyList(),
    val categories: List<CostShare> = emptyList(),
)

@Serializable
public data class DatedPrice(val date: String? = null, val price: LenientDouble = null, val odometerKm: LenientInt = null)

@Serializable
public data class RunningCosts(
    val total: LenientDouble = null,
    val energy: LenientDouble = null,
    val expenses: LenientDouble = null,
    val groups: List<CostShare> = emptyList(),
    val categories: List<CostShare> = emptyList(),
)

/** Answer of `GET /vehicles/:id/budget`. */
@Serializable
public data class BudgetStatus(
    /** Null: no budget set. */
    val budget: Budget? = null,
    val month: BudgetPeriod,
    val year: BudgetPeriod,
    val forecast: CostForecast,
)

/** Amounts per month; [byGroup] by key of the category group. */
@Serializable
public data class Budget(
    val monthlyTotal: LenientDouble = null,
    val byGroup: Map<String, LenientDouble> = emptyMap(),
    val updatedAt: String? = null,
)

@Serializable
public data class BudgetPeriod(
    /** `YYYY-MM` or the year. */
    @Serializable(with = LenientStringSerializer::class) val period: String,
    val actual: LenientDouble = null,
    val budget: LenientDouble = null,
    val percent: LenientInt = null,
    /** `ok`, `near` (from 80 %), `over`; null without a budget. */
    val status: String? = null,
    val byGroup: List<BudgetGroup> = emptyList(),
)

@Serializable
public data class BudgetGroup(
    val key: String,
    val name: String? = null,
    val actual: LenientDouble = null,
    val budget: LenientDouble = null,
    val percent: LenientInt = null,
    val status: String? = null,
)

/** Forecast until 31 December: [total] = [actual] + [expected]. */
@Serializable
public data class CostForecast(
    val total: LenientDouble = null,
    val actual: LenientDouble = null,
    val expected: LenientDouble = null,
    val byGroup: List<ForecastGroup> = emptyList(),
    val items: List<ForecastItem> = emptyList(),
    /** Null without a yearly budget. */
    val exceedsBudget: Boolean? = null,
    val overBy: LenientDouble = null,
)

@Serializable
public data class ForecastGroup(val key: String, val name: String? = null, val total: LenientDouble = null)

@Serializable
public data class ForecastItem(
    val group: String,
    val label: String,
    /** Null: a due date without a known amount, not part of the sum. */
    val amount: LenientDouble = null,
    @SerialName("due_date") val dueDate: String? = null,
    /** `previous_year`, `average`, `due`, `overdue` or `average_12_months`. */
    val basis: String? = null,
)

/** Row of `GET /vehicles/:id/reminders`. */
@Serializable
public data class Reminder(
    val title: String,
    /** Category key, or `part:<key>` for parts. */
    val category: String,
    /** `due` or `info` (only the last entry, nothing due). */
    val kind: String = "due",
    val last: String? = null,
    @SerialName("last_odometer_km") val lastOdometerKm: LenientInt = null,
    @SerialName("last_description") val lastDescription: String? = null,
    @SerialName("due_date") val dueDate: String? = null,
    @SerialName("due_km") val dueKm: LenientInt = null,
    val status: DueStatus = DueStatus.UNKNOWN,
    val days: LenientInt = null,
    val source: String? = null,
    /** `deadline`, `part`, `estimate` or `info`; the list is already in this order. */
    val group: String? = null,
    @SerialName("part_key") val partKey: String? = null,
    val icon: String? = null,
)

@Serializable(with = DueStatusSerializer::class)
public enum class DueStatus(public val apiValue: String) {
    OK("ok"),
    SOON("bald"),
    OVERDUE("ueberfaellig"),
    UNKNOWN("unbekannt"),
}

internal object DueStatusSerializer :
    ApiEnumSerializer<DueStatus>("DueStatus", DueStatus.entries, DueStatus.UNKNOWN, DueStatus::apiValue)

/** Answer of `GET /vehicles/:id/service`: history per part, most urgent first. */
@Serializable
public data class ServiceOverview(
    @SerialName("current_odometer_km") val currentOdometerKm: LenientInt = null,
    @SerialName("history_limit") val historyLimit: Int = 20,
    val parts: List<ServicePart> = emptyList(),
)

@Serializable
public data class ServicePart(
    val key: String,
    val name: String,
    val icon: String? = null,
    val group: String? = null,
    val builtin: Boolean = true,
    val interval: PartInterval? = null,
    val changes: Int = 0,
    val last: PartChange? = null,
    val lifetime: PartLifetime? = null,
    val next: NextChange? = null,
    @SerialName("total_cost") val totalCost: LenientDouble = null,
    val history: List<PartChange> = emptyList(),
)

@Serializable
public data class PartInterval(val months: LenientInt = null, val km: LenientInt = null)

@Serializable
public data class PartChange(
    @SerialName("entry_id") val entryId: String,
    val category: String? = null,
    val date: String? = null,
    @SerialName("odometer_km") val odometerKm: LenientInt = null,
    /** Null: the entry has several parts and no share. */
    val cost: LenientDouble = null,
    val vendor: String? = null,
    val description: String? = null,
)

@Serializable
public data class PartLifetime(
    val avgKm: LenientInt = null,
    val avgMonths: LenientDouble = null,
    val lastKm: LenientInt = null,
    val lastMonths: LenientDouble = null,
)

@Serializable
public data class NextChange(
    @SerialName("due_date") val dueDate: String? = null,
    @SerialName("due_km") val dueKm: LenientInt = null,
    val days: LenientInt = null,
    val status: DueStatus = DueStatus.UNKNOWN,
    /** `interval` or `lifetime` (only an estimate). */
    val source: String? = null,
)

/** Answer of `GET /vehicles/:id/parts`: parts to choose from. */
@Serializable
public data class PartCatalog(
    val groups: List<PartGroup> = emptyList(),
    val parts: List<VehiclePart> = emptyList(),
    val custom: CustomPartRules = CustomPartRules(),
)

@Serializable
public data class PartGroup(val key: String, val name: String)

@Serializable
public data class CustomPartRules(val max: Int = 30)

@Serializable
public data class VehiclePart(
    val key: String,
    val name: String,
    val icon: String? = null,
    val group: String? = null,
    val builtin: Boolean = true,
    /** Only for own parts. */
    val id: String? = null,
)
