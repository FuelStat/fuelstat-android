package org.fuelstat.core.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Describes this device to the API; [name] is shown in the list of signed-in devices. */
public data class DeviceInfo(val name: String, val appVersion: String)

/** Answer of sign-in and (without mail server) registration. */
@Serializable
public data class AuthResponse(
    val token: String,
    val user: User,
    val refreshToken: String? = null,
) {
    val tokens: TokenPair get() = TokenPair(token, refreshToken)

    override fun toString(): String = "AuthResponse(user=${user.id})"
}

@Serializable
internal data class TokenResponse(val token: String, val refreshToken: String? = null)

/** Result of a sign-in attempt. */
public sealed interface LoginResult {
    public data class Success(val tokens: TokenPair, val user: User) : LoginResult

    /** Two-factor is active: send the code with [loginMfa] and this token (valid 5 minutes). */
    public data class MfaRequired(val mfaToken: String) : LoginResult
}

/** Result of a registration. */
public sealed interface RegisterResult {
    /** Server without mail: the account exists at once. */
    public data class SignedIn(val tokens: TokenPair, val user: User) : RegisterResult

    /** The account is created only after the link in the mail was opened and the password entered there. */
    public data class VerificationRequired(val email: String) : RegisterResult
}

@Serializable
private data class RegisterResponse(
    val verificationRequired: Boolean = false,
    val email: String? = null,
    val token: String? = null,
    val refreshToken: String? = null,
    val user: User? = null,
)

internal fun JsonObjectBuilder.putDevice(device: DeviceInfo) {
    putJsonObject("device") {
        put("name", device.name)
        put("platform", "android")
        put("appVersion", device.appVersion)
    }
}

/** `GET /health`: version, minimum app version, registration and terms of the server. */
public suspend fun FuelstatApi.health(): Health = get("health", Health.serializer(), authenticated = false)

/** `POST /auth/login`. Returns [LoginResult.MfaRequired] when the account has two-factor. */
public suspend fun FuelstatApi.login(email: String, password: String, device: DeviceInfo): LoginResult {
    val body = buildJsonObject {
        put("email", email)
        put("password", password)
        putDevice(device)
    }
    return try {
        val response = send("POST", "auth/login", body, AuthResponse.serializer(), authenticated = false)
        LoginResult.Success(response.tokens, response.user)
    } catch (e: ApiException.Http) {
        val mfaToken = e.body?.mfaToken
        if (e.code == "mfa_required" && mfaToken != null) LoginResult.MfaRequired(mfaToken) else throw e
    }
}

/** `POST /auth/login/mfa`: second step of the sign-in with a TOTP code. */
public suspend fun FuelstatApi.loginMfa(mfaToken: String, code: String, device: DeviceInfo): LoginResult.Success {
    val body = buildJsonObject {
        put("mfaToken", mfaToken)
        put("code", code)
        putDevice(device)
    }
    val response = send("POST", "auth/login/mfa", body, AuthResponse.serializer(), authenticated = false)
    return LoginResult.Success(response.tokens, response.user)
}

/** `POST /auth/register`. Servers with mail answer 202 without a token, others 201 with one. */
public suspend fun FuelstatApi.register(
    email: String,
    password: String,
    termsVersion: String?,
    device: DeviceInfo,
): RegisterResult {
    val body = buildJsonObject {
        put("email", email)
        put("password", password)
        put("acceptTerms", true)
        if (termsVersion != null) put("termsVersion", termsVersion)
        putDevice(device)
    }
    val response = send("POST", "auth/register", body, RegisterResponse.serializer(), authenticated = false)
    val token = response.token
    val user = response.user
    return when {
        response.verificationRequired -> RegisterResult.VerificationRequired(response.email ?: email)
        token != null && user != null -> RegisterResult.SignedIn(TokenPair(token, response.refreshToken), user)
        else -> throw ApiException.InvalidResponse()
    }
}

/** `POST /auth/session/refresh`: swaps the single-use refresh token. Only [SessionTokens] should call this. */
public suspend fun FuelstatApi.refreshSession(refreshToken: String, appVersion: String): TokenPair {
    val body = buildJsonObject {
        put("refreshToken", refreshToken)
        put("appVersion", appVersion)
    }
    val response = send("POST", "auth/session/refresh", body, TokenResponse.serializer(), authenticated = false)
    return TokenPair(response.token, response.refreshToken ?: throw ApiException.InvalidResponse())
}

/** `DELETE /auth/sessions/current`: signs this device out on the server. */
public suspend fun FuelstatApi.endCurrentSession(): Unit = sendUnit("DELETE", "auth/sessions/current")

/** `GET /whoami`: the signed-in account. */
public suspend fun FuelstatApi.whoami(): User = get("whoami", User.serializer())
