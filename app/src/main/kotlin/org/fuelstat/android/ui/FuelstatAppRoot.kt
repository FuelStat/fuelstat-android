package org.fuelstat.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionState
import org.fuelstat.android.design.LoadingState
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.auth.AppUpdateViewModel
import org.fuelstat.android.ui.auth.MailLinkScreen
import org.fuelstat.android.ui.auth.MailLinkViewModel
import org.fuelstat.android.ui.auth.RELEASES_URL
import org.fuelstat.android.ui.auth.SignInRequest
import org.fuelstat.android.ui.auth.SignedOutFlow
import org.fuelstat.android.ui.auth.TermsPrompt
import org.fuelstat.android.ui.auth.UpdateRequiredScreen
import org.fuelstat.android.ui.auth.isMailLink
import org.fuelstat.android.ui.auth.openInBrowser
import org.fuelstat.android.ui.main.MainScreen
import org.fuelstat.core.AppLink

private const val MAIN = "main"

/**
 * Shows the sign-in or the app, depending on the session, and what comes before both: a required app update, a link
 * from a mail and new terms of use.
 *
 * Mail links are taken out of [AppContainer.pendingLink] here; all other links stay there for [MainScreen].
 */
@Composable
fun FuelstatAppRoot(container: AppContainer) {
    val state by container.sessions.sessionState.collectAsStateWithLifecycle()
    val pendingLink by container.pendingLink.collectAsStateWithLifecycle()
    val user by container.account.user.collectAsStateWithLifecycle()
    val updates = viewModel { AppUpdateViewModel(container) }
    val update by updates.uiState.collectAsStateWithLifecycle()

    var mailLink by rememberSaveable { mutableStateOf<String?>(null) }
    // Opening the same link a second time must start again instead of showing the old result.
    var mailLinkCount by rememberSaveable { mutableIntStateOf(0) }
    var signInRequest by remember { mutableStateOf<SignInRequest?>(null) }
    val openMailLink: (String) -> Unit = {
        mailLink = it
        mailLinkCount++
    }
    LaunchedEffect(pendingLink) {
        val link = pendingLink ?: return@LaunchedEffect
        if (AppLink.parse(link)?.isMailLink != true) return@LaunchedEffect
        container.pendingLink.value = null
        openMailLink(link)
    }

    // Keeps the place in the app while a page above replaces it, but not beyond the session.
    val places = rememberSaveableStateHolder()
    LaunchedEffect(state) { if (state is SessionState.SignedOut) places.removeState(MAIN) }

    Surface(color = MaterialTheme.colorScheme.background) {
        val current = state
        val link = mailLink?.let(AppLink::parse)
        val terms = user?.terms?.takeIf { it.required && it.version != null }
        when {
            current is SessionState.SignedIn && update.required -> UpdateRequiredScreen(update, updates)
            link != null -> MailLinkScreen(
                viewModel(key = "mail-link-$mailLinkCount") { MailLinkViewModel(link, container.sessions, container.account) },
                signedIn = current is SessionState.SignedIn,
                onClose = { request ->
                    signInRequest = request
                    mailLink = null
                },
            )
            current is SessionState.SignedOut -> SignedOutFlow(
                container,
                sessionExpired = current.expired,
                request = signInRequest,
                onRequestHandled = { signInRequest = null },
                onMailLink = openMailLink,
            )
            current is SessionState.SignedIn && terms != null -> TermsPrompt(container, terms, current.session.apiBaseUrl)
            current is SessionState.SignedIn -> places.SaveableStateProvider(MAIN) {
                WithUpdateHint(update.recommended, updates::closeHint) { MainScreen(container) }
            }
            else -> LoadingState()
        }
    }
}

/** Mentions a newer version above the app until it is closed; the hint returns only for the next version. */
@Composable
private fun WithUpdateHint(version: String?, onClose: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        if (version != null) {
            MessageBanner(
                MessageType.INFO,
                stringResource(R.string.auth_update_hint, version),
                Modifier.statusBarsPadding().padding(horizontal = Spacing.m, vertical = Spacing.xs),
                onClose = onClose,
                actionLabel = stringResource(R.string.auth_update_open),
                onAction = { context.openInBrowser(RELEASES_URL) },
            )
        }
        // The hint already keeps clear of the status bar.
        val insets = if (version != null) WindowInsets.statusBars else WindowInsets(0, 0, 0, 0)
        Box(Modifier.weight(1f).consumeWindowInsets(insets)) { content() }
    }
}
