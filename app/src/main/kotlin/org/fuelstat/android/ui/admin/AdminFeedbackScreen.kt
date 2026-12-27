package org.fuelstat.android.ui.admin

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FormMaxWidth
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.account.ActionMessage
import org.fuelstat.android.ui.account.ActionState
import org.fuelstat.android.ui.account.LoadViewModel
import org.fuelstat.android.ui.account.Refreshable
import org.fuelstat.android.ui.account.label
import org.fuelstat.core.api.FeedbackItem
import org.fuelstat.core.api.feedback
import org.fuelstat.core.api.setFeedbackDone
import org.fuelstat.core.formatDateTime

/** [nextPage] is null when everything is loaded. */
internal data class AdminFeedbackUi(val items: List<FeedbackItem>, val nextPage: Int?)

internal class AdminFeedbackViewModel(private val container: AppContainer) : LoadViewModel<AdminFeedbackUi>() {
    init {
        load()
    }

    override suspend fun fetch() = page(1)

    private suspend fun page(number: Int): AdminFeedbackUi {
        val answer = container.sessions.api().feedback(number)
        return AdminFeedbackUi(answer.data, if (answer.pagination.hasMore) number + 1 else null)
    }

    fun loadMore() {
        val next = data.value.data?.nextPage ?: return
        act {
            val more = page(next)
            // Items move between pages when one is ticked off meanwhile.
            updateData { AdminFeedbackUi((it.items + more.items).distinctBy(FeedbackItem::id), more.nextPage) }
        }
    }

    fun setDone(id: String, done: Boolean) = act {
        container.sessions.api().setFeedbackDone(id, done)
        updateData { ui -> ui.copy(items = ui.items.map { if (it.id == id) it.copy(done = done) else it }) }
    }

    fun noMailApp() = showError(UiText(R.string.admin_no_mail_app))
}

@Composable
internal fun AdminFeedbackScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { AdminFeedbackViewModel(container) }
    val state by viewModel.data.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    val context = LocalContext.current
    AdminFeedbackContent(
        state, action,
        onBack = { nav.popBackStack() },
        onRefresh = viewModel::load,
        onCloseMessage = viewModel::closeMessage,
        onMore = viewModel::loadMore,
        onDone = viewModel::setDone,
        onReply = { if (!context.writeMail(it)) viewModel.noMailApp() },
    )
}

private fun Context.writeMail(address: String): Boolean = try {
    val subject = Uri.encode(getString(R.string.admin_reply_subject, getString(R.string.app_name)))
    startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(address)}?subject=$subject")))
    true
} catch (_: ActivityNotFoundException) {
    false
}

@Composable
internal fun AdminFeedbackContent(
    state: LoadState<AdminFeedbackUi>,
    action: ActionState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCloseMessage: () -> Unit,
    onMore: () -> Unit,
    onDone: (String, Boolean) -> Unit,
    onReply: (String) -> Unit,
) {
    DetailScaffold(stringResource(R.string.admin_feedback_title), onBack) { padding ->
        Refreshable(state.loading && state.data != null, onRefresh, padding) {
            LazyColumn(
                Modifier.widthIn(max = FormMaxWidth).fillMaxSize(),
                contentPadding = PaddingValues(Spacing.screen),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                if (action.message != null) item { ActionMessage(action, onCloseMessage) }
                val ui = state.data
                if (ui == null) {
                    item {
                        if (state.error == null) SkeletonList() else ErrorState(state.error.resolve(), onRefresh, Modifier.fillMaxWidth())
                    }
                    return@LazyColumn
                }
                state.error?.let { item { MessageBanner(MessageType.ERROR, it.resolve()) } }
                if (ui.items.isEmpty()) {
                    item { EmptyState(R.drawable.ic_inbox, stringResource(R.string.admin_feedback_empty), Modifier.fillMaxWidth()) }
                }
                items(ui.items, key = { it.id }) { FeedbackCard(it, !action.busy, onDone, onReply) }
                if (ui.nextPage != null) {
                    item { SecondaryButton(stringResource(R.string.admin_more), onMore, enabled = !action.busy) }
                }
            }
        }
    }
}

@Composable
private fun FeedbackCard(item: FeedbackItem, enabled: Boolean, onDone: (String, Boolean) -> Unit, onReply: (String) -> Unit) {
    val address = item.userEmail
    CardContainer {
        val state = if (item.done) stringResource(R.string.admin_done) else null
        Text(listOfNotNull(stringResource(item.category.label), state).joinToString(" · "), style = MaterialTheme.typography.titleMedium)
        SecondaryText(
            listOfNotNull(
                item.username?.takeIf { it.isNotBlank() },
                address ?: stringResource(R.string.admin_deleted_account),
                if (item.betaTester == true) stringResource(R.string.admin_beta) else null,
                formatDateTime(item.createdAt),
            ).joinToString(" · "),
        )
        Text(item.message, style = MaterialTheme.typography.bodyLarge)
        listOfNotNull(item.page, item.userAgent).filter { it.isNotBlank() }.forEach { SecondaryText(it) }
        SecondaryButton(
            stringResource(if (item.done) R.string.admin_reopen else R.string.admin_mark_done),
            { onDone(item.id, !item.done) },
            enabled = enabled,
        )
        if (address != null) SecondaryButton(stringResource(R.string.admin_reply), { onReply(address) }, icon = R.drawable.ic_mail)
    }
}
