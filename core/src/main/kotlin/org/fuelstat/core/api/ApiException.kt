package org.fuelstat.core.api

import java.io.IOException

/** Error from a Fuelstat API call. */
public sealed class ApiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** The server answered with an error status. [code] is the API's error code, e.g. `invalid_credentials`. */
    public class Http(
        public val status: Int,
        public val code: String,
        public val body: ApiErrorBody?,
        /** Seconds from the `Retry-After` header (429, 503). */
        public val retryAfterSeconds: Int? = null,
    ) : ApiException("HTTP $status: $code")

    /** The server could not be reached (offline, DNS, TLS, timeout). */
    public class Network(cause: IOException) : ApiException("Network error", cause)

    /** The server answered, but not with what the app expected (e.g. not a Fuelstat server). */
    public class InvalidResponse(cause: Throwable? = null) : ApiException("Invalid response", cause)
}

private val CREDENTIAL_ERRORS = setOf(
    "invalid_credentials", "mfa_required", "invalid_mfa_code", "invalid_mfa_token",
    "invalid_current_password", "invalid_password", "invalid_passkey_response", "unknown_passkey",
)

/** The access token is no longer valid (expired or session ended), as opposed to a wrong password or code. */
public val ApiException.isUnauthorized: Boolean
    get() = this is ApiException.Http && status == 401 && code !in CREDENTIAL_ERRORS
