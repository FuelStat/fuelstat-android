package org.fuelstat.android.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ExpandableSection
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.tabular
import org.fuelstat.core.NO_VALUE
import org.fuelstat.core.api.ApiMetrics
import org.fuelstat.core.api.ExternalService
import org.fuelstat.core.api.LastEvent
import org.fuelstat.core.api.RequestStats
import org.fuelstat.core.formatDateTime

/** Label and value on one line, below each other when the font is large; read as one element. */
@Composable
internal fun ValueRow(label: String, value: String) {
    FlowRow(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        SecondaryText(label)
        Text(value, style = MaterialTheme.typography.bodyMedium.tabular)
    }
}

private fun millis(value: Double?): String = if (value == null) NO_VALUE else "${count(value)} ms"

/** Requests, errors and response times of the API; all sums come from `GET /admin/metrics`. */
@Composable
internal fun MetricsCard(metrics: ApiMetrics) {
    CardContainer {
        SectionHeader(stringResource(R.string.admin_metrics))
        listOf(
            "today" to R.string.admin_period_today,
            "week" to R.string.admin_period_week,
            "month" to R.string.admin_period_month,
            "total" to R.string.admin_period_total,
        ).forEach { (key, title) ->
            metrics.periods[key]?.let { stats ->
                ExpandableSection(
                    stringResource(title),
                    supporting = stringResource(R.string.admin_requests_errors, count(stats.requests), count(stats.serverErrors)),
                ) { PeriodRows(stats) }
            }
        }
        ValueRow(stringResource(R.string.admin_last_success), formatDateTime(metrics.lastSuccess?.at))
        ValueRow(stringResource(R.string.admin_last_error), eventText(metrics.lastError))
        if (metrics.routes.isNotEmpty()) {
            ExpandableSection(stringResource(R.string.admin_routes)) {
                metrics.routes.take(15).forEach { route ->
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text(route.route, style = MaterialTheme.typography.bodyMedium)
                        SecondaryText(
                            stringResource(
                                R.string.admin_route_detail,
                                count(route.today), count(route.requests), count(route.serverErrors), millis(route.p95Ms),
                            ),
                        )
                    }
                }
            }
        }
        if (metrics.clients.isNotEmpty()) {
            ExpandableSection(stringResource(R.string.admin_clients)) {
                metrics.clients.forEach { client ->
                    val name = when (client.client) {
                        "web" -> stringResource(R.string.admin_client_web)
                        "sonstige", null -> stringResource(R.string.admin_client_other)
                        else -> client.client.orEmpty()
                    }
                    ValueRow(name, count(client.requests))
                }
            }
        }
        if (metrics.topAccounts.isNotEmpty()) {
            ExpandableSection(stringResource(R.string.admin_top_accounts)) {
                metrics.topAccounts.forEach { ValueRow(it.email ?: NO_VALUE, count(it.requests)) }
            }
        }
        metrics.external.forEach { ServiceSection(it) }
    }
}

@Composable
private fun eventText(event: LastEvent?): String =
    if (event == null) NO_VALUE else listOfNotNull(formatDateTime(event.at), event.route, event.status?.toString(), event.error).joinToString(" · ")

@Composable
private fun PeriodRows(stats: RequestStats) {
    ValueRow(stringResource(R.string.admin_requests), count(stats.requests))
    ValueRow(stringResource(R.string.admin_success), count(stats.success))
    ValueRow(stringResource(R.string.admin_client_errors), count(stats.clientErrors))
    ValueRow(stringResource(R.string.admin_rate_limited), count(stats.rateLimited))
    ValueRow(stringResource(R.string.admin_server_errors), count(stats.serverErrors))
    ValueRow(stringResource(R.string.admin_average), millis(stats.averageMs))
    ValueRow(stringResource(R.string.admin_p95), millis(stats.p95Ms))
}

@Composable
private fun ServiceSection(service: ExternalService) {
    val name = when (service.service) {
        "tankerkoenig" -> "Tankerkönig"
        "openchargemap" -> "Open Charge Map"
        else -> service.service
    }
    ExpandableSection(name, supporting = stringResource(R.string.admin_calls_today, count(service.today.calls))) {
        val limit = service.dailyLimit
        if (limit != null) {
            ValueRow(stringResource(R.string.admin_quota), stringResource(R.string.admin_quota_value, service.quotaUsedPercent ?: 0, count(limit)))
        }
        ValueRow(stringResource(R.string.admin_cache_hits), count(service.today.cacheHits))
        ValueRow(stringResource(R.string.admin_timeouts), count(service.today.timeout))
        ValueRow(stringResource(R.string.admin_http_errors), count(service.today.httpError))
        ValueRow(stringResource(R.string.admin_invalid), count(service.today.invalid))
        ValueRow(stringResource(R.string.admin_quota_exhausted), count(service.today.quotaExhausted))
        ValueRow(stringResource(R.string.admin_calls_month), count(service.month.calls))
        ValueRow(stringResource(R.string.admin_p95), millis(service.month.p95Ms))
        ValueRow(stringResource(R.string.admin_last_success), formatDateTime(service.lastSuccess?.at))
        ValueRow(stringResource(R.string.admin_last_error), eventText(service.lastError))
    }
}
