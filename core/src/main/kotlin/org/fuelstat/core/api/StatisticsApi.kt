package org.fuelstat.core.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

public suspend fun FuelstatApi.vehicleStats(vehicleId: String): VehicleStats =
    get("vehicles/$vehicleId/stats", VehicleStats.serializer())

public suspend fun FuelstatApi.vehicleConsumption(vehicleId: String): VehicleConsumption =
    get("vehicles/$vehicleId/consumption", VehicleConsumption.serializer())

/** `GET /vehicles/:id/costs`; without [year] over the whole time. */
public suspend fun FuelstatApi.vehicleCosts(vehicleId: String, year: Int? = null): VehicleCosts =
    get("vehicles/$vehicleId/costs", VehicleCosts.serializer(), mapOf("year" to year))

public suspend fun FuelstatApi.totalCostOfOwnership(vehicleId: String): TotalCostOfOwnership =
    get("vehicles/$vehicleId/tco", TotalCostOfOwnership.serializer())

public suspend fun FuelstatApi.budget(vehicleId: String): BudgetStatus =
    get("vehicles/$vehicleId/budget", BudgetStatus.serializer())

/** `PUT /vehicles/:id/budget` replaces the whole budget; null and empty removes it. */
public suspend fun FuelstatApi.setBudget(
    vehicleId: String,
    monthlyTotal: Double?,
    byGroup: Map<String, Double> = emptyMap(),
): BudgetStatus = send(
    "PUT",
    "vehicles/$vehicleId/budget",
    buildJsonObject {
        put("monthlyTotal", monthlyTotal)
        putJsonObject("byGroup") { byGroup.forEach { (group, amount) -> put(group, amount) } }
    },
    BudgetStatus.serializer(),
)

public suspend fun FuelstatApi.reminders(vehicleId: String): List<Reminder> =
    get("vehicles/$vehicleId/reminders", ListSerializer(Reminder.serializer()))

public suspend fun FuelstatApi.serviceOverview(vehicleId: String): ServiceOverview =
    get("vehicles/$vehicleId/service", ServiceOverview.serializer())

public suspend fun FuelstatApi.partCatalog(vehicleId: String): PartCatalog =
    get("vehicles/$vehicleId/parts", PartCatalog.serializer())

/** Fails with `409 part_exists` if the name is taken. */
public suspend fun FuelstatApi.createPart(vehicleId: String, name: String): VehiclePart =
    send("POST", "vehicles/$vehicleId/parts", buildJsonObject { put("name", name) }, VehiclePart.serializer())

/** [partId] is [VehiclePart.id], not the key. */
public suspend fun FuelstatApi.renamePart(vehicleId: String, partId: String, name: String): VehiclePart =
    send("PATCH", "vehicles/$vehicleId/parts/$partId", buildJsonObject { put("name", name) }, VehiclePart.serializer())

/** Removes the part from all entries; the entries stay. */
public suspend fun FuelstatApi.deletePart(vehicleId: String, partId: String): Unit =
    sendUnit("DELETE", "vehicles/$vehicleId/parts/$partId")

@Serializable
private data class IntervalResponse(val interval: PartInterval? = null)

/** Sets the replacement interval of a part ([partKey]); both null removes it. Answers with the stored interval. */
public suspend fun FuelstatApi.setPartInterval(vehicleId: String, partKey: String, months: Int?, km: Int?): PartInterval? =
    send(
        "PUT",
        "vehicles/$vehicleId/part-intervals/$partKey",
        buildJsonObject {
            put("intervalMonths", months)
            put("intervalKm", km)
        },
        IntervalResponse.serializer(),
    ).interval
