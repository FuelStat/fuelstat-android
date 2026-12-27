package org.fuelstat.android.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.BuildConfig
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionState
import org.fuelstat.android.data.ThemeMode
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.SkeletonBlock
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.lock.lockSettings
import org.fuelstat.android.ui.ApiPhoto
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.nav.AboutRoute
import org.fuelstat.android.ui.nav.AccountRoute
import org.fuelstat.android.ui.nav.AdminFeedbackRoute
import org.fuelstat.android.ui.nav.AdminRoute
import org.fuelstat.android.ui.nav.AppLockRoute
import org.fuelstat.android.ui.nav.AppearanceRoute
import org.fuelstat.android.ui.nav.CategoriesRoute
import org.fuelstat.android.ui.nav.DevicesRoute
import org.fuelstat.android.ui.nav.ExportRoute
import org.fuelstat.android.ui.nav.FeedbackRoute
import org.fuelstat.android.ui.nav.ImportRoute
import org.fuelstat.android.ui.nav.InvitationsRoute
import org.fuelstat.android.ui.nav.MailSettingsRoute
import org.fuelstat.android.ui.nav.NotificationsRoute
import org.fuelstat.android.ui.nav.PasskeysRoute
import org.fuelstat.android.ui.nav.PasswordRoute
import org.fuelstat.android.ui.nav.PlanRoute
import org.fuelstat.android.ui.nav.ReleaseNotesRoute
import org.fuelstat.android.ui.nav.TwoFactorRoute
import org.fuelstat.android.ui.nav.VehicleFormRoute
import org.fuelstat.android.ui.nav.VehiclesRoute
import org.fuelstat.android.ui.offline.signOutWarning
import org.fuelstat.core.ServerAddress
import org.fuelstat.core.api.User
import org.fuelstat.core.api.Vehicle

internal data class ProfileUi(
    val user: User? = null,
    val photoUrl: String? = null,
    val refreshing: Boolean = false,
    val error: UiText? = null,
    val vehicleCount: Int? = null,
    /** Vehicle chosen in the switcher; export and import belong to it. */
    val vehicle: Vehicle? = null,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val lockEnabled: Boolean = false,
    val server: String = "",
    val version: String = "",
    val whatsNew: Boolean = false,
)

internal class ProfileViewModel(private val container: AppContainer) : LoadViewModel<User>() {
    private val device = combine(
        container.settings.themeMode,
        container.settings.lockSettings,
        whatsNewFlow(container),
        container.sessions.sessionState,
    ) { theme, lock, whatsNew, session ->
        ProfileUi(
            theme = theme,
            lockEnabled = lock.enabled,
            whatsNew = whatsNew,
            server = (session as? SessionState.SignedIn)?.session?.apiBaseUrl?.let(ServerAddress::displayName).orEmpty(),
            version = BuildConfig.VERSION_NAME,
        )
    }

    val ui: StateFlow<ProfileUi> = combine(
        device, container.account.user, data, container.vehicles.vehicles, container.vehicles.selected,
    ) { device, user, load, vehicles, selected ->
        device.copy(
            user = user,
            photoUrl = container.photoUrl(user),
            refreshing = load.loading && user != null,
            error = load.error,
            vehicleCount = vehicles?.count { !it.isArchived },
            vehicle = selected,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUi(version = BuildConfig.VERSION_NAME))

    init {
        load()
        // An accepted invitation or a new vehicle changes the rows here.
        viewModelScope.launch { container.changes.version.drop(1).collect { load() } }
    }

    override suspend fun fetch(): User {
        val user = container.account.refresh()
        container.vehicles.loadIfNeeded()
        return user
    }

    fun signOut() {
        // Not in the scope of this screen, which ends with the session.
        container.scope.launch { container.signOutAndClear() }
    }

    fun dismissWhatsNew() {
        container.scope.launch { container.markReleaseNotesSeen() }
    }
}

/** Absolute, signed address of the profile photo. */
internal fun AppContainer.photoUrl(user: User?): String? =
    user?.profileImageUrl?.takeIf { it.isNotBlank() }?.let { runCatching { sessions.api().resolveUrl(it) }.getOrNull() }

@Composable
internal fun ProfileScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { ProfileViewModel(container) }
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    ProfileContent(
        ui = ui,
        onRefresh = viewModel::load,
        onOpen = { nav.navigate(it) },
        onSignOut = viewModel::signOut,
        onDismissWhatsNew = viewModel::dismissWhatsNew,
        pendingCount = container.outbox::pendingCount,
    )
}

