package org.fuelstat.android.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.fuelstat.android.R
import org.fuelstat.core.api.ApiException

/** A user-facing text, resolved in the UI (so ViewModels stay free of Context): a resource or a text of the API. */
data class UiText(@param:StringRes val id: Int, val args: List<Any> = emptyList(), val plain: String? = null) {
    constructor(plain: String) : this(0, emptyList(), plain)

    @Composable
    fun resolve(): String = plain ?: stringResource(id, *args.toTypedArray())

    fun resolve(context: Context): String = plain ?: context.getString(id, *args.toTypedArray())
}

/** API error code, or null when the failure is not an answer of the API. */
val Throwable.apiCode: String? get() = (this as? ApiException.Http)?.code

/** Field of an `invalid_<field>` error, so the form can show the text at the field. */
val Throwable.invalidField: String? get() = apiCode?.takeIf { it.startsWith("invalid_") }?.removePrefix("invalid_")

/**
 * German text for an error (docs/api.md, shared design 8.1). A message of the API wins; status codes and class
 * names never reach the user.
 */
fun Throwable.toUiText(): UiText = when (this) {
    is ApiException.Network -> UiText(R.string.error_network)
    is ApiException.InvalidResponse -> UiText(R.string.error_invalid_response)
    is ApiException.Http -> httpText()
    else -> UiText(R.string.error_unexpected)
}

private fun ApiException.Http.httpText(): UiText {
    when (code) {
        "missing_credentials" -> return UiText(R.string.error_missing_credentials)
        "invalid_credentials" -> return UiText(R.string.error_invalid_credentials)
        "invalid_mfa_code" -> return UiText(R.string.error_invalid_mfa_code)
        "invalid_mfa_token" -> return UiText(R.string.error_invalid_mfa_token)
        "invalid_current_password", "invalid_password" -> return UiText(R.string.error_invalid_password)
        "too_many_attempts" -> return UiText(R.string.error_too_many_attempts)
        "app_update_required" -> return UiText(R.string.error_app_update)
    }
    body?.message?.takeIf { it.isNotBlank() }?.let { return UiText(it) }
    return when (code) {
        "plan_required" -> UiText(R.string.error_plan_required)
        "email_not_verified" -> UiText(R.string.error_email_not_verified)
        "vehicle_archived" -> UiText(R.string.error_vehicle_archived)
        "read_only" -> UiText(R.string.error_read_only)
        "entry_not_editable" -> UiText(R.string.error_entry_not_editable)
        "owner_only" -> UiText(R.string.error_owner_only)
        "fillup_edit_window_expired" -> UiText(R.string.error_edit_window)
        "conflict" -> UiText(R.string.error_conflict)
        "external_quota_exceeded" -> UiText(R.string.error_external_quota)
        "too_many_requests", "server_busy" -> UiText(R.string.error_too_many_requests)
        else -> when {
            status == 401 -> UiText(R.string.error_session_ended)
            status == 403 -> UiText(R.string.error_forbidden)
            status == 404 -> UiText(R.string.error_not_found)
            status == 413 -> UiText(R.string.error_too_large)
            status == 426 -> UiText(R.string.error_app_update)
            status == 429 -> UiText(R.string.error_too_many_requests)
            status in 400..499 -> UiText(R.string.error_invalid_input)
            else -> UiText(R.string.error_server)
        }
    }
}
