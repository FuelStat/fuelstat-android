package org.fuelstat.android.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.DropdownField
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.ExpandableSection
import org.fuelstat.android.design.FormMaxWidth
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PasswordField
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.SwitchRow
import org.fuelstat.core.api.MailSettings
import org.fuelstat.core.formatDateTime

/** Ports the API accepts, the usual one first. */
private val Ports = listOf(587, 465, 25, 2525)
private val Securities = listOf("starttls", "tls", "none")

internal data class MailSettingsActions(
    val onBack: () -> Unit = {},
    val onReload: () -> Unit = {},
    val onEdit: (MailForm) -> Unit = {},
    val onSave: () -> Unit = {},
    val onTest: () -> Unit = {},
    val onReminders: () -> Unit = {},
    val onReport: () -> Unit = {},
    val onCloseMessage: () -> Unit = {},
)

@Composable
internal fun MailSettingsScreen(container: AppContainer, nav: NavController) {
    val model = viewModel { MailSettingsViewModel(container, createSavedStateHandle()) }
    val state by model.state.collectAsStateWithLifecycle()
    MailSettingsContent(
        state,
        MailSettingsActions(
            onBack = { nav.popBackStack() },
            onReload = { model.load() },
            onEdit = model::edit,
            onSave = model::save,
            onTest = model::sendTest,
            onReminders = model::sendReminders,
            onReport = model::sendReport,
            onCloseMessage = { model.clearMessage() },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MailSettingsContent(state: MailSettingsState, actions: MailSettingsActions) {
    DetailScaffold(stringResource(R.string.notify_mail_title), actions.onBack) { padding ->
        PullToRefreshBox(
            isRefreshing = state.settings.loading && state.settings.data != null,
            onRefresh = actions.onReload,
            modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
        ) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = FormMaxWidth).fillMaxWidth().padding(Spacing.screen),
                    verticalArrangement = Arrangement.spacedBy(Spacing.l),
                ) {
                    val settings = state.settings.data
                    val error = state.settings.error
                    when {
                        settings != null -> {
                            if (error != null) {
                                MessageBanner(
                                    MessageType.WARNING, error.resolve(),
                                    actionLabel = stringResource(R.string.retry), onAction = actions.onReload,
                                )
                            }
                            settings.lastError?.takeIf { it.isNotBlank() }?.let {
                                MessageBanner(MessageType.WARNING, stringResource(R.string.notify_mail_last_error, it))
                            }
                            ServerCard(settings)
                            ServerForm(state, settings, actions)
                            TryOut(state, settings, actions)
                        }
                        error != null -> ErrorState(error.resolve(), actions.onReload)
                        else -> SkeletonList(rows = 4)
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerCard(settings: MailSettings) {
    val own = settings.smtpHost
    CardContainer {
        SecondaryText(stringResource(R.string.notify_mail_server))
        Text(
            stringResource(
                when {
                    own != null -> R.string.notify_mail_server_own
                    settings.defaultAvailable -> R.string.notify_mail_server_default
                    else -> R.string.notify_mail_server_none
                },
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        val from = settings.defaultFrom
        SecondaryText(
            when {
                own != null -> own
                !settings.defaultAvailable -> stringResource(R.string.notify_mail_server_none_text)
                from != null -> stringResource(R.string.notify_mail_server_default_from, from)
                else -> stringResource(R.string.notify_mail_server_default_text)
            },
        )
    }
}

@Composable
private fun ServerForm(state: MailSettingsState, settings: MailSettings, actions: MailSettingsActions) {
    if (settings.defaultAvailable && settings.smtpHost == null) {
        // Nobody has to enter anything here, so the form stays out of the way
        ExpandableSection(
            stringResource(R.string.notify_mail_own),
            supporting = stringResource(R.string.notify_mail_own_optional),
            initiallyExpanded = state.form != MailForm.of(settings),
        ) { ServerFields(state, settings, actions) }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            SectionHeader(stringResource(R.string.notify_mail_own))
            if (settings.defaultAvailable) SecondaryText(stringResource(R.string.notify_mail_own_back))
            ServerFields(state, settings, actions)
        }
    }
}

@Suppress("UnusedReceiverParameter")
@Composable
private fun ColumnScope.ServerFields(state: MailSettingsState, settings: MailSettings, actions: MailSettingsActions) {
    val form = state.form
    val email = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next)
    fun fieldError(name: String) = state.fieldError?.takeIf { it.first == name }?.second
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        SecondaryText(stringResource(R.string.notify_mail_own_text))
        LabeledTextField(
            stringResource(R.string.notify_mail_host), form.host, { actions.onEdit(form.copy(host = it)) },
            error = fieldError(MailSettingsViewModel.HOST)?.resolve(), hint = stringResource(R.string.notify_mail_host_hint),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        )
        DropdownField(
            stringResource(R.string.notify_mail_port), Ports, form.port, { actions.onEdit(form.copy(port = it)) }, { it.toString() },
            error = fieldError(MailSettingsViewModel.PORT)?.resolve(),
        )
        DropdownField(
            stringResource(R.string.notify_mail_security), Securities, form.security, { actions.onEdit(form.copy(security = it)) },
            {
                when (it) {
                    "tls" -> stringResource(R.string.notify_mail_security_tls)
                    "none" -> stringResource(R.string.notify_mail_security_none)
                    else -> stringResource(R.string.notify_mail_security_starttls)
                }
            },
        )
        LabeledTextField(
            stringResource(R.string.notify_mail_user), form.user, { actions.onEdit(form.copy(user = it)) },
            hint = stringResource(R.string.notify_mail_user_hint), keyboardOptions = email,
        )
        PasswordField(
            stringResource(R.string.login_password), form.password, { actions.onEdit(form.copy(password = it)) },
            hint = stringResource(if (settings.hasPassword) R.string.notify_mail_password_kept else R.string.notify_mail_password_hint),
            enabled = !form.clearPassword, imeAction = ImeAction.Next,
        )
        if (settings.hasPassword) {
            SwitchRow(
                stringResource(R.string.notify_mail_password_clear), form.clearPassword,
                { actions.onEdit(form.copy(clearPassword = it, password = "")) },
            )
        }
        LabeledTextField(
            stringResource(R.string.notify_mail_from), form.from, { actions.onEdit(form.copy(from = it)) },
            error = fieldError(MailSettingsViewModel.FROM)?.resolve(), hint = stringResource(R.string.notify_mail_from_hint),
            keyboardOptions = email,
        )
        LabeledTextField(
            stringResource(R.string.notify_mail_to), form.to, { actions.onEdit(form.copy(to = it)) },
            error = fieldError(MailSettingsViewModel.TO)?.resolve(), hint = stringResource(R.string.notify_mail_to_hint),
            keyboardOptions = email.copy(imeAction = ImeAction.Done),
        )
        PrimaryButton(
            stringResource(R.string.notify_mail_save), actions.onSave,
            busy = state.running == MailAction.SAVE, enabled = state.running == null,
        )
        // Next to the button: the top of the screen may be out of sight here
        state.message?.takeIf { it.action == MailAction.SAVE }?.let {
            MessageBanner(it.type, it.text.resolve(), onClose = actions.onCloseMessage)
        }
    }
}

@Composable
private fun TryOut(state: MailSettingsState, settings: MailSettings, actions: MailSettingsActions) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        SectionHeader(stringResource(R.string.notify_mail_now))
        val enabled = state.canSend && state.running == null
        SecondaryButton(stringResource(R.string.notify_mail_test), actions.onTest, enabled = enabled, icon = R.drawable.ic_mail)
        SecondaryButton(stringResource(R.string.notify_mail_reminders), actions.onReminders, enabled = enabled, icon = R.drawable.ic_calendar_month)
        SecondaryButton(stringResource(R.string.notify_mail_report), actions.onReport, enabled = enabled, icon = R.drawable.ic_bar_chart)
        state.message?.takeIf { it.action != MailAction.SAVE }?.let {
            MessageBanner(it.type, it.text.resolve(), onClose = actions.onCloseMessage)
        }
        if (!state.canSend) SecondaryText(stringResource(R.string.notify_error_not_configured))
        settings.lastSentAt?.let { SecondaryText(stringResource(R.string.notify_mail_last_sent, formatDateTime(it))) }
    }
}
