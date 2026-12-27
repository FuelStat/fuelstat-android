package org.fuelstat.android.lock

import androidx.glance.appwidget.updateAll
import android.app.KeyguardManager
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionState
import org.fuelstat.android.ui.account.signOutAndClear
import org.fuelstat.android.widget.VehicleWidget

/** What a successful check of the user is for. */
enum class LockPurpose { UNLOCK, TURN_ON, TURN_OFF }

/** Keeps the lock state over rotation; a new process starts locked. */
internal class AppLockViewModel(private val container: AppContainer) : ViewModel() {
    private val mutableState = MutableStateFlow(LockState())
    val state: StateFlow<LockState> = mutableState.asStateFlow()

    /** Purpose of the open prompt; survives rotation like the prompt itself. */
    var purpose: LockPurpose? = null

    /** The prompt opens by itself only once per lock, otherwise cancelling it would open it again and again. */
    var promptedForLock = false

    init {
        viewModelScope.launch {
            combine(container.settings.lockSettings, container.sessions.sessionState) { settings, session ->
                when (session) {
                    SessionState.Loading -> null
                    // Nothing to protect on the sign-in screen
                    is SessionState.SignedOut -> settings.copy(enabled = false)
                    is SessionState.SignedIn -> settings
                }
            }.filterNotNull().collect { settings -> change { it.configured(settings.enabled, settings.delay) } }
        }
    }

    fun toBackground() = change { it.toBackground(SystemClock.elapsedRealtime()) }

    fun toForeground() = change { it.toForeground(SystemClock.elapsedRealtime()) }

    fun onSucceeded() {
        when (purpose) {
            LockPurpose.UNLOCK -> change { it.unlocked() }
            LockPurpose.TURN_ON -> setEnabled(true)
            LockPurpose.TURN_OFF -> setEnabled(false)
            null -> Unit
        }
        purpose = null
    }

    private fun setEnabled(enabled: Boolean) {
        container.scope.launch {
            container.settings.setLockEnabled(enabled)
            // Widgets hide amounts while the lock is on and must not wait for their next refresh.
            VehicleWidget().updateAll(container.application)
        }
    }

    suspend fun pendingCount(): Int = container.outbox.pendingCount()

    fun signOut() {
        container.scope.launch { container.signOutAndClear() }
    }

    private fun change(transform: (LockState) -> LockState) {
        mutableState.update(transform)
        if (!mutableState.value.locked) promptedForLock = false
    }
}

/**
 * App lock of one activity: watches its lifecycle, protects the window and shows the system prompt (fingerprint, face or
 * the PIN, pattern or password of the device). Create it in `onCreate`, so that a prompt open during a rotation finds its
 * callback again.
 */
class AppLock(private val activity: FragmentActivity, container: AppContainer) {
    private val model = ViewModelProvider(activity, viewModelFactory { initializer { AppLockViewModel(container) } })[AppLockViewModel::class.java]
    val state: StateFlow<LockState> = model.state

    private val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = model.onSucceeded()

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                model.purpose = null
            }
        },
    )

    /** False when the device has no screen lock; then there is nothing the user could confirm with. */
    val isDeviceSecure: Boolean get() = activity.getSystemService<KeyguardManager>()?.isDeviceSecure == true

    init {
        // Protected until the settings are known, so the start does not leak into the list of recent apps.
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        activity.lifecycleScope.launch {
            state.collect { state ->
                if (state.secure) {
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = model.toForeground()

            override fun onStop(owner: LifecycleOwner) {
                if (!activity.isChangingConfigurations) model.toBackground()
            }
        })
    }

    fun authenticate(purpose: LockPurpose) {
        if (!isDeviceSecure) return
        model.purpose = purpose
        val title = when (purpose) {
            LockPurpose.UNLOCK -> R.string.account_lock_prompt_unlock
            LockPurpose.TURN_ON -> R.string.account_lock_prompt_on
            LockPurpose.TURN_OFF -> R.string.account_lock_prompt_off
        }
        // Android 8 to 10 cannot combine the strong class with the device PIN.
        val biometric = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) BIOMETRIC_STRONG else BIOMETRIC_WEAK
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(activity.getString(title))
                .setAllowedAuthenticators(biometric or DEVICE_CREDENTIAL)
                .build(),
        )
    }

    internal fun promptOnce() {
        if (model.promptedForLock) return
        model.promptedForLock = true
        authenticate(LockPurpose.UNLOCK)
    }

    internal suspend fun pendingCount(): Int = model.pendingCount()

    internal fun signOut() = model.signOut()

    internal fun leave() {
        activity.moveTaskToBack(true)
    }
}

/** The app lock of the activity; null in previews and tests. */
val LocalAppLock = staticCompositionLocalOf<AppLock?> { null }
