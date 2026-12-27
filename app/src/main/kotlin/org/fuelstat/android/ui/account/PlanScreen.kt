package org.fuelstat.android.ui.account

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.LoadState
import org.fuelstat.core.api.PlanFeatures
import org.fuelstat.core.api.User
import org.fuelstat.core.formatDate

internal class PlanViewModel(private val container: AppContainer) : LoadViewModel<User>() {
    init {
        load()
    }

    override suspend fun fetch(): User = container.account.refresh()
}

/** Name of a plan of the API; unknown ones of newer servers are shown as they come. */
@Composable
internal fun planName(plan: String): String = when (plan) {
    "free" -> stringResource(R.string.account_plan_free)
    "plus" -> stringResource(R.string.account_plan_plus)
    "fleet" -> stringResource(R.string.account_plan_fleet)
    else -> plan.replaceFirstChar(Char::uppercase)
}

/** One right of the plan. [limit] is a number, null for unlimited; flags use [included] alone. */
internal data class PlanRight(@param:StringRes val title: Int, val included: Boolean, val limit: Int? = null, val isLimit: Boolean = false)

/** The rights as the API sends them, in a fixed order. */
internal fun planRights(features: PlanFeatures): List<PlanRight> {
    fun limit(title: Int, value: Int?) = PlanRight(title, value != 0, value, isLimit = true)
    fun flag(title: Int, value: Boolean) = PlanRight(title, value)
    return listOf(
        limit(R.string.account_plan_vehicles, features.maxVehicles),
        limit(R.string.account_plan_archived, features.maxArchivedVehicles),
        limit(R.string.account_plan_custom_categories, features.customCategories),
        flag(R.string.account_plan_premium_categories, features.premiumCategories),
        limit(R.string.account_plan_trip_purposes, features.tripCategories),
        flag(R.string.account_plan_trip_export, features.tripExport),
        flag(R.string.account_plan_sharing, features.sharing),
        flag(R.string.account_plan_pdf, features.pdfReport),
        flag(R.string.account_plan_push, features.pushReminders),
        flag(R.string.account_plan_budget, features.budget),
        flag(R.string.account_plan_fleet_start, features.fleet),
    )
}

@Composable
internal fun PlanScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { PlanViewModel(container) }
    val state by viewModel.data.collectAsStateWithLifecycle()
    PlanContent(state, { nav.popBackStack() }, viewModel::load)
}

@Composable
internal fun PlanContent(state: LoadState<User>, onBack: () -> Unit, onRefresh: () -> Unit) {
    ColumnScreen(
        stringResource(R.string.account_plan_title), onBack,
        refreshing = state.loading && state.data != null, onRefresh = onRefresh,
    ) {
        LoadedContent(state, onRefresh) { user ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                val plan = user.plan
                val effective = user.effectivePlan ?: plan
                CardContainer {
                    if (effective == null) {
                        SecondaryText(stringResource(R.string.account_plan_none))
                    } else {
                        Text(planName(effective), style = MaterialTheme.typography.headlineMedium)
                        if (plan != null && plan != effective) {
                            SecondaryText(stringResource(R.string.account_plan_booked, planName(plan)))
                        }
                        if (user.planUntil != null) {
                            SecondaryText(stringResource(R.string.account_plan_until, formatDate(user.planUntil)))
                        }
                        if (!user.limitsEnabled) SecondaryText(stringResource(R.string.account_plan_no_limits))
                    }
                }
                user.features?.let { features ->
                    SettingsGroup(
                        title = stringResource(R.string.account_plan_included),
                        footer = stringResource(R.string.account_plan_change),
                    ) {
                        planRights(features).forEach { RightRow(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RightRow(right: PlanRight) {
    val value = when {
        !right.included -> stringResource(R.string.account_plan_not_included)
        right.isLimit && right.limit != null -> stringResource(R.string.account_plan_up_to, right.limit)
        right.isLimit -> stringResource(R.string.account_plan_unlimited)
        else -> stringResource(R.string.account_plan_is_included)
    }
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (right.included) R.drawable.ic_check_circle else R.drawable.ic_close),
            null,
            tint = if (right.included) scheme.primary else scheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f)) {
            Text(stringResource(right.title), style = MaterialTheme.typography.bodyLarge)
            SecondaryText(value)
        }
    }
}
