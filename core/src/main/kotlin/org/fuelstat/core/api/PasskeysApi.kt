package org.fuelstat.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A passkey of the account. */
@Serializable
public data class Passkey(
    val id: String,
    val name: String? = null,
    @SerialName("device_type") val deviceType: String? = null,
    @SerialName("backed_up") val backedUp: Boolean? = null,
    val transports: List<String>? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_used_at") val lastUsedAt: String? = null,
)

/**
 * First step of creating or using a passkey. [optionsJson] goes unchanged to Android's Credential Manager
 * (`requestJson`), [challengeId] back to the API with the answer.
 */
public data class PasskeyChallenge(val optionsJson: String, val challengeId: String)

@Serializable
private data class ChallengeResponse(val options: JsonObject, val challengeId: String)

private fun ChallengeResponse.toChallenge() = PasskeyChallenge(options.toString(), challengeId)

private fun JsonObjectBuilder.putAnswer(challengeId: String, responseJson: String) {
    put("challengeId", challengeId)
    put("response", FuelstatJson.decodeFromString(JsonObject.serializer(), responseJson))
}

public suspend fun FuelstatApi.passkeys(page: Int = 1, perPage: Int = 100): Page<Passkey> =
    get("auth/passkeys", Page.serializer(Passkey.serializer()), pageQuery(page, perPage))

/** `POST /auth/passkeys/register/options`: the API asks for the password, a stolen token must not be enough. */
public suspend fun FuelstatApi.passkeyRegistrationOptions(currentPassword: String): PasskeyChallenge {
    val body = buildJsonObject { put("currentPassword", currentPassword) }
    return send("POST", "auth/passkeys/register/options", body, ChallengeResponse.serializer()).toChallenge()
}

/** `POST /auth/passkeys/register`. [responseJson] is the registration answer of the Credential Manager. */
public suspend fun FuelstatApi.registerPasskey(challengeId: String, responseJson: String, name: String?): Passkey {
    val body = buildJsonObject {
        putAnswer(challengeId, responseJson)
        if (name != null) put("name", name)
    }
    return send("POST", "auth/passkeys/register", body, Passkey.serializer())
}

public suspend fun FuelstatApi.renamePasskey(id: String, name: String): Passkey =
    send("PATCH", "auth/passkeys/$id", buildJsonObject { put("name", name) }, Passkey.serializer())

/** `DELETE /auth/passkeys/:id`. The passkey stays on the device but no longer works. */
public suspend fun FuelstatApi.deletePasskey(id: String): Unit = sendUnit("DELETE", "auth/passkeys/$id")

/** `POST /auth/passkeys/login/options` (signed out). */
public suspend fun FuelstatApi.passkeyLoginOptions(): PasskeyChallenge =
    send("POST", "auth/passkeys/login/options", buildJsonObject {}, ChallengeResponse.serializer(), authenticated = false)
        .toChallenge()

/** `POST /auth/passkeys/login`: replaces password and two-factor. */
public suspend fun FuelstatApi.loginWithPasskey(
    challengeId: String,
    responseJson: String,
    device: DeviceInfo,
): LoginResult.Success {
    val body = buildJsonObject {
        putAnswer(challengeId, responseJson)
        putDevice(device)
    }
    val response = send("POST", "auth/passkeys/login", body, AuthResponse.serializer(), authenticated = false)
    return LoginResult.Success(response.tokens, response.user)
}
