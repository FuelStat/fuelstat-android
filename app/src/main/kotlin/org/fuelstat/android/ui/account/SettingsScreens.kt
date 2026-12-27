package org.fuelstat.android.ui.account

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.data.ThemeMode
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.SwitchRow
import org.fuelstat.android.lock.LocalAppLock
import org.fuelstat.android.lock.LockDelay
import org.fuelstat.android.lock.LockPurpose
import org.fuelstat.android.lock.LockSettings
import org.fuelstat.android.lock.lockSettings
import org.fuelstat.android.lock.setLockDelay

@get:StringRes
internal val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.account_theme_system
        ThemeMode.LIGHT -> R.string.account_theme_light
        ThemeMode.DARK -> R.string.account_theme_dark
    }

@Composable
internal fun AppearanceScreen(container: AppContainer, nav: NavController) {
    val mode by container.settings.themeMode.collectAsStateWithLifecycle()
    AppearanceContent(mode, { nav.popBackStack() }) { container.scope.launch { container.settings.setThemeMode(it) } }
}

@Composable
internal fun AppearanceContent(mode: ThemeMode, onBack: () -> Unit, onSelect: (ThemeMode) -> Unit) {
    ColumnScreen(stringResource(R.string.account_group_appearance), onBack) {
        SettingsGroup(footer = stringResource(R.string.account_theme_footer)) {
            ThemeMode.entries.forEach { ChoiceRow(stringResource(it.label), it == mode, { onSelect(it) }) }
        }
    }
}

@get:StringRes
private val LockDelay.label: Int
    get() = when (this) {
        LockDelay.IMMEDIATELY -> R.string.account_lock_delay_now
        LockDelay.ONE_MINUTE -> R.string.account_lock_delay_1
        LockDelay.FIVE_MINUTES -> R.string.account_lock_delay_5
        LockDelay.FIFTEEN_MINUTES -> R.string.account_lock_delay_15
    }

@Composable
internal fun AppLockScreen(container: AppContainer, nav: NavController) {
    val flow = remember { container.settings.lockSettings }
    val settings by flow.collectAsStateWithLifecycle(LockSettings())
    val lock = LocalAppLock.current
    var available by remember { mutableStateOf(lock?.isDeviceSecure == true) }
    // The user may set up a screen lock and come back.
    LifecycleResumeEffect(lock) {
        available = lock?.isDeviceSecure == true
        onPauseOrDispose {}
    }
    AppLockContent(
        settings, available,
        onBack = { nav.popBackStack() },
        // Turning it on or off is confirmed first; the switch follows the stored setting.
        onToggle = { on -> lock?.authenticate(if (on) LockPurpose.TURN_ON else LockPurpose.TURN_OFF) },
        onDelay = { container.scope.launch { container.settings.setLockDelay(it) } },
    )
}

@Composable
internal fun AppLockContent(
    settings: LockSettings,
    available: Boolean,
    onBack: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelay: (LockDelay) -> Unit,
) {
    ColumnScreen(stringResource(R.string.account_lock_row), onBack) {
        if (!available) MessageBanner(MessageType.INFO, stringResource(R.string.account_lock_unavailable))
        SettingsGroup(footer = stringResource(R.string.account_lock_footer)) {
            SwitchRow(
                stringResource(R.string.account_lock_switch), settings.enabled, onToggle,
                supporting = stringResource(R.string.account_lock_switch_text), enabled = available,
            )
        }
        if (settings.enabled) {
            SettingsGroup(title = stringResource(R.string.account_lock_delay_title)) {
                LockDelay.entries.forEach { ChoiceRow(stringResource(it.label), it == settings.delay, { onDelay(it) }) }
            }
        }
    }
}
