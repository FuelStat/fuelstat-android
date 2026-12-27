package org.fuelstat.android.lock

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import org.fuelstat.android.R
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.account.SignOutDialog

/**
 * Shows [content] and covers it while the app is locked. The content stays in the composition, so a half-filled form is
 * still there after unlocking; TalkBack cannot reach it meanwhile.
 */
@Composable
fun AppLockHost(lock: AppLock, content: @Composable () -> Unit) {
    val state by lock.state.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalAppLock provides lock) {
        CoveredContent(state.covered, content)
    }
    if (state.locked) {
        // A window of its own, because dialogs and bottom sheets of the content lie above everything in this one.
        Dialog(
            onDismissRequest = lock::leave,
            properties = DialogProperties(
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            val owner = LocalLifecycleOwner.current
            LaunchedEffect(Unit) { owner.lifecycle.withResumed { lock.promptOnce() } }
            // The user may come back from the settings with a new screen lock.
            var deviceSecure by remember { mutableStateOf(lock.isDeviceSecure) }
            LifecycleResumeEffect(Unit) {
                deviceSecure = lock.isDeviceSecure
                onPauseOrDispose {}
            }
            var askSignOut by remember { mutableStateOf(false) }
            LockScreen(deviceSecure, onUnlock = { lock.authenticate(LockPurpose.UNLOCK) }, onSignOut = { askSignOut = true })
            SignOutDialog(askSignOut, lock::pendingCount, onConfirm = lock::signOut, onDismiss = { askSignOut = false })
        }
    }
}

@Composable
internal fun CoveredContent(covered: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(if (covered) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) { content() }
        if (covered) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
    }
}

@Composable
internal fun LockScreen(deviceSecure: Boolean, onUnlock: () -> Unit, onSignOut: () -> Unit) {
    val context = LocalContext.current
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).widthIn(max = 400.dp).padding(Spacing.l),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                Icon(
                    painterResource(R.drawable.ic_lock),
                    null,
                    Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.account_lock_title, stringResource(R.string.app_name)),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                SecondaryText(
                    stringResource(if (deviceSecure) R.string.account_lock_text else R.string.account_lock_no_device_lock),
                    textAlign = TextAlign.Center,
                )
                if (deviceSecure) {
                    PrimaryButton(stringResource(R.string.account_lock_unlock), onUnlock, icon = R.drawable.ic_fingerprint)
                } else {
                    PrimaryButton(stringResource(R.string.account_lock_open_settings), {
                        try {
                            context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                        } catch (_: ActivityNotFoundException) {
                            // Some devices have no such page; the text already says what to do.
                        }
                    })
                }
                TextButton(onClick = onSignOut) { Text(stringResource(R.string.profile_logout)) }
            }
        }
    }
}
