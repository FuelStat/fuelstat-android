package org.fuelstat.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

@Serializable(with = VehicleStatusSerializer::class)
public enum class VehicleStatus(public val apiValue: String) {
    ACTIVE("active"),
    SOLD("sold"),
    DECOMMISSIONED("decommissioned"),
}

internal object VehicleStatusSerializer :
    ApiEnumSerializer<VehicleStatus>("VehicleStatus", VehicleStatus.entries, VehicleStatus.ACTIVE, VehicleStatus::apiValue)

/** What the signed-in account may do with a vehicle. Unknown roles count as [VIEWER]. */
@Serializable(with = VehicleRoleSerializer::class)
public enum class VehicleRole(public val apiValue: String) {
    OWNER("owner"),

    /** Sees everything, records entries and changes the own ones. */
    EDITOR("editor"),
    VIEWER("viewer"),
}

internal object VehicleRoleSerializer :
    ApiEnumSerializer<VehicleRole>("VehicleRole", VehicleRole.entries, VehicleRole.VIEWER, VehicleRole::apiValue)

/** Filter of `GET /vehicles`. */
public enum class VehicleFilter(public val apiValue: String) { ALL("all"), ACTIVE("active"), ARCHIVED("archived") }

/** Fields of a vehicle to create or change; see [ApiFields] for the meaning of null. Dates are `YYYY-MM-DD`. */
public class VehiclePatch : ApiFields() {
    public var name: String? by text()
    public var fuelType: FuelType? by field { JsonPrimitive(it.apiValue) }
    public var fuels: List<String>? by texts()
    public var defaultFuel: String? by text()
    public var brand: String? by text()
    public var model: String? by text()
    public var year: Int? by integer()

    /** Address from [uploadVehiclePhoto]; null removes the photo. */
    public var imageUrl: String? by text()
    public var odometerKm: Double? by number()
    public var tankCapacity: Double? by number()
    public var batteryCapacity: Double? by number()
    public var sortOrder: Int? by integer()
    public var licensePlate: String? by text()
    public var vin: String? by text()
    public var firstRegistration: String? by text()
    public var purchaseDate: String? by text()
    public var purchasePrice: Double? by number()
    public var saleDate: String? by text()
    public var salePrice: Double? by number()
    public var saleOdometerKm: Int? by integer()
    public var residualValue: Double? by number()
    public var electricityCo2Factor: Double? by number()
    public var serviceIntervalMonths: Int? by integer()
    public var serviceIntervalKm: Int? by integer()
    public var oilIntervalMonths: Int? by integer()
    public var oilIntervalKm: Int? by integer()
    public var insuranceCompany: String? by text()
    public var insurancePremium: Double? by number()
    public var insuranceDueMonth: Int? by integer()
    public var taxAmount: Double? by number()
    public var taxDueMonth: Int? by integer()
    public var tireSizeSummer: String? by text()
    public var tireSizeWinter: String? by text()
    public var status: VehicleStatus? by field { JsonPrimitive(it.apiValue) }
    public var decommissionedFrom: String? by text()
    public var decommissionedUntil: String? by text()
}

/** All editable values of the vehicle, for `patch.changedFrom(vehicle.toPatch())`. */
public fun Vehicle.toPatch(): VehiclePatch = VehiclePatch().also {
    it.name = name
    it.fuelType = fuelType
    it.fuels = fuels
    it.defaultFuel = defaultFuel
    it.brand = brand
    it.model = model
    it.year = year
    it.imageUrl = imageUrl
    it.odometerKm = odometerKm
    it.tankCapacity = tankCapacity
    it.batteryCapacity = batteryCapacity
    it.sortOrder = sortOrder
    it.licensePlate = licensePlate
    it.vin = vin
    it.firstRegistration = firstRegistrationDate
    it.purchaseDate = purchaseDate
    it.purchasePrice = purchasePrice
    it.saleDate = saleDate
    it.salePrice = salePrice
    it.saleOdometerKm = saleOdometerKm
    it.residualValue = residualValue
    it.electricityCo2Factor = electricityCo2Factor
    it.serviceIntervalMonths = serviceIntervalMonths
    it.serviceIntervalKm = serviceIntervalKm
    it.oilIntervalMonths = oilIntervalMonths
    it.oilIntervalKm = oilIntervalKm
    it.insuranceCompany = insuranceCompany
    it.insurancePremium = insurancePremium
    it.insuranceDueMonth = insuranceDueMonth
    it.taxAmount = taxAmount
    it.taxDueMonth = taxDueMonth
    it.tireSizeSummer = tireSizeSummer
    it.tireSizeWinter = tireSizeWinter
    it.status = status
    it.decommissionedFrom = decommissionedFrom
    it.decommissionedUntil = decommissionedUntil
}

/** Uploaded image; use [url] as `imageUrl` of the vehicle. */
@Serializable
public data class UploadedMedia(
    val id: String,
    val url: String,
    @SerialName("mime_type") val mimeType: String? = null,
    val bytes: Long? = null,
)

/** Answer of `GET /vehicles/:id/members`. */
@Serializable
public data class VehicleMembers(
    /** Role of the signed-in account. */
    val role: VehicleRole,
    val owner: VehicleMember? = null,
    val members: List<VehicleMember> = emptyList(),
    /** Open invitations, only filled for the owner. */
    val invitations: List<VehicleInvitation> = emptyList(),
)

@Serializable
public data class VehicleMember(
    @SerialName("user_id") val userId: String,
    val name: String? = null,
    val email: String? = null,
    val role: VehicleRole = VehicleRole.VIEWER,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
public data class VehicleInvitation(
    val id: String,
    val email: String,
    val role: VehicleRole = VehicleRole.EDITOR,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    /** False: the server sends no mail, the invited person sees the invitation after signing in. */
    val mailed: Boolean? = null,
)

/** Answer of `GET /fuels`: fuel grades, energies and the suggestion per drive type. */
@Serializable
public data class FuelCatalog(
    val energies: List<Energy> = emptyList(),
    val fuels: List<Fuel> = emptyList(),
    val fuelTypeDefaults: Map<String, List<String>> = emptyMap(),
) {
    public fun fuel(key: String?): Fuel? = fuels.firstOrNull { it.key == key }
    public fun defaultsFor(type: FuelType): List<String> = fuelTypeDefaults[type.apiValue].orEmpty()
}

@Serializable
public data class Energy(val key: String, val name: String, val unit: String, val co2Factor: LenientDouble = null)

@Serializable
public data class Fuel(
    val key: String,
    val name: String,
    val energy: String,
    val unit: String,
    val premium: Boolean = false,
    /** Value for the `type` filter of the station search, if Tankerkönig knows this grade. */
    val tankerkoenig: String? = null,
    val hint: String? = null,
)
