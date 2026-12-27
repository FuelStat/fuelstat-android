package org.fuelstat.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Answer of `POST /auth/verify-email`. */
@Serializable
public data class EmailVerification(
    val verified: Boolean = false,
    /** The address the link belonged to, which may differ from the signed-in account. */
    val email: String? = null,
    /** True when the link completed a registration: the account exists now, sign in next. */
    val accountCreated: Boolean = false,
)

/** Answer of `POST /auth/reset-password`; all devices of that account are signed out. */
@Serializable
public data class PasswordReset(val reset: Boolean = false, val email: String? = null)

/** Secret for the authenticator app. Not active before [enableMfa]. */
@Serializable
public data class MfaSetup(val secret: String, val otpauthUrl: String) {
    override fun toString(): String = "MfaSetup(***)"
}

/** A device signed in to the account. */
@Serializable
public data class DeviceSession(
    val id: String,
    val name: String? = null,
    val platform: String? = null,
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_used_at") val lastUsedAt: String? = null,
    /** This app's own session. */
    val current: Boolean = false,
)

/** An uploaded image. Pass [url] on unchanged, to [updateUser] or as `imageUrl` of a vehicle. */
@Serializable
public data class UploadedMedia(
    val id: String,
    val url: String,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("mime_type") val mimeType: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** A value to change in a partial update: a null `Change` leaves the field alone, `Change(null)` clears it. */
public data class Change<out T>(val value: T)

@Serializable
internal data class ResendResponse(val email: String? = null)