@Composable
internal fun ProfileContent(
    ui: ProfileUi,
    onRefresh: () -> Unit,
    onOpen: (Any) -> Unit,
    onSignOut: () -> Unit,
    onDismissWhatsNew: () -> Unit,
    pendingCount: suspend () -> Int = { 0 },
) {
    var askSignOut by rememberSaveable { mutableStateOf(false) }
    ColumnScreen(stringResource(R.string.nav_profile), onBack = null, refreshing = ui.refreshing, onRefresh = onRefresh) {
        if (ui.whatsNew) {
            MessageBanner(
                MessageType.INFO,
                stringResource(R.string.account_whats_new, ui.version),
                onClose = onDismissWhatsNew,
                actionLabel = stringResource(R.string.account_whats_new_action),
                onAction = { onOpen(ReleaseNotesRoute) },
            )
        }
        ui.error?.let {
            MessageBanner(MessageType.ERROR, it.resolve(), actionLabel = stringResource(R.string.retry), onAction = onRefresh)
        }
        AccountGroup(ui, onOpen)
        VehicleGroups(ui, onOpen)
        SettingsGroup(title = stringResource(R.string.account_group_notifications)) {
            NavigationRow(
                stringResource(R.string.account_row_reminders), { onOpen(NotificationsRoute) }, icon = R.drawable.ic_notifications,
            )
            NavigationRow(stringResource(R.string.account_row_mail), { onOpen(MailSettingsRoute) }, icon = R.drawable.ic_mail)
        }
        SettingsGroup(
            title = stringResource(R.string.account_group_about),
            footer = stringResource(R.string.account_version_footer, ui.version, ui.server),
        ) {
            NavigationRow(stringResource(R.string.account_news_title), { onOpen(ReleaseNotesRoute) }, icon = R.drawable.ic_newspaper)
            NavigationRow(stringResource(R.string.account_feedback_title), { onOpen(FeedbackRoute) }, icon = R.drawable.ic_feedback)
            NavigationRow(stringResource(R.string.account_about_title), { onOpen(AboutRoute) }, icon = R.drawable.ic_gavel)
        }
        SettingsGroup(title = stringResource(R.string.account_group_appearance)) {
            NavigationRow(
                stringResource(R.string.account_appearance_row),
                { onOpen(AppearanceRoute) },
                icon = R.drawable.ic_dark_mode,
                supporting = stringResource(ui.theme.label),
            )
        }
        if (ui.user?.isAdmin == true) {
            SettingsGroup(title = stringResource(R.string.account_group_admin)) {
                NavigationRow(
                    stringResource(R.string.admin_title), { onOpen(AdminRoute) }, icon = R.drawable.ic_admin_panel_settings,
                )
                NavigationRow(
                    stringResource(R.string.admin_feedback_title), { onOpen(AdminFeedbackRoute) }, icon = R.drawable.ic_inbox,
                )
            }
        }
        DestructiveButton(stringResource(R.string.profile_logout), { askSignOut = true }, icon = R.drawable.ic_logout)
    }
    SignOutDialog(
        askSignOut, pendingCount,
        onConfirm = {
            askSignOut = false
            onSignOut()
        },
        onDismiss = { askSignOut = false },
    )
}

/** Asks before signing out and names the entries that would be lost; also used by the lock screen. */
@Composable
internal fun SignOutDialog(visible: Boolean, pendingCount: suspend () -> Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val pending = pendingWhen(visible, pendingCount) ?: return
    val warning = signOutWarning(pending)
    ConfirmDialog(
        title = stringResource(R.string.profile_logout_confirm_title),
        text = listOfNotNull(warning, stringResource(R.string.profile_logout_confirm_text)).joinToString("\n\n"),
        confirmLabel = stringResource(R.string.profile_logout),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = warning != null,
    )
}

