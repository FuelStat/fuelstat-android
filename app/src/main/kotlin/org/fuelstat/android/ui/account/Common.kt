package org.fuelstat.android.ui.account

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.R
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FormMaxWidth
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.toUiText

// Shared by the account and admin screens.

internal data class ScreenMessage(val type: MessageType, val text: UiText)

/** State of the actions of a screen (save, delete …), next to the loaded data. */
internal data class ActionState(val busy: Boolean = false, val message: ScreenMessage? = null)

/** Text for errors of the account endpoints that come without a message; the general table covers the rest. */
internal fun Throwable.toAccountText(): UiText = when (apiCode) {
    "email_already_exists" -> UiText(R.string.account_error_email_taken)
    "invalid_email" -> UiText(R.string.account_error_email)
    "already_verified" -> UiText(R.string.account_error_already_verified)
    "resend_too_soon" -> UiText(R.string.account_error_resend_too_soon)
    "mail_not_configured", "smtp_failed" -> UiText(R.string.account_error_mail)
    "invalid_profileImageUrl", "invalid_file_type", "invalid_image" -> UiText(R.string.account_error_photo)
    "mfa_already_enabled" -> UiText(R.string.account_error_mfa_on)
    "mfa_not_set_up", "mfa_not_enabled" -> UiText(R.string.account_error_mfa_state)
    "passkeys_not_configured" -> UiText(R.string.account_passkeys_off)
    "too_many_passkeys" -> UiText(R.string.account_error_too_many_passkeys)
    "passkey_exists" -> UiText(R.string.account_error_passkey_exists)
    "invalid_challenge", "invalid_passkey_response" -> UiText(R.string.account_error_passkey)
    else -> toUiText()
}

/** Loads one thing from the API and runs actions on it. Subclasses call [load] in their own `init`. */
internal abstract class LoadViewModel<T> : ViewModel() {
    private val mutableData = MutableStateFlow(LoadState<T>())
    val data: StateFlow<LoadState<T>> = mutableData.asStateFlow()

    private val mutableAction = MutableStateFlow(ActionState())
    val action: StateFlow<ActionState> = mutableAction.asStateFlow()

    private var loading: Job? = null

    protected abstract suspend fun fetch(): T

    fun load() {
        loading?.cancel()
        mutableData.update { it.copy(loading = true, error = null) }
        loading = viewModelScope.launch {
            try {
                val value = fetch()
                mutableData.value = LoadState(value, loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableData.update { it.copy(loading = false, error = e.toAccountText()) }
            }
        }
    }

    protected fun updateData(transform: (T) -> T) = mutableData.update { state -> state.copy(data = state.data?.let(transform)) }

    fun closeMessage() = mutableAction.update { it.copy(message = null) }

    protected fun showError(text: UiText) = mutableAction.update { it.copy(message = ScreenMessage(MessageType.ERROR, text)) }

    /** Runs one action at a time; [success] is shown when it went well. */
    protected fun act(success: UiText? = null, block: suspend () -> Unit) {
        if (mutableAction.value.busy) return
        mutableAction.value = ActionState(busy = true)
        viewModelScope.launch {
            try {
                block()
                // The block may have set an error of its own.
                mutableAction.update { state ->
                    state.copy(busy = false, message = state.message ?: success?.let { ScreenMessage(MessageType.SUCCESS, it) })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableAction.value = ActionState(message = ScreenMessage(MessageType.ERROR, e.toAccountText()))
            }
        }
    }
}

/** Refresh gesture where the screen has something to reload. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Refreshable(refreshing: Boolean, onRefresh: (() -> Unit)?, padding: PaddingValues, content: @Composable () -> Unit) {
    val modifier = Modifier.fillMaxSize().padding(padding)
    if (onRefresh == null) {
        Box(modifier, contentAlignment = Alignment.TopCenter) { content() }
    } else {
        PullToRefreshBox(refreshing, onRefresh, modifier, contentAlignment = Alignment.TopCenter) { content() }
    }
}

/** Detail screen with one scrolling column of readable width and the message of the last action on top. */
@Composable
internal fun ColumnScreen(
    title: String,
    onBack: (() -> Unit)?,
    action: ActionState = ActionState(),
    onCloseMessage: () -> Unit = {},
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    DetailScaffold(title, onBack) { padding ->
        Refreshable(refreshing, onRefresh, padding) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.widthIn(max = FormMaxWidth).fillMaxWidth().padding(Spacing.screen),
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                ) {
                    ActionMessage(action, onCloseMessage)
                    content()
                }
            }
        }
    }
}

@Composable
internal fun ActionMessage(action: ActionState, onClose: () -> Unit) {
    action.message?.let { MessageBanner(it.type, it.text.resolve(), onClose = onClose) }
}

/** Placeholder, error or content. An error while old data is visible becomes a banner above it. */
@Composable
internal fun <T> LoadedContent(state: LoadState<T>, onRetry: () -> Unit, rows: Int = 4, content: @Composable (T) -> Unit) {
    val data = state.data
    when {
        data != null -> {
            state.error?.let { MessageBanner(MessageType.ERROR, it.resolve()) }
            content(data)
        }
        state.error != null -> ErrorState(state.error.resolve(), onRetry, Modifier.fillMaxWidth())
        else -> SkeletonList(rows = rows)
    }
}

/** Row of a single choice list. */
@Composable
internal fun ChoiceRow(title: String, selected: Boolean, onSelect: () -> Unit, enabled: Boolean = true) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 56.dp)
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, enabled = enabled)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

/** Opens a web page in a Custom Tab; false when the device has no browser. */
internal fun Context.openWebPage(url: String): Boolean = try {
    CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, Uri.parse(url))
    true
} catch (_: ActivityNotFoundException) {
    false
}

/**
 * Number of entries that wait for transmission and would be lost, counted when [ask] turns true; null until it is known,
 * so that a dialog never opens without the warning.
 */
@Composable
internal fun pendingWhen(ask: Boolean, count: suspend () -> Int): Int? {
    val pending by produceState<Int?>(null, ask) { value = if (ask) count() else null }
    return pending.takeIf { ask }
}

internal const val PAGE_IMPRINT = "pages/impressum.php"
internal const val PAGE_PRIVACY = "pages/datenschutz.php"
internal const val PAGE_TERMS = "pages/nutzungsbedingungen.php"
internal const val PAGE_NEWS = "pages/neuigkeiten.php"
