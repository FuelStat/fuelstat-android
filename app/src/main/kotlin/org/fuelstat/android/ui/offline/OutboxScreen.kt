package org.fuelstat.android.ui.offline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.EntryRow
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.sync.OutboxRun
import org.fuelstat.core.sync.OutboxStatus

data class OutboxState(
    /** Null while loading. */
    val items: List<OutboxItem>? = null,
    val sending: Boolean = false,
)

/** Result of sending by hand, shown once: number of sent entries and why the run stopped. */
data class OutboxNotice(val sent: Int, val stopped: UiText?)

class OutboxViewModel(private val container: AppContainer) : ViewModel() {
    private val sending = MutableStateFlow(false)
    val notice = MutableStateFlow<OutboxNotice?>(null)

    val state: StateFlow<OutboxState> =
        combine(container.outbox.entries, container.vehicles.vehicles, sending) { entries, vehicles, busy ->
            OutboxState(
                items = entries?.map { entry ->
                    entry.toItem(vehicles?.firstOrNull { it.id == entry.request.vehicleId }?.name)
                },
                sending = busy,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OutboxState())

    /** Null sends all. */
    fun retry(id: String?) {
        if (sending.value) return
        sending.value = true
        viewModelScope.launch {
            val before = container.outbox.pendingCount()
            val result = apiResult { container.outbox.retry(id) }
            sending.value = false
            val sent = (before - container.outbox.pendingCount()).coerceAtLeast(0)
            notice.value = OutboxNotice(
                sent,
                when (result) {
                    is ApiResult.Failed -> result.text
                    is ApiResult.Ok -> when (result.value?.end) {
                        OutboxRun.End.Offline -> UiText(R.string.offline_still_offline)
                        is OutboxRun.End.Paused -> UiText(R.string.offline_paused)
                        // Refused entries show their text themselves.
                        else -> null
                    }
                },
            )
        }
    }

    fun discard(id: String) {
        viewModelScope.launch { container.outbox.discard(id) }
    }
}

@Composable
fun OutboxScreen(container: AppContainer, nav: NavController) {
    val model = viewModel { OutboxViewModel(container) }
    val state by model.state.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(notice) {
        val current = notice ?: return@LaunchedEffect
        val text = listOfNotNull(
            current.sent.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.offline_sent, it, it) },
            current.stopped?.let { it.plain ?: resources.getString(it.id, *it.args.toTypedArray()) },
        ).joinToString(". ")
        model.notice.value = null
        if (text.isNotEmpty()) snackbar.showSnackbar(text)
    }
    OutboxContent(
        state = state,
        onBack = { nav.popBackStack() },
        onRetry = model::retry,
        onDiscard = model::discard,
        snackbar = snackbar,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutboxContent(
    state: OutboxState,
    onBack: () -> Unit,
    onRetry: (id: String?) -> Unit,
    onDiscard: (id: String) -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    var discarding by rememberSaveable { mutableStateOf<String?>(null) }
    DetailScaffold(stringResource(R.string.offline_title), onBack, snackbarHostState = snackbar) { padding ->
        PullToRefreshBox(state.sending, { onRetry(null) }, Modifier.padding(padding).fillMaxSize()) {
            val items = state.items
            when {
                items == null -> SkeletonList(Modifier.padding(Spacing.m), rows = 3)
                // Scrollable, so that pulling down works here too.
                items.isEmpty() -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    EmptyState(
                        R.drawable.ic_cloud_done,
                        stringResource(R.string.offline_empty_title),
                        text = stringResource(R.string.offline_empty_text),
                    )
                }
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(Spacing.m),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    item { SecondaryText(stringResource(R.string.offline_intro)) }
                    items(items, key = { it.id }) { item ->
                        OutboxCard(item, state.sending, { onRetry(item.id) }, { discarding = item.id })
                    }
                    if (items.size > 1) {
                        item {
                            PrimaryButton(stringResource(R.string.offline_retry_all), { onRetry(null) }, busy = state.sending)
                        }
                    }
                }
            }
        }
    }
    discarding?.let { id ->
        ConfirmDialog(
            title = stringResource(R.string.offline_discard_title),
            text = stringResource(R.string.offline_discard_text),
            confirmLabel = stringResource(R.string.offline_discard),
            onConfirm = {
                discarding = null
                onDiscard(id)
            },
            onDismiss = { discarding = null },
            destructive = true,
        )
    }
}

@Composable
private fun OutboxCard(item: OutboxItem, busy: Boolean, onRetry: () -> Unit, onDiscard: () -> Unit) {
    val colors = FuelstatTheme.colors
    val color = when (item.electric) {
        true -> colors.energyElectric
        false -> colors.energyDiesel
        null -> MaterialTheme.colorScheme.primary
    }
    CardContainer {
        EntryRow(
            icon = item.icon,
            color = color,
            title = stringResource(item.kind),
            subtitle = listOfNotNull(item.vehicle, item.detail?.resolve(), item.time).joinToString(" · "),
            amount = item.cost,
        )
        Status(item)
        val idle = !busy && item.status != OutboxStatus.SENDING
        Column(Modifier.padding(top = Spacing.s), Arrangement.spacedBy(Spacing.xs)) {
            SecondaryButton(stringResource(R.string.offline_retry), onRetry, enabled = idle)
            DestructiveButton(stringResource(R.string.offline_discard), onDiscard, enabled = idle)
        }
    }
}

@Composable
private fun Status(item: OutboxItem) {
    val (icon, text) = when (item.status) {
        OutboxStatus.WAITING -> R.drawable.ic_schedule to R.string.offline_status_waiting
        OutboxStatus.SENDING -> R.drawable.ic_sync to R.string.offline_status_sending
        OutboxStatus.FAILED -> R.drawable.ic_error to R.string.offline_status_failed
    }
    val failed = item.status == OutboxStatus.FAILED
    val color = if (failed) FuelstatTheme.colors.statusOverdue else MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(top = Spacing.xs).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Spacing.xs)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = color)
            Text(stringResource(text), style = MaterialTheme.typography.titleMedium, color = color)
        }
        if (item.error != null) Text(item.error.resolve(), style = MaterialTheme.typography.bodyLarge)
    }
}
