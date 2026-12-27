package org.fuelstat.android.ui.vehicles

import org.fuelstat.android.design.parseGermanNumber
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehiclePatch
import org.fuelstat.core.formatInput

/** Sections of the vehicle form; [fields] tells where an `invalid_<field>` error of the API belongs. */
enum class FormSection(val fields: Set<String>) {
    BASICS(setOf("name", "licensePlate")),
    ENGINE(setOf("fuelType", "fuels", "defaultFuel", "tankCapacity", "batteryCapacity", "electricityCo2Factor")),
    MODEL(setOf("brand", "model", "year", "firstRegistration", "vin")),
    PURCHASE(setOf("purchaseDate", "purchasePrice", "odometerKm", "residualValue")),
    INTERVALS(setOf("serviceIntervalMonths", "serviceIntervalKm", "oilIntervalMonths", "oilIntervalKm")),
    INSURANCE(setOf("insuranceCompany", "insurancePremium", "insuranceDueMonth", "taxAmount", "taxDueMonth")),
    TYRES(setOf("tireSizeSummer", "tireSizeWinter")),
    ;

    companion object {
        fun of(field: String): FormSection? = entries.firstOrNull { field in it.fields }
    }
}

/**
 * Typed text per API field. Text instead of numbers, so that an untouched value is recognised as unchanged and is
 * never sent back rounded. A missing key and an empty text both mean "no value".
 */
typealias FormValues = Map<String, String>

private fun Int?.text() = this?.toString().orEmpty()
private fun Double?.text() = formatInput(this)

fun Vehicle.toFormValues(): FormValues = mapOf(
    "name" to name,
    "fuelType" to fuelType.apiValue,
    "fuels" to fuels.joinToString(","),
    "defaultFuel" to defaultFuel.orEmpty(),
    "brand" to brand.orEmpty(),
    "model" to model.orEmpty(),
    "year" to year.text(),
    "licensePlate" to licensePlate.orEmpty(),
    "vin" to vin.orEmpty(),
    "firstRegistration" to firstRegistrationDate.orEmpty(),
    "odometerKm" to odometerKm.text(),
    "tankCapacity" to tankCapacity.text(),
    "batteryCapacity" to batteryCapacity.text(),
    "electricityCo2Factor" to electricityCo2Factor.text(),
    "purchaseDate" to purchaseDate?.take(10).orEmpty(),
    "purchasePrice" to purchasePrice.text(),
    "residualValue" to residualValue.text(),
    "serviceIntervalMonths" to serviceIntervalMonths.text(),
    "serviceIntervalKm" to serviceIntervalKm.text(),
    "oilIntervalMonths" to oilIntervalMonths.text(),
    "oilIntervalKm" to oilIntervalKm.text(),
    "insuranceCompany" to insuranceCompany.orEmpty(),
    "insurancePremium" to insurancePremium.text(),
    "insuranceDueMonth" to insuranceDueMonth.text(),
    "taxAmount" to taxAmount.text(),
    "taxDueMonth" to taxDueMonth.text(),
    "tireSizeSummer" to tireSizeSummer.orEmpty(),
    "tireSizeWinter" to tireSizeWinter.orEmpty(),
)

fun FormValues.fuelType(): FuelType = FuelType.fromApi(this["fuelType"].orEmpty())
fun FormValues.fuelKeys(): List<String> = this["fuels"].orEmpty().split(',').filter { it.isNotEmpty() }

/** Fields whose text differs from [original]. */
fun FormValues.changedFrom(original: FormValues): FormValues =
    filter { (key, value) -> value.trim() != original[key].orEmpty().trim() }

/** Request with exactly the fields in this map; an empty text clears the value. */
fun FormValues.toPatch(): VehiclePatch = VehiclePatch().also { patch ->
    forEach { (key, raw) ->
        val text = raw.trim().takeIf { it.isNotEmpty() }
        val number = text?.let(::parseGermanNumber)
        // Too large numbers saturate, so the API can reject them instead of the app clearing the value.
        val whole = number?.toInt()
        when (key) {
            // The API has no "empty" for these four.
            "name" -> patch.name = text.orEmpty()
            "fuelType" -> patch.fuelType = fuelType()
            "fuels" -> if (text != null) patch.fuels = fuelKeys()
            "defaultFuel" -> if (text != null) patch.defaultFuel = text
            "brand" -> patch.brand = text
            "model" -> patch.model = text
            "year" -> patch.year = whole
            "licensePlate" -> patch.licensePlate = text
            "vin" -> patch.vin = text
            "firstRegistration" -> patch.firstRegistration = text
            "odometerKm" -> patch.odometerKm = number
            "tankCapacity" -> patch.tankCapacity = number
            "batteryCapacity" -> patch.batteryCapacity = number
            "electricityCo2Factor" -> patch.electricityCo2Factor = number
            "purchaseDate" -> patch.purchaseDate = text
            "purchasePrice" -> patch.purchasePrice = number
            "residualValue" -> patch.residualValue = number
            "serviceIntervalMonths" -> patch.serviceIntervalMonths = whole
            "serviceIntervalKm" -> patch.serviceIntervalKm = whole
            "oilIntervalMonths" -> patch.oilIntervalMonths = whole
            "oilIntervalKm" -> patch.oilIntervalKm = whole
            "insuranceCompany" -> patch.insuranceCompany = text
            "insurancePremium" -> patch.insurancePremium = number
            "insuranceDueMonth" -> patch.insuranceDueMonth = whole
            "taxAmount" -> patch.taxAmount = number
            "taxDueMonth" -> patch.taxDueMonth = whole
            "tireSizeSummer" -> patch.tireSizeSummer = text
            "tireSizeWinter" -> patch.tireSizeWinter = text
        }
    }
}
