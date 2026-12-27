package org.fuelstat.core.api

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val MAX_PAGE_SIZE = 100

/** `GET /vehicles`: own vehicles first, then shared ones. */
public suspend fun FuelstatApi.vehicles(
    page: Int = 1,
    perPage: Int = 25,
    status: VehicleFilter = VehicleFilter.ALL,
): Page<Vehicle> = get(
    "vehicles",
    Page.serializer(Vehicle.serializer()),
    mapOf("page" to page, "per_page" to perPage, "status" to status.apiValue),
)

/** All vehicles, page by page. */
public suspend fun FuelstatApi.allVehicles(status: VehicleFilter = VehicleFilter.ALL): List<Vehicle> =
    allPages { vehicles(it, MAX_PAGE_SIZE, status) }

/** Loads every page; [load] gets the page number. An entry added meanwhile may shift pages, so duplicates are dropped. */
internal suspend fun <T> allPages(load: suspend (Int) -> Page<T>): List<T> {
    val all = mutableListOf<T>()
    var number = 1
    while (true) {
        val page = load(number++)
        all += page.data
        if (!page.pagination.hasMore || page.data.isEmpty()) return all.distinct()
    }
}

public suspend fun FuelstatApi.vehicle(id: String): Vehicle = get("vehicles/$id", Vehicle.serializer())

/** `POST /vehicles`; `name` and `fuelType` are required. [id] is a UUID chosen by the app, a repeat creates nothing twice. */
public suspend fun FuelstatApi.createVehicle(fields: VehiclePatch, id: String? = null): Vehicle =
    send("POST", "vehicles", fields.toJson("id" to id), Vehicle.serializer(), headers = idempotency(id))

/** `PATCH /vehicles/:id`. With [expectedUpdatedAt] the API answers `409 conflict` if the vehicle changed meanwhile. */
public suspend fun FuelstatApi.updateVehicle(id: String, fields: VehiclePatch, expectedUpdatedAt: String? = null): Vehicle =
    send("PATCH", "vehicles/$id", fields.toJson("expectedUpdatedAt" to expectedUpdatedAt), Vehicle.serializer())

/** Deletes the vehicle with everything recorded on it. */
public suspend fun FuelstatApi.deleteVehicle(id: String): Unit = sendUnit("DELETE", "vehicles/$id")

/** Archives as sold. Without [date] the API uses a stored sale date or today. */
public suspend fun FuelstatApi.markVehicleSold(
    id: String,
    date: String? = null,
    price: Double? = null,
    odometerKm: Int? = null,
): Vehicle = updateVehicle(
    id,
    VehiclePatch().apply {
        status = VehicleStatus.SOLD
        if (date != null) saleDate = date
        if (price != null) salePrice = price
        if (odometerKm != null) saleOdometerKm = odometerKm
    },
)

/** Archives as decommissioned; [until] is information only, the vehicle never becomes active by itself. */
public suspend fun FuelstatApi.markVehicleDecommissioned(id: String, from: String? = null, until: String? = null): Vehicle =
    updateVehicle(
        id,
        VehiclePatch().apply {
            status = VehicleStatus.DECOMMISSIONED
            if (from != null) decommissionedFrom = from
            decommissionedUntil = until
        },
    )

public suspend fun FuelstatApi.reactivateVehicle(id: String): Vehicle =
    updateVehicle(id, VehiclePatch().apply { status = VehicleStatus.ACTIVE })

/** Uploads a photo (JPEG, PNG, GIF or WebP, at most 20 MB) and sets it on the vehicle. */
public suspend fun FuelstatApi.uploadVehiclePhoto(
    vehicleId: String,
    bytes: ByteArray,
    contentType: String = "image/jpeg",
    fileName: String = "foto.jpg",
): Vehicle {
    val media = upload("vehicles/$vehicleId/media/upload", fileName, contentType, bytes, UploadedMedia.serializer())
    return updateVehicle(vehicleId, VehiclePatch().apply { imageUrl = media.url })
}

public suspend fun FuelstatApi.removeVehiclePhoto(vehicleId: String): Vehicle =
    updateVehicle(vehicleId, VehiclePatch().apply { imageUrl = null })

public suspend fun FuelstatApi.vehicleMembers(vehicleId: String): VehicleMembers =
    get("vehicles/$vehicleId/members", VehicleMembers.serializer())

public suspend fun FuelstatApi.changeMemberRole(vehicleId: String, userId: String, role: VehicleRole): Unit =
    sendUnit("PATCH", "vehicles/$vehicleId/members/$userId", buildJsonObject { put("role", role.apiValue) })

public suspend fun FuelstatApi.removeMember(vehicleId: String, userId: String): Unit =
    sendUnit("DELETE", "vehicles/$vehicleId/members/$userId")

/** Gives up the own access to a shared vehicle. */
public suspend fun FuelstatApi.leaveVehicle(vehicleId: String): Unit = removeMember(vehicleId, "me")

public suspend fun FuelstatApi.inviteToVehicle(vehicleId: String, email: String, role: VehicleRole): VehicleInvitation =
    send(
        "POST",
        "vehicles/$vehicleId/invitations",
        buildJsonObject {
            put("email", email)
            put("role", role.apiValue)
        },
        VehicleInvitation.serializer(),
    )

public suspend fun FuelstatApi.withdrawInvitation(vehicleId: String, invitationId: String): Unit =
    sendUnit("DELETE", "vehicles/$vehicleId/invitations/$invitationId")

/** `GET /fuels`: fuel grades and energies, no sign-in needed; changes only with a new server version. */
public suspend fun FuelstatApi.fuels(): FuelCatalog = get("fuels", FuelCatalog.serializer(), authenticated = false)
