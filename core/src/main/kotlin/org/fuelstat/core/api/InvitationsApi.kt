package org.fuelstat.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject

/** Open invitation to a vehicle someone else shares with this account. */
@Serializable
public data class Invitation(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("vehicle_name") val vehicleName: String? = null,
    /** `editor` (view and add entries) or `viewer`. */
    val role: String? = null,
    @SerialName("invited_by_name") val invitedByName: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
private data class InvitationAnswer(val vehicleId: String)

/** `GET /invitations`: empty while the address is not confirmed. */
public suspend fun FuelstatApi.invitations(page: Int = 1, perPage: Int = 100): Page<Invitation> =
    get("invitations", Page.serializer(Invitation.serializer()), pageQuery(page, perPage))

/** `POST /invitations/:id/accept`. Returns the id of the vehicle that is now shared. */
public suspend fun FuelstatApi.acceptInvitation(id: String): String =
    send("POST", "invitations/$id/accept", buildJsonObject {}, InvitationAnswer.serializer()).vehicleId

/** `POST /invitations/:id/decline`. */
public suspend fun FuelstatApi.declineInvitation(id: String): Unit = sendUnit("POST", "invitations/$id/decline")
