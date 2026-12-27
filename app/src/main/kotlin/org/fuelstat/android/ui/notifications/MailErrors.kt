package org.fuelstat.android.ui.notifications

import org.fuelstat.android.R
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.core.api.ApiException

/** Texts for errors of the mail settings; the API sends only a code for them. */
internal fun mailErrorText(failed: ApiResult.Failed): UiText {
    val body = (failed.cause as? ApiException.Http)?.body
    body?.message?.takeIf { it.isNotBlank() }?.let { return UiText(it) }
    return when (failed.cause.apiCode) {
        "mail_not_configured" -> UiText(R.string.notify_error_not_configured)
        "push_not_configured" -> UiText(R.string.notify_push_unavailable)
        "too_many_attempts" -> UiText(R.string.notify_error_too_many)
        "smtp_host_not_allowed" -> UiText(R.string.notify_error_host_not_allowed)
        "smtp_host_not_found" -> UiText(R.string.notify_error_host_not_found)
        "smtp_failed" -> body?.detail?.takeIf { it.isNotBlank() }
            ?.let { UiText(R.string.notify_error_smtp_detail, listOf(it)) } ?: UiText(R.string.notify_error_smtp)
        "invalid_smtpHost" -> UiText(R.string.notify_error_host)
        "invalid_smtpPort" -> UiText(R.string.notify_error_port)
        "invalid_fromAddress" -> UiText(R.string.notify_error_from)
        "invalid_toAddress" -> UiText(R.string.notify_error_to)
        else -> failed.text
    }
}
