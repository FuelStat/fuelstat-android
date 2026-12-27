package org.fuelstat.core.api

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * `POST /auth/verify-email` with the token from the mail.
 *
 * Without [password] a new registration answers `password_required` with the address in [ApiErrorBody.email]; ask for the
 * password chosen at registration and call again. A wrong one gives `invalid_password`. Changing the address of an
 * existing account needs no password.
 */
public suspend fun FuelstatApi.verifyEmail(token: String, password: String? = null): EmailVerification {
    val body = buildJsonObject {
        put("token", token)
        if (password != null) put("password", password)
    }
    return send("POST", "auth/verify-email", body, EmailVerification.serializer(), authenticated = false)
}

/** `POST /auth/resend-verification`. Returns the address the mail went to. */
public suspend fun FuelstatApi.resendVerification(): String? =
    send("POST", "auth/resend-verification", buildJsonObject {}, ResendResponse.serializer()).email

/** `POST /auth/accept-terms`: [version] must be the current one (`terms.version` of `/whoami`). */
public suspend fun FuelstatApi.acceptTerms(version: String): Unit =
    sendUnit("POST", "auth/accept-terms", buildJsonObject { put("version", version) })

/** `POST /auth/forgot-password`. The answer never tells whether an account exists. */
public suspend fun FuelstatApi.forgotPassword(email: String): Unit =
    sendUnit("POST", "auth/forgot-password", buildJsonObject { put("email", email) }, authenticated = false)

/** `POST /auth/reset-password` with the token from the mail. */
public suspend fun FuelstatApi.resetPassword(token: String, password: String): PasswordReset {
    val body = buildJsonObject {
        put("token", token)
        put("password", password)
    }
    return send("POST", "auth/reset-password", body, PasswordReset.serializer(), authenticated = false)
}

/**
 * `POST /auth/password`. Signs out all devices including this one and returns the tokens of a new session, which must
 * replace the old ones at once ([SessionTokens.replace]).
 */
public suspend fun FuelstatApi.changePassword(currentPassword: String, newPassword: String): TokenPair {
    val body = buildJsonObject {
        put("currentPassword", currentPassword)
        put("newPassword", newPassword)
    }
    val response = send("POST", "auth/password", body, TokenResponse.serializer())
    return TokenPair(response.token, response.refreshToken)
}

/** `POST /auth/mfa/setup`: creates a new secret; two-factor is active only after [enableMfa]. */
public suspend fun FuelstatApi.setupMfa(): MfaSetup =
    send("POST", "auth/mfa/setup", buildJsonObject {}, MfaSetup.serializer())

/** `POST /auth/mfa/enable` with a code from the authenticator app. */
public suspend fun FuelstatApi.enableMfa(code: String): Unit =
    sendUnit("POST", "auth/mfa/enable", buildJsonObject { put("code", code) })

/** `POST /auth/mfa/disable`: needs the password and a current code. */
public suspend fun FuelstatApi.disableMfa(password: String, code: String) {
    val body = buildJsonObject {
        put("password", password)
        put("code", code)
    }
    sendUnit("POST", "auth/mfa/disable", body)
}

/** `GET /auth/sessions`: devices signed in to the account, most recently used first. */
public suspend fun FuelstatApi.deviceSessions(page: Int = 1, perPage: Int = 100): Page<DeviceSession> =
    get("auth/sessions", Page.serializer(DeviceSession.serializer()), pageQuery(page, perPage))

/** `DELETE /auth/sessions/:id`: signs one device out. For this device use [endCurrentSession]. */
public suspend fun FuelstatApi.endDeviceSession(id: String): Unit = sendUnit("DELETE", "auth/sessions/$id")

/**
 * `PATCH /auth/users/:id`. On servers with mail a new [email] stays in [User.pendingEmail] until it is confirmed.
 * [profileImageUrl] is the [UploadedMedia.url] of [uploadProfileImage].
 */
public suspend fun FuelstatApi.updateUser(
    userId: String,
    email: String? = null,
    username: Change<String?>? = null,
    profileImageUrl: Change<String?>? = null,
): User {
    val body = buildJsonObject {
        if (email != null) put("email", email)
        if (username != null) put("username", username.value)
        if (profileImageUrl != null) put("profileImageUrl", profileImageUrl.value)
    }
    return send("PATCH", "auth/users/$userId", body, User.serializer())
}

/** `DELETE /auth/users/:id`: deletes the account with all data. The API asks for no password, so confirm in the app. */
public suspend fun FuelstatApi.deleteAccount(userId: String): Unit = sendUnit("DELETE", "auth/users/$userId")

/** `POST /auth/users/:id/revoke-all`: signs out all devices, for the own account this one too. */
public suspend fun FuelstatApi.revokeAllSessions(userId: String): Unit = sendUnit("POST", "auth/users/$userId/revoke-all")

/** `POST /media/upload`. The image is only stored; set it with [updateUser]. */
public suspend fun FuelstatApi.uploadProfileImage(fileName: String, contentType: String, bytes: ByteArray): UploadedMedia =
    upload("media/upload", fileName, contentType, bytes, UploadedMedia.serializer())

internal fun pageQuery(page: Int, perPage: Int): Map<String, Any?> = mapOf("page" to page, "per_page" to perPage)
