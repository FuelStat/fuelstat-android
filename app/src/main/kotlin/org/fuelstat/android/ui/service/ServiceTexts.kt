package org.fuelstat.android.ui.service

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.fuelstat.android.R
import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.NextChange
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatKm
import kotlin.math.roundToInt

/** Due date of a reminder or part in one shape; the status comes from the API. */
internal data class Due(
    val date: String?,
    val km: Int?,
    val days: Int?,
    /** Guessed from the lifetime so far, not a fixed date. */
    val estimated: Boolean,
    private val apiStatus: DueStatus,
) {
    /** An estimate can pass, but it is never "overdue" (#28). */
    val status: DueStatus get() = if (estimated && apiStatus == DueStatus.OVERDUE) DueStatus.SOON else apiStatus
    val hasDate: Boolean get() = date != null || km != null
}

internal val Reminder.isEstimate: Boolean get() = group == "estimate" || source == "lebensdauer"

/** Parts have the category `part:<key>`, which is no expense category. */
internal val Reminder.expenseCategory: String get() = if (partKey != null || category.startsWith("part:")) "Wartung" else category
internal val Reminder.part: String? get() = partKey ?: category.takeIf { it.startsWith("part:") }?.removePrefix("part:")

internal fun Reminder.due() = Due(dueDate, dueKm, days, isEstimate, status)
internal fun NextChange.due() = Due(dueDate, dueKm, days, source == "lifetime", status)

/** Distance in words for the badge, for example "in 12 Tagen" or "ca. in 3 Monaten". */
@Composable
internal fun Due.badgeText(): String {
    // Reached by mileage while the date is still ahead: the days would contradict the status
    val byKm = days == null || (status == DueStatus.OVERDUE && days >= 0)
    val text = when {
        estimated && days != null && days <= 0 -> return stringResource(R.string.service_estimate_now)
        byKm && estimated && km != null -> formatKm(km)
        byKm -> stringResource(
            when (status) {
                DueStatus.OK -> R.string.service_status_ok
                DueStatus.SOON -> R.string.service_status_soon
                DueStatus.OVERDUE -> R.string.service_status_overdue
                DueStatus.UNKNOWN -> R.string.service_status_unknown
            },
        )
        days < 0 -> pluralStringResource(R.plurals.service_overdue_days, -days, -days)
        days == 0 -> stringResource(R.string.service_due_today)
        days == 1 -> stringResource(R.string.service_due_tomorrow)
        days <= 60 -> pluralStringResource(R.plurals.service_in_days, days, days)
        else -> (days / 30.0).roundToInt().let { pluralStringResource(R.plurals.service_in_months, it, it) }
    }
    return if (estimated && days != null) stringResource(R.string.service_estimate, text) else text
}

@Composable
internal fun Due.dateText(): String? = when {
    date != null && km != null -> stringResource(
        if (estimated) R.string.service_estimated_on_or_km else R.string.service_due_on_or_km, formatDate(date), formatKm(km),
    )
    date != null -> stringResource(if (estimated) R.string.service_estimated_on else R.string.service_due_on, formatDate(date))
    km != null -> stringResource(if (estimated) R.string.service_estimated_km else R.string.service_due_km, formatKm(km))
    else -> null
}

@Composable
internal fun lastText(date: String, km: Int?): String =
    if (km == null) stringResource(R.string.service_last, formatDate(date))
    else stringResource(R.string.service_last_km, formatDate(date), formatKm(km))
