package org.fuelstat.core.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** JSON settings shared by the API client and the tests. */
public val FuelstatJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/**
 * The signed-in account. Only `/whoami` sends all fields; sign-in and `PATCH /auth/users/:id` leave out plan, rights,
 * terms and invitations, so load `/whoami` again instead of keeping their answer.
 */
@Serializable
public data class User(
    val id: String,
    val email: String,
    val username: String? = null,
    @SerialName("mfa_enabled") val mfaEnabled: Boolean? = null,
    @SerialName("email_verified") val emailVerified: Boolean? = null,
    /** New address that still has to be confirmed; [email] stays valid until then. */
    @SerialName("pending_email") val pendingEmail: String? = null,
    /** Signed, relative address of the profile image, see [Vehicle.imageUrl]. */
    @SerialName("profile_image_url") val profileImageUrl: String? = null,
    @SerialName("is_admin") val isAdmin: Boolean = false,
    @SerialName("beta_tester") val betaTester: Boolean = false,
    /** Limits while the address is not confirmed; null once it is. */
    @SerialName("unverified_limits") val unverifiedLimits: UnverifiedLimits? = null,
    /** Number of open invitations to shared vehicles. */
    @SerialName("pending_invitations") val pendingInvitations: Int = 0,
    val terms: TermsStatus? = null,
    /** Booked plan (`free`, `plus`, `fleet`). The rights come from [features], never from the plan name. */
    val plan: String? = null,
    val planUntil: String? = null,
    val effectivePlan: String? = null,
    val limitsEnabled: Boolean = false,
    /** Null when the answer did not contain them (sign-in). */
    val features: PlanFeatures? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    /** Name shown in the app: the user name, otherwise the e-mail address. */
    val displayName: String get() = username?.takeIf { it.isNotBlank() } ?: email
}

/** What an account without a confirmed address may create. */
@Serializable
public data class UnverifiedLimits(val maxVehicles: Int? = null, val maxEntries: Int? = null)

/** Consent to the terms of use; [required] means the current [version] still has to be accepted. */
@Serializable
public data class TermsStatus(
    val version: String? = null,
    @SerialName("accepted_version") val acceptedVersion: String? = null,
    @SerialName("accepted_at") val acceptedAt: String? = null,
    val required: Boolean = false,
)

/** Rights of the account. For the numbers null means unlimited; missing rights count as not granted. */
@Serializable
public data class PlanFeatures(
    val maxVehicles: Int? = null,
    val maxArchivedVehicles: Int? = null,
    val tripCategories: Int? = null,
    val tripExport: Boolean = false,
    val premiumCategories: Boolean = false,
    val customCategories: Int? = null,
    val sharing: Boolean = false,
    val comparison: Boolean = false,
    val pdfReport: Boolean = false,
    val pushReminders: Boolean = false,
    val budget: Boolean = false,
    val fleet: Boolean = false,
)

/** Response of `GET /health` (no sign-in needed). */
@Serializable
public data class Health(
    val status: String,
    val version: String? = null,
    @SerialName("terms_version") val termsVersion: String? = null,
    /** Product name of this installation. */
    val name: String? = null,
    @SerialName("registration_enabled") val registrationEnabled: Boolean = true,
    @SerialName("beta_phase") val betaPhase: Boolean = false,
    @SerialName("passkeys_enabled") val passkeysEnabled: Boolean = false,
    val apps: Map<String, AppVersions> = emptyMap(),
) {
    val android: AppVersions? get() = apps["android"]
}

/** Oldest supported and recommended app version of one platform. */
@Serializable
public data class AppVersions(
    @SerialName("minimum_version") val minimum: String? = null,
    @SerialName("recommended_version") val recommended: String? = null,
)

/** One page of a list (docs/api.md, "Listen seitenweise laden"). */
@Serializable
public data class Page<T>(val data: List<T>, val pagination: Pagination = Pagination())

@Serializable
public data class Pagination(
    @SerialName("current_page") val currentPage: Int = 1,
    @SerialName("per_page") val perPage: Int = 25,
    val total: Int = 0,
    @SerialName("total_pages") val totalPages: Int = 1,
    @SerialName("has_more") val hasMore: Boolean = false,
)

