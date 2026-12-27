package org.fuelstat.android.ui.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.fuelstat.android.AppContainer
import org.fuelstat.android.reminders.LocalReminderSettings
import org.fuelstat.android.reminders.ReminderPlanner
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.api.NotificationChannels
import org.fuelstat.core.api.NotificationPreferences
import org.fuelstat.core.api.notificationPreferences
import org.fuelstat.core.api.updateNotificationPreferences

data class NotificationsState(
    val preferences: LoadState<NotificationPreferences> = LoadState(),
    val device: LocalReminderSettings = LocalReminderSettings(),
    /** The system does not let the app show notifications. */
    val blocked: Boolean = false,
    /** A change could not be saved. */
    val error: UiText? = null,
) {
    /** The account gets the dates by push on a device, so this one stays quiet about them. */
    val coveredByPush: Boolean
        get() = preferences.data?.let { ReminderPlanner.coveredByPush(it, NotificationPreferences.REMINDERS) } == true
}

class NotificationsViewModel(private val container: AppContainer) : ViewModel() {
    private val mutable = MutableStateFlow(NotificationsState())
    val state: StateFlow<NotificationsState> = mutable.asStateFlow()

    // Quick taps on several switches are saved one after the other, so that the last answer is the current one
    private val saving = Mutex()

    init {
        viewModelScope.launch { container.localReminders.settings.collect { device -> mutable.update { it.copy(device = device) } } }
    }

    /** Called whenever the screen becomes visible: a mail server may have been added on the next screen. */
    fun load() {
        mutable.update { it.copy(preferences = it.preferences.copy(loading = true, error = null)) }
        viewModelScope.launch {
            val result = saving.withLock { apiResult { container.sessions.api().notificationPreferences() } }
            mutable.update {
                it.copy(
                    preferences = when (result) {
                        is ApiResult.Ok -> LoadState(result.value, loading = false)
                        is ApiResult.Failed -> it.preferences.copy(loading = false, error = result.text)
                    },
                )
            }
        }
    }

    fun setChannels(occasion: String, channels: NotificationChannels) =
        save({ it.copy(occasions = it.occasions + (occasion to channels)) }) {
            updateNotificationPreferences(mapOf(occasion to channels))
        }

    fun setServerLeadDays(days: Int) = save({ it.copy(reminderDays = days) }) { updateNotificationPreferences(reminderDays = days) }

    /** Shows the change at once and takes it back when the API refuses it. */
    private fun save(
        change: (NotificationPreferences) -> NotificationPreferences,
        send: suspend org.fuelstat.core.api.FuelstatApi.() -> NotificationPreferences,
    ) {
        val before = mutable.value.preferences.data ?: return
        mutable.update { it.copy(preferences = it.preferences.copy(data = change(before)), error = null) }
        viewModelScope.launch {
            saving.withLock {
                when (val result = apiResult { container.sessions.api().send() }) {
                    is ApiResult.Ok -> mutable.update { it.copy(preferences = LoadState(result.value, loading = false)) }
                    is ApiResult.Failed -> {
                        // Another change may have been saved since, so ask instead of restoring an old state
                        val current = apiResult { container.sessions.api().notificationPreferences() }
                        val restored = (current as? ApiResult.Ok)?.value ?: before
                        mutable.update { it.copy(preferences = LoadState(restored, loading = false), error = mailErrorText(result)) }
                    }
                }
            }
        }
    }

    fun setBlocked(blocked: Boolean) = mutable.update { it.copy(blocked = blocked) }

    fun setDeviceReminders(enabled: Boolean) {
        viewModelScope.launch { container.localReminders.setEnabled(enabled) }
    }

    fun setDeviceLeadDays(days: Int) {
        viewModelScope.launch { container.localReminders.setLeadDays(days) }
    }

    fun clearError() = mutable.update { it.copy(error = null) }
}
