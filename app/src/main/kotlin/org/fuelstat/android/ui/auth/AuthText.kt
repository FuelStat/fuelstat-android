package org.fuelstat.android.ui.auth

import org.fuelstat.android.R
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.toUiText
import org.fuelstat.core.PasswordRules
import org.fuelstat.core.api.ApiException

/** Text for errors that only occur around sign-in, registration and mail links; others fall back to [toUiText]. */
internal fun Throwable.toAuthText(): UiText = when (apiCode) {
    "invalid_email" -> UiText(R.string.auth_error_invalid_email)
    "invalid_token" -> UiText(R.string.auth_error_invalid_token)
    "token_expired" -> UiText(R.string.auth_error_token_expired)
    "email_already_exists" -> UiText(R.string.auth_error_email_exists)
    "registration_disabled" -> UiText(R.string.auth_registration_disabled)
    "password_too_short" -> UiText(R.string.auth_password_too_short)
    "password_too_long" -> UiText(R.string.auth_password_too_long)
    "mail_not_configured" -> UiText(R.string.auth_error_no_mail_server)
    "smtp_failed" -> UiText(R.string.auth_error_mail_failed)
    "invalid_terms_version" -> UiText(R.string.auth_error_terms_changed)
    "unknown_passkey" -> UiText(R.string.auth_error_passkey_unknown)
    "invalid_passkey_response", "invalid_challenge" -> UiText(R.string.auth_error_passkey_failed)
    "passkeys_not_configured" -> UiText(R.string.auth_error_passkey_server)
    "too_many_requests" -> waitText()
    else -> toUiText()
}

private fun Throwable.waitText(): UiText {
    val seconds = (this as? ApiException.Http)?.retryAfterSeconds ?: return toUiText()
    val minutes = (seconds + 59) / 60
    return when {
        minutes <= 1 -> toUiText()
        minutes <= 60 -> UiText(R.string.auth_error_wait_minutes, listOf(minutes))
        else -> UiText(R.string.auth_error_wait_long)
    }
}

/** Hint below a new password while typing; it never blocks sending. */
internal fun passwordHint(password: String): Int = when (if (password.isEmpty()) null else PasswordRules.hint(password)) {
    PasswordRules.Hint.TOO_SHORT -> R.string.auth_password_too_short
    PasswordRules.Hint.TOO_LONG -> R.string.auth_password_too_long
    PasswordRules.Hint.COMMON -> R.string.auth_password_common
    null -> R.string.auth_password_hint
}