/** Error body of the API: `{ "error": "some_code" }`, plus details for some codes. */
@Serializable
public data class ApiErrorBody(
    val error: String,
    val detail: String? = null,
    /** German text for the user, sent for many errors; show it when present. */
    val message: String? = null,
    @Serializable(with = LenientIntSerializer::class) val min: Int? = null,
    @Serializable(with = LenientIntSerializer::class) val max: Int? = null,
    /** `409 conflict`: current state on the server. */
    @SerialName("updated_at") val updatedAt: String? = null,
    /** 404 of a record that was deleted in the meantime. */
    val deleted: Boolean = false,
    /** Only for `mfa_required`: short-lived token for `POST /auth/login/mfa`. */
    val mfaToken: String? = null,
    /** Only for `password_required` of `POST /auth/verify-email`: the address the link belongs to. */
    val email: String? = null,
    /** `resend_too_soon`: seconds until the next mail is allowed. */
    @Serializable(with = LenientIntSerializer::class)
    @SerialName("retry_after_seconds")
    val retryAfterSeconds: Int? = null,
    /** Only for `plan_required`: which plan limit was hit, its value and the current plan. */
    val feature: String? = null,
    @Serializable(with = LenientIntSerializer::class) val limit: Int? = null,
    val plan: String? = null,
    /** Only for `invalid_rows` of the import: which rows the server rejects. */
    val rows: List<ImportRowError> = emptyList(),
    /** Only for `category_in_use`: number of expenses that need a new category. */
    @Serializable(with = LenientIntSerializer::class) val entries: Int? = null,
)

/** Fuel type as delivered by the API. Unknown values decode to [OTHER]. */
@Serializable(with = FuelTypeSerializer::class)
public enum class FuelType(public val apiValue: String) {
    DIESEL("diesel"),
    E5("e5"),
    E10("e10"),
    LPG("lpg"),
    CNG("cng"),
    ELECTRIC("electric"),
    HYBRID("hybrid"),
    PHEV("phev"),
    HYDROGEN("hydrogen"),
    OTHER("other"),
    ;

    public companion object {
        public fun fromApi(value: String): FuelType = entries.firstOrNull { it.apiValue == value } ?: OTHER
    }
}

/** Vehicle from `GET /vehicles`. */
@Serializable
public data class Vehicle(
    val id: String,
    val name: String,
    @SerialName("fuel_type") val fuelType: FuelType = FuelType.OTHER,
    val brand: String? = null,
    val model: String? = null,
    @Serializable(with = LenientIntSerializer::class) val year: Int? = null,
    /** Signed, relative address of the photo (`/api/v1/files/…?exp=…&sig=…`), valid until the end of the next day. */
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("license_plate") val licensePlate: String? = null,
    /** Calendar date; the API may append a time, use [firstRegistrationDate]. */
    @SerialName("first_registration") val firstRegistration: String? = null,
    @Serializable(with = LenientDoubleSerializer::class)
    @SerialName("odometer_km")
    val odometerKm: Double? = null,
    @Serializable(with = LenientDoubleSerializer::class)
    @SerialName("tank_capacity")
    val tankCapacity: Double? = null,
    @Serializable(with = LenientDoubleSerializer::class)
    @SerialName("battery_capacity")
    val batteryCapacity: Double? = null,
    /** Fuel grades of this vehicle, keys from `GET /fuels`. */
    val fuels: List<String> = emptyList(),
    @SerialName("default_fuel") val defaultFuel: String? = null,
    @SerialName("mileage_km") val mileageKm: LenientDouble = null,
    @SerialName("sort_order") val sortOrder: LenientInt = null,
    val vin: String? = null,
    @SerialName("purchase_date") val purchaseDate: String? = null,
    @SerialName("purchase_price") val purchasePrice: LenientDouble = null,
    @SerialName("sale_date") val saleDate: String? = null,
    @SerialName("sale_price") val salePrice: LenientDouble = null,
    @SerialName("sale_odometer_km") val saleOdometerKm: LenientInt = null,
    @SerialName("residual_value") val residualValue: LenientDouble = null,
    /** Own CO₂ value for electricity in kg/kWh; null = German grid mix. */
    @SerialName("electricity_co2_factor") val electricityCo2Factor: LenientDouble = null,
    @SerialName("service_interval_months") val serviceIntervalMonths: LenientInt = null,
    @SerialName("service_interval_km") val serviceIntervalKm: LenientInt = null,
    @SerialName("oil_interval_months") val oilIntervalMonths: LenientInt = null,
    @SerialName("oil_interval_km") val oilIntervalKm: LenientInt = null,
    @SerialName("insurance_company") val insuranceCompany: String? = null,
    @SerialName("insurance_premium") val insurancePremium: LenientDouble = null,
    @SerialName("insurance_due_month") val insuranceDueMonth: LenientInt = null,
    @SerialName("tax_amount") val taxAmount: LenientDouble = null,
    @SerialName("tax_due_month") val taxDueMonth: LenientInt = null,
    @SerialName("tire_size_summer") val tireSizeSummer: String? = null,
    @SerialName("tire_size_winter") val tireSizeWinter: String? = null,
    val status: VehicleStatus = VehicleStatus.ACTIVE,
    @SerialName("decommissioned_from") val decommissionedFrom: String? = null,
    @SerialName("decommissioned_until") val decommissionedUntil: String? = null,
    val role: VehicleRole = VehicleRole.OWNER,
    @SerialName("owner_id") val ownerId: String? = null,
    /** Only for shared vehicles: user name or address of the owner. */
    @SerialName("owner_name") val ownerName: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    /** Send it back as `expectedUpdatedAt` to notice changes from another device. */
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    /** Sold or decommissioned: everything stays readable, nothing can be changed. */
    val isArchived: Boolean get() = status != VehicleStatus.ACTIVE

    /** The account may change vehicle data (owner, and not archived). */
    val canEditVehicle: Boolean get() = role == VehicleRole.OWNER && !isArchived

    /** The account may record fill-ups, expenses and trips. */
    val canAddEntries: Boolean get() = role != VehicleRole.VIEWER && !isArchived

    /** First registration as `YYYY-MM-DD`. */
    val firstRegistrationDate: String? get() = firstRegistration?.take(10)?.takeIf { it.isNotBlank() }

    /** Brand and model, e.g. "VW Golf"; null if neither is set. */
    val subtitle: String?
        get() = listOfNotNull(brand, model).map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString(" ").takeIf { it.isNotEmpty() }
}

