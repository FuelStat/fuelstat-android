package org.fuelstat.android.ui.account

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.CodeField
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.ExpandableSection
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PasswordField
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.api.MfaSetup
import org.fuelstat.core.api.disableMfa
import org.fuelstat.core.api.enableMfa
import org.fuelstat.core.api.setupMfa

/** [setup] holds the new secret until the first code confirmed it. */
internal data class TwoFactorUi(val enabled: Boolean, val setup: MfaSetup? = null)

internal class TwoFactorViewModel(private val container: AppContainer) : LoadViewModel<TwoFactorUi>() {
    init {
        load()
    }

    override suspend fun fetch(): TwoFactorUi {
        val enabled = container.account.refresh().mfaEnabled == true
        // Refreshing must not throw away a secret the user is just entering elsewhere.
        return TwoFactorUi(enabled, data.value.data?.setup?.takeIf { !enabled })
    }

    fun startSetup() = act {
        val setup = container.sessions.api().setupMfa()
        updateData { it.copy(setup = setup) }
    }

    fun enable(code: String) = act(UiText(R.string.account_mfa_enabled)) {
        container.sessions.api().enableMfa(code)
        finish(enabled = true)
    }

    fun disable(password: String, code: String) = act(UiText(R.string.account_mfa_disabled)) {
        container.sessions.api().disableMfa(password, code)
        finish(enabled = false)
    }

    fun noAuthenticator() = showError(UiText(R.string.account_mfa_no_app))

    private suspend fun finish(enabled: Boolean) {
        updateData { TwoFactorUi(enabled) }
        // The change is done; a failed reload only leaves an old value in the profile.
        apiResult { container.account.refresh() }
    }
}

@Composable
internal fun TwoFactorScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { TwoFactorViewModel(container) }
    val state by viewModel.data.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    val context = LocalContext.current
    TwoFactorContent(
        state, action,
        onBack = { nav.popBackStack() },
        onRefresh = viewModel::load,
        onCloseMessage = viewModel::closeMessage,
        onSetup = viewModel::startSetup,
        onOpenApp = { url -> if (!context.openAuthenticator(url)) viewModel.noAuthenticator() },
        onCopy = context::copySecret,
        onEnable = viewModel::enable,
        onDisable = viewModel::disable,
    )
}

private fun Context.openAuthenticator(url: String): Boolean {
    val uri = Uri.parse(url)
    // The address comes from the server; nothing but an authenticator link may be started.
    if (uri.scheme != "otpauth") return false
    return try {
        startActivity(Intent(Intent.ACTION_VIEW, uri))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private fun Context.copySecret(secret: String) {
    val clip = ClipData.newPlainText(getString(R.string.account_mfa_secret), secret)
    // Keeps the secret out of the clipboard preview of the system.
    clip.description.extras = PersistableBundle().apply {
        val key = if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE"
        putBoolean(key, true)
    }
    getSystemService<ClipboardManager>()?.setPrimaryClip(clip)
}

@Composable
internal fun TwoFactorContent(
    state: LoadState<TwoFactorUi>,
    action: ActionState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCloseMessage: () -> Unit,
    onSetup: () -> Unit,
    onOpenApp: (String) -> Unit,
    onCopy: (String) -> Unit,
    onEnable: (String) -> Unit,
    onDisable: (password: String, code: String) -> Unit,
) {
    ColumnScreen(
        stringResource(R.string.account_mfa_title), onBack, action, onCloseMessage,
        refreshing = state.loading && state.data != null, onRefresh = onRefresh,
    ) {
        LoadedContent(state, onRefresh, rows = 2) { ui ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                when {
                    ui.enabled -> DisableMfa(action, onDisable)
                    ui.setup != null -> SetupMfa(ui.setup, action, onOpenApp, onCopy, onEnable)
                    else -> {
                        SecondaryText(stringResource(R.string.account_mfa_intro))
                        PrimaryButton(stringResource(R.string.account_mfa_start), onSetup, busy = action.busy)
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupMfa(
    setup: MfaSetup,
    action: ActionState,
    onOpenApp: (String) -> Unit,
    onCopy: (String) -> Unit,
    onEnable: (String) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    CardContainer {
        SectionHeader(stringResource(R.string.account_mfa_step_app))
        SecondaryText(stringResource(R.string.account_mfa_step_app_text))
        SecondaryButton(stringResource(R.string.account_mfa_open_app), { onOpenApp(setup.otpauthUrl) }, icon = R.drawable.ic_open_in_new)
        SecondaryText(stringResource(R.string.account_mfa_secret))
        SelectionContainer {
            Text(
                setup.secret.chunked(4).joinToString(" "),
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
            )
        }
        SecondaryButton(stringResource(R.string.account_mfa_copy), { onCopy(setup.secret) }, icon = R.drawable.ic_content_copy)
        ExpandableSection(stringResource(R.string.account_mfa_qr), supporting = stringResource(R.string.account_mfa_qr_text)) {
            val qr = remember(setup.otpauthUrl) { qrBitmap(setup.otpauthUrl) }
            if (qr != null) {
                Image(
                    qr.asImageBitmap(),
                    stringResource(R.string.account_mfa_qr_description),
                    // Always black on white, dark mode included, otherwise many scanners fail.
                    Modifier.align(Alignment.CenterHorizontally).size(220.dp).background(Color.White),
                    filterQuality = FilterQuality.None,
                )
            }
        }
    }
    CardContainer {
        SectionHeader(stringResource(R.string.account_mfa_step_code))
        CodeField(stringResource(R.string.account_mfa_code), code, { code = it }, enabled = !action.busy)
        PrimaryButton(
            stringResource(R.string.account_mfa_enable),
            {
                onEnable(code)
                // Every code is valid once, so a second try needs a new one anyway.
                code = ""
            },
            busy = action.busy, enabled = code.length == 6 || action.busy,
        )
    }
}

@Composable
private fun DisableMfa(action: ActionState, onDisable: (String, String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    MessageBanner(MessageType.SUCCESS, stringResource(R.string.account_mfa_is_on))
    CardContainer {
        SectionHeader(stringResource(R.string.account_mfa_disable))
        SecondaryText(stringResource(R.string.account_mfa_disable_text))
        PasswordField(stringResource(R.string.account_password_current), password, { password = it })
        CodeField(stringResource(R.string.account_mfa_code), code, { code = it }, enabled = !action.busy)
        DestructiveButton(
            stringResource(R.string.account_mfa_disable), { ask = true },
            enabled = password.isNotEmpty() && code.length == 6 && !action.busy, icon = null,
        )
    }
    if (ask) {
        ConfirmDialog(
            title = stringResource(R.string.account_mfa_disable_title),
            text = stringResource(R.string.account_mfa_disable_confirm),
            confirmLabel = stringResource(R.string.account_mfa_disable),
            onConfirm = {
                ask = false
                onDisable(password, code)
                code = ""
            },
            onDismiss = { ask = false },
            destructive = true,
        )
    }
}

/** One pixel per module including the quiet zone; the image is scaled without smoothing. */
internal fun qrBitmap(content: String): Bitmap? = try {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 4))
    val pixels = IntArray(matrix.width * matrix.height) { index ->
        if (matrix[index % matrix.width, index / matrix.width]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    }
    Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
} catch (_: WriterException) {
    null
}
