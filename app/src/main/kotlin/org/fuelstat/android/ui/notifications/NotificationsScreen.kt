package org.fuelstat.android.ui.notifications

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.DropdownField
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FormMaxWidth
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.SwitchRow
import org.fuelstat.android.reminders.ReminderNotifications
import org.fuelstat.android.ui.nav.MailSettingsRoute
import org.fuelstat.core.api.NotificationChannels
import org.fuelstat.core.api.NotificationPreferences

private data class Occasion(val key: String, val title: Int, val text: Int)

/** Occasions of the API in the order of the web page; others are left alone. */
private val Occasions = listOf(
    Occasion(NotificationPreferences.REMINDERS, R.string.notify_occasion_due, R.string.notify_occasion_due_text),
    Occasion(NotificationPreferences.ODOMETER, R.string.notify_odometer_title, R.string.notify_occasion_odometer_text),
    Occasion(NotificationPreferences.REPORT, R.string.notify_occasion_report, R.string.notify_occasion_report_text),
    Occasion(NotificationPreferences.INACTIVE, R.string.notify_occasion_inactive, R.string.notify_occasion_inactive_text),
)

private val LeadDays = listOf(1, 3, 7, 14, 30, 60, 90)

/** Everything the content can trigger. */
internal data class NotificationsActions(
    val onBack: () -> Unit = {},
    val onReload: () -> Unit = {},
    val onChannels: (String, NotificationChannels) -> Unit = { _, _ -> },
    val onServerLeadDays: (Int) -> Unit = {},
    val onDeviceReminders: (Boolean) -> Unit = {},
    val onDeviceLeadDays: (Int) -> Unit = {},
    val onSystemSettings: () -> Unit = {},
    val onMailSettings: () -> Unit = {},
    val onCloseError: () -> Unit = {},
)

@Composable
internal fun NotificationsScreen(container: AppContainer, nav: NavController) {
    val model = viewModel { NotificationsViewModel(container) }
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var explain by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Refused: the switch goes on anyway, the banner then leads to the system settings
        model.setBlocked(!granted)
        model.setDeviceReminders(true)
    }
    LifecycleResumeEffect(Unit) {
        model.setBlocked(!ReminderNotifications.allowed(context))
        model.load()
        onPauseOrDispose {}
    }

    NotificationsContent(
        state,
        NotificationsActions(
            onBack = { nav.popBackStack() },
            onReload = model::load,
            onChannels = model::setChannels,
            onServerLeadDays = model::setServerLeadDays,
            onDeviceReminders = { on ->
                if (on && !ReminderNotifications.permissionGranted(context)) explain = true else model.setDeviceReminders(on)
            },
            onDeviceLeadDays = model::setDeviceLeadDays,
            onSystemSettings = { openNotificationSettings(context) },
            onMailSettings = { nav.navigate(MailSettingsRoute) },
            onCloseError = model::clearError,
        ),
    )
    if (explain) {
        ConfirmDialog(
            title = stringResource(R.string.notify_permission_title),
            text = stringResource(R.string.notify_permission_text),
            confirmLabel = stringResource(R.string.notify_permission_confirm),
            onConfirm = {
                explain = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) request.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            onDismiss = { explain = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotificationsContent(state: NotificationsState, actions: NotificationsActions) {
    DetailScaffold(stringResource(R.string.notify_title), actions.onBack) { padding ->
        PullToRefreshBox(
            isRefreshing = state.preferences.loading && state.preferences.data != null,
            onRefresh = actions.onReload,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = FormMaxWidth).fillMaxWidth().padding(Spacing.screen),
                    verticalArrangement = Arrangement.spacedBy(Spacing.l),
                ) {
                    state.error?.let { MessageBanner(MessageType.ERROR, it.resolve(), onClose = actions.onCloseError) }
                    DeviceSection(state, actions)
                    val preferences = state.preferences.data
                    val error = state.preferences.error
                    when {
                        preferences != null -> {
                            if (error != null) {
                                MessageBanner(
                                    MessageType.WARNING, error.resolve(),
                                    actionLabel = stringResource(R.string.retry), onAction = actions.onReload,
                                )
                            }
                            AccountSection(preferences, actions)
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
private fun DeviceSection(state: NotificationsState, actions: NotificationsActions) {
    val device = state.device
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        SettingsGroup(
            title = stringResource(R.string.notify_device_title),
            footer = if (device.enabled && state.coveredByPush) stringResource(R.string.notify_device_push) else null,
        ) {
            SwitchRow(
                stringResource(R.string.notify_device_switch), device.enabled, actions.onDeviceReminders,
                supporting = stringResource(R.string.notify_device_text), icon = R.drawable.ic_smartphone,
            )
            if (device.enabled) {
                LeadDaysField(device.leadDays, actions.onDeviceLeadDays)
                RowDivider()
                NavigationRow(
                    stringResource(R.string.notify_system_settings), actions.onSystemSettings,
                    icon = R.drawable.ic_settings, supporting = stringResource(R.string.notify_system_settings_text),
                    trailingIcon = R.drawable.ic_open_in_new,
                )
            }
        }
        if (device.enabled && state.blocked) {
            MessageBanner(
                MessageType.WARNING, stringResource(R.string.notify_blocked),
                actionLabel = stringResource(R.string.notify_blocked_action), onAction = actions.onSystemSettings,
            )
        }
    }
}

@Composable
private fun AccountSection(preferences: NotificationPreferences, actions: NotificationsActions) {
    Occasions.forEach { occasion ->
        val channels = preferences.occasions[occasion.key] ?: return@forEach
        SettingsGroup(title = stringResource(occasion.title), footer = stringResource(occasion.text)) {
            SwitchRow(
                stringResource(R.string.notify_channel_email), channels.email,
                { actions.onChannels(occasion.key, channels.copy(email = it)) },
                icon = R.drawable.ic_mail,
                // Switching off must stay possible when the mail server is gone
                enabled = preferences.emailAvailable || channels.email,
            )
            if (preferences.pushAvailable) {
                RowDivider()
                SwitchRow(
                    stringResource(R.string.notify_channel_push), channels.push,
                    { actions.onChannels(occasion.key, channels.copy(push = it)) },
                    icon = R.drawable.ic_notifications,
                )
            }
            if (occasion.key == NotificationPreferences.REMINDERS) LeadDaysField(preferences.reminderDays, actions.onServerLeadDays)
        }
    }
    if (preferences.pushAvailable && preferences.pushDevices == 0) {
        MessageBanner(MessageType.INFO, stringResource(R.string.notify_push_no_device))
    }
    SettingsGroup(footer = if (preferences.emailAvailable) null else stringResource(R.string.notify_email_unavailable)) {
        NavigationRow(
            stringResource(R.string.notify_mail_title), actions.onMailSettings,
            icon = R.drawable.ic_mail, supporting = stringResource(R.string.notify_mail_row_text),
        )
    }
}

@Composable
private fun LeadDaysField(days: Int, onSelect: (Int) -> Unit) {
    DropdownField(
        label = stringResource(R.string.notify_lead),
        // The web app allows every number, so the current one may be missing in the list
        options = (LeadDays + days).distinct().sorted(),
        selected = days,
        onSelect = onSelect,
        optionLabel = { pluralStringResource(R.plurals.notify_lead_days, it, it) },
        modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.xs),
    )
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Some devices lack this page; there is nothing better to open
    }
}