/** Number that may arrive as text, see [LenientDoubleSerializer]. */
public typealias LenientDouble = @Serializable(with = LenientDoubleSerializer::class) Double?

/** Whole number that may arrive as text, see [LenientIntSerializer]. */
public typealias LenientInt = @Serializable(with = LenientIntSerializer::class) Int?

internal object FuelTypeSerializer : KSerializer<FuelType> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("FuelType", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): FuelType = FuelType.fromApi(decoder.decodeString())
    override fun serialize(encoder: Encoder, value: FuelType): Unit = encoder.encodeString(value.apiValue)
}

/**
 * PostgreSQL `numeric` columns reach the client as strings (`"52.50"`), other numbers as JSON numbers.
 * Accepts both; empty or unparsable values become null.
 */
internal object LenientDoubleSerializer : KSerializer<Double?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientDouble", PrimitiveKind.DOUBLE)

    override fun deserialize(decoder: Decoder): Double? {
        val element = (decoder as? JsonDecoder)?.decodeJsonElement() ?: return decoder.decodeDouble()
        if (element !is JsonPrimitive || element is JsonNull) return null
        return element.doubleOrNull ?: element.content.trim().replace(',', '.').toDoubleOrNull()
    }

    override fun serialize(encoder: Encoder, value: Double?) {
        if (value == null) encoder.encodeNull() else encoder.encodeDouble(value)
    }
}

/** Like [LenientDoubleSerializer], for whole numbers (`"2019"`, `2019`, `2019.0`). */
internal object LenientIntSerializer : KSerializer<Int?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientInt", PrimitiveKind.INT)

    override fun deserialize(decoder: Decoder): Int? = LenientDoubleSerializer.deserialize(decoder)?.toInt()

    override fun serialize(encoder: Encoder, value: Int?) {
        if (value == null) encoder.encodeNull() else encoder.encodeInt(value)
    }
}

/** Text that some fields deliver as a number (`"2026-12"`, but `2026`). */
internal object LenientStringSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientString", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String =
        ((decoder as? JsonDecoder)?.decodeJsonElement() as? JsonPrimitive)?.content ?: decoder.decodeString()

    override fun serialize(encoder: Encoder, value: String): Unit = encoder.encodeString(value)
}