@Composable
private fun AccountGroup(ui: ProfileUi, onOpen: (Any) -> Unit) {
    val user = ui.user
    SettingsGroup(title = stringResource(R.string.account_group_account)) {
        if (user == null) {
            SkeletonBlock(Modifier.padding(Spacing.m))
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onOpen(AccountRoute) }
                    .semantics(mergeDescendants = true) {}
                    .heightIn(min = 72.dp)
                    .padding(horizontal = Spacing.m, vertical = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(ui.photoUrl, 56.dp)
                Column(Modifier.weight(1f)) {
                    Text(user.displayName, style = MaterialTheme.typography.titleMedium)
                    if (user.displayName != user.email) SecondaryText(user.email)
                    if (user.emailVerified == false) SecondaryText(stringResource(R.string.account_email_unverified))
                }
                Icon(painterResource(R.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        NavigationRow(stringResource(R.string.account_password_title), { onOpen(PasswordRoute) }, icon = R.drawable.ic_key)
        NavigationRow(
            stringResource(R.string.account_mfa_title),
            { onOpen(TwoFactorRoute) },
            icon = R.drawable.ic_shield,
            supporting = user?.mfaEnabled?.let { onOff(it) },
        )
        NavigationRow(stringResource(R.string.account_passkeys_title), { onOpen(PasskeysRoute) }, icon = R.drawable.ic_passkey)
        NavigationRow(stringResource(R.string.account_devices_title), { onOpen(DevicesRoute) }, icon = R.drawable.ic_devices)
        NavigationRow(
            stringResource(R.string.account_lock_row),
            { onOpen(AppLockRoute) },
            icon = R.drawable.ic_fingerprint,
            supporting = onOff(ui.lockEnabled),
        )
        NavigationRow(
            stringResource(R.string.account_plan_title),
            { onOpen(PlanRoute) },
            icon = R.drawable.ic_star,
            supporting = (user?.effectivePlan ?: user?.plan)?.let { planName(it) },
        )
    }
}

@Composable
private fun VehicleGroups(ui: ProfileUi, onOpen: (Any) -> Unit) {
    val vehicle = ui.vehicle
    SettingsGroup(title = stringResource(R.string.account_group_vehicles)) {
        NavigationRow(
            stringResource(R.string.account_row_vehicles),
            { onOpen(VehiclesRoute) },
            icon = R.drawable.ic_directions_car,
            supporting = ui.vehicleCount?.let { pluralStringResource(R.plurals.account_vehicle_count, it, it) },
        )
        NavigationRow(stringResource(R.string.account_row_vehicle_add), { onOpen(VehicleFormRoute()) }, icon = R.drawable.ic_add)
    }
    SettingsGroup(title = stringResource(R.string.account_group_data)) {
        NavigationRow(stringResource(R.string.account_row_categories), { onOpen(CategoriesRoute) }, icon = R.drawable.ic_category)
        val invitations = ui.user?.pendingInvitations ?: 0
        Box(contentAlignment = Alignment.CenterEnd) {
            NavigationRow(
                stringResource(R.string.account_row_invitations),
                { onOpen(InvitationsRoute) },
                icon = R.drawable.ic_group,
                supporting = if (invitations > 0) {
                    pluralStringResource(R.plurals.account_invitations_open, invitations, invitations)
                } else {
                    null
                },
            )
            // Only for the eye, the text says the same; with a very large font there is no room for it.
            if (invitations > 0 && LocalDensity.current.fontScale < 1.5f) {
                Badge(Modifier.padding(end = 52.dp).size(12.dp), containerColor = MaterialTheme.colorScheme.primary)
            }
        }
        NavigationRow(
            stringResource(R.string.account_row_export),
            { vehicle?.let { onOpen(ExportRoute(it.id)) } },
            icon = R.drawable.ic_download,
            supporting = vehicle?.name ?: stringResource(R.string.account_no_vehicle),
            enabled = vehicle != null,
        )
        NavigationRow(
            stringResource(R.string.account_row_import),
            { vehicle?.let { onOpen(ImportRoute(it.id)) } },
            icon = R.drawable.ic_upload,
            supporting = vehicle?.name ?: stringResource(R.string.account_no_vehicle),
            enabled = vehicle?.canAddEntries == true,
        )
    }
}

@Composable
internal fun onOff(on: Boolean): String = stringResource(if (on) R.string.account_on else R.string.account_off)

/** Round profile photo or a neutral symbol; decorative, the name stands next to it. */
@Composable
internal fun Avatar(url: String?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (url == null) {
            Icon(painterResource(R.drawable.ic_person), null, Modifier.size(size / 2), tint = MaterialTheme.colorScheme.primary)
        } else {
            ApiPhoto(url, Modifier.fillMaxSize())
        }
    }
}
