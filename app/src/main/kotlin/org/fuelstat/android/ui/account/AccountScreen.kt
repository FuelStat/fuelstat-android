package org.fuelstat.android.ui.account

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil3.SingletonImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.PhotoUpload
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.nav.DeleteAccountRoute
import org.fuelstat.android.ui.rememberPhotoPicker
import org.fuelstat.core.api.Change
import org.fuelstat.core.api.User
import org.fuelstat.core.api.resendVerification
import org.fuelstat.core.api.updateUser
import org.fuelstat.core.api.uploadProfileImage
import org.fuelstat.core.formatDate
import java.io.IOException

internal class AccountViewModel(private val container: AppContainer) : LoadViewModel<User>() {
    init {
        load()
    }

    override suspend fun fetch(): User = container.account.refresh()

    /** Sends only what changed; an emptied user name is removed. */
    fun save(username: String, email: String) {
        val user = data.value.data ?: return
        val newName = username.trim().ifEmpty { null }
        val newEmail = email.trim()
        val nameChange = Change(newName).takeIf { newName != user.username?.ifBlank { null } }
        val emailChange = newEmail.takeIf { !it.equals(user.email, ignoreCase = true) }
        if (nameChange == null && emailChange == null) return
        act(UiText(R.string.account_saved)) {
            container.sessions.api().updateUser(user.id, email = emailChange, username = nameChange)
            reload()
        }
    }

    fun setPhoto(context: Context, uri: Uri) {
        val user = data.value.data ?: return
        val resolver = context.applicationContext.contentResolver
        act(UiText(R.string.account_photo_saved)) {
            val photo = try {
                PhotoUpload.prepare(resolver, uri, "profil")
            } catch (_: IOException) {
                return@act showError(UiText(R.string.account_error_photo))
            }
            val api = container.sessions.api()
            val media = api.uploadProfileImage(photo.fileName, photo.contentType, photo.bytes)
            api.updateUser(user.id, profileImageUrl = Change(media.url))
            reload()
        }
    }

    fun removePhoto() {
        val user = data.value.data ?: return
        act(UiText(R.string.account_photo_removed)) {
            container.sessions.api().updateUser(user.id, profileImageUrl = Change(null))
            reload()
        }
    }

    fun resendMail() = act(UiText(R.string.account_mail_sent)) { container.sessions.api().resendVerification() }

    fun photoUrl(user: User): String? = container.photoUrl(user)

    private suspend fun reload() {
        val user = container.account.refresh()
        updateData { user }
    }
}

/** Photos of the account must not stay on the device after signing out. */
internal suspend fun AppContainer.clearImageCache() = withContext(Dispatchers.IO) {
    val loader = SingletonImageLoader.get(application)
    loader.memoryCache?.clear()
    loader.diskCache?.clear()
}

internal suspend fun AppContainer.signOutAndClear() {
    sessions.signOut()
    clearImageCache()
}

@Composable
internal fun AccountScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { AccountViewModel(container) }
    val state by viewModel.data.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pickPhoto = rememberPhotoPicker { viewModel.setPhoto(context, it) }
    AccountContent(
        state, action, state.data?.let(viewModel::photoUrl),
        onBack = { nav.popBackStack() },
        onRefresh = viewModel::load,
        onCloseMessage = viewModel::closeMessage,
        onSave = viewModel::save,
        onPickPhoto = pickPhoto,
        onRemovePhoto = viewModel::removePhoto,
        onResend = viewModel::resendMail,
        onDelete = { nav.navigate(DeleteAccountRoute) },
    )
}

@Composable
internal fun AccountContent(
    state: LoadState<User>,
    action: ActionState,
    photoUrl: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCloseMessage: () -> Unit,
    onSave: (username: String, email: String) -> Unit,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onResend: () -> Unit,
    onDelete: () -> Unit,
) {
    var askRemove by rememberSaveable { mutableStateOf(false) }
    ColumnScreen(
        stringResource(R.string.account_title), onBack, action, onCloseMessage,
        refreshing = state.loading && state.data != null, onRefresh = onRefresh,
    ) {
        LoadedContent(state, onRefresh) { user ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                MailStatus(user, action.busy, onResend)
                CardContainer {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(photoUrl, 80.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            SecondaryButton(
                                stringResource(if (photoUrl == null) R.string.account_photo_add else R.string.account_photo_change),
                                onPickPhoto,
                                enabled = !action.busy,
                            )
                            if (photoUrl != null) {
                                SecondaryButton(
                                    stringResource(R.string.account_photo_remove), { askRemove = true }, enabled = !action.busy,
                                )
                            }
                        }
                    }
                }
                CardContainer {
                    // Starts again from the saved values after a change was stored.
                    var username by rememberSaveable(user.username) { mutableStateOf(user.username.orEmpty()) }
                    var email by rememberSaveable(user.email, user.pendingEmail) { mutableStateOf(user.email) }
                    LabeledTextField(
                        stringResource(R.string.account_username), username, { username = it },
                        hint = stringResource(R.string.account_username_hint),
                        contentType = ContentType.Username,
                    )
                    LabeledTextField(
                        stringResource(R.string.account_email), email, { email = it },
                        hint = stringResource(R.string.account_email_hint),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                        contentType = ContentType.EmailAddress,
                    )
                    val changed = username.trim() != user.username.orEmpty() || !email.trim().equals(user.email, ignoreCase = true)
                    PrimaryButton(
                        stringResource(R.string.account_save), { onSave(username, email) },
                        busy = action.busy, enabled = changed && email.isNotBlank(),
                    )
                }
                if (user.createdAt != null) SecondaryText(stringResource(R.string.account_since, formatDate(user.createdAt)))
                SettingsGroup {
                    NavigationRow(
                        stringResource(R.string.account_delete_title), onDelete,
                        icon = R.drawable.ic_delete, destructive = true,
                    )
                }
            }
        }
    }
    if (askRemove) {
        ConfirmDialog(
            title = stringResource(R.string.account_photo_remove_title),
            text = stringResource(R.string.account_photo_remove_text),
            confirmLabel = stringResource(R.string.account_remove),
            onConfirm = {
                askRemove = false
                onRemovePhoto()
            },
            onDismiss = { askRemove = false },
            destructive = true,
        )
    }
}

@Composable
private fun MailStatus(user: User, busy: Boolean, onResend: () -> Unit) {
    val pending = user.pendingEmail
    val text = when {
        pending != null -> stringResource(R.string.account_email_pending, pending, user.email)
        user.emailVerified == false -> stringResource(R.string.account_email_confirm, user.email)
        else -> return
    }
    MessageBanner(
        MessageType.WARNING, text,
        actionLabel = stringResource(R.string.account_mail_resend),
        onAction = { if (!busy) onResend() },
    )
}
