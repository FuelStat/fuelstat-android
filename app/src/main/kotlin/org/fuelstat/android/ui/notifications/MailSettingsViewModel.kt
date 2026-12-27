package org.fuelstat.android.ui.notifications

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.apiCode
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.MailNow
import org.fuelstat.core.api.MailNowResult
import org.fuelstat.core.api.MailSettings
import org.fuelstat.core.api.MailSettingsUpdate
import org.fuelstat.core.api.mailSettings
import org.fuelstat.core.api.sendMailNow
import org.fuelstat.core.api.sendTestMail
import org.fuelstat.core.api.updateMailSettings

/** Input of the form. The password never goes into the saved state of the system. */
@Serializable
data class MailForm(
    val host: String = "",
    val port: Int = 587,
    val security: String = "starttls",
    val user: String = "",
    val from: String = "",
    val to: String = "",
    val clearPassword: Boolean = false,
    @Transient val password: String = "",
) {
    override fun toString(): String = "MailForm(host=$host)"

    fun toUpdate() = MailSettingsUpdate(
        smtpHost = host.trimmed(),
        smtpPort = port,
        smtpSecurity = security,
        smtpUser = user.trimmed(),
        fromAddress = from.trimmed(),
        toAddress = to.trimmed(),
        newPassword = password.takeIf { it.isNotEmpty() },
        clearPassword = clearPassword && password.isEmpty(),
    )

    private fun String.trimmed() = trim().takeIf { it.isNotEmpty() }

    companion object {
        fun of(settings: MailSettings) = MailForm(
            host = settings.smtpHost.orEmpty(),
            port = settings.smtpPort ?: 587,
            security = settings.smtpSecurity,
            user = settings.smtpUser.orEmpty(),
            from = settings.fromAddress.orEmpty(),
            to = settings.toAddress.orEmpty(),
        )
    }
}

enum class MailAction { SAVE, TEST, REMINDERS, REPORT }

/** Result of [action], shown where the user started it. */
data class MailMessage(val action: MailAction, val type: MessageType, val text: UiText)

data class MailSettingsState(
    val settings: LoadState<MailSettings> = LoadState(),
    val form: MailForm = MailForm(),
    val running: MailAction? = null,
    val message: MailMessage? = null,
    /** Field of the form the API refused, with its text. */
    val fieldError: Pair<String, UiText>? = null,
) {
    val canSend: Boolean get() = settings.data?.let { it.smtpHost != null || it.defaultAvailable } == true
}

class MailSettingsViewModel(private val container: AppContainer, private val saved: SavedStateHandle) : ViewModel() {
    private val mutable = MutableStateFlow(MailSettingsState())
    val state: StateFlow<MailSettingsState> = mutable.asStateFlow()

    init {
        load(keepInput = false)
    }

    fun load(keepInput: Boolean = true) {
        mutable.update { it.copy(settings = it.settings.copy(loading = true, error = null)) }
        viewModelScope.launch {
            val result = apiResult { container.sessions.api().mailSettings() }
            mutable.update { state ->
                when (result) {
                    is ApiResult.Ok -> {
                        val changed = keepInput && state.settings.data?.let { MailForm.of(it) != state.form } == true
                        val restored = saved.get<String>(FORM)?.let { runCatching { Json.decodeFromString<MailForm>(it) }.getOrNull() }
                        state.copy(
                            settings = LoadState(result.value, loading = false),
                            form = if (changed) state.form else restored ?: MailForm.of(result.value),
                        )
                    }
                    is ApiResult.Failed -> state.copy(settings = state.settings.copy(loading = false, error = result.text))
                }
            }
        }
    }

    fun edit(form: MailForm) {
        saved[FORM] = Json.encodeToString(form)
        mutable.update { it.copy(form = form, fieldError = null) }
    }

    fun save() = run(MailAction.SAVE) {
        val settings = updateMailSettings(mutable.value.form.toUpdate())
        saved.remove<String>(FORM)
        mutable.update { it.copy(settings = LoadState(settings, loading = false), form = MailForm.of(settings)) }
        MessageType.SUCCESS to UiText(R.string.notify_mail_saved)
    }

    fun sendTest() = run(MailAction.TEST) {
        sendTestMail()
        MessageType.SUCCESS to UiText(R.string.notify_mail_test_sent)
    }

    fun sendReminders() = run(MailAction.REMINDERS) { sent(sendMailNow(MailNow.REMINDERS), R.string.notify_mail_reminders_sent) }

    fun sendReport() = run(MailAction.REPORT) { sent(sendMailNow(MailNow.REPORT), R.string.notify_mail_report_sent) }

    fun clearMessage() = mutable.update { it.copy(message = null) }

    private fun sent(result: MailNowResult, text: Int) =
        if (result.sent) MessageType.SUCCESS to UiText(text) else MessageType.INFO to UiText(R.string.notify_mail_nothing_due)

    private fun run(action: MailAction, block: suspend FuelstatApi.() -> Pair<MessageType, UiText>) {
        if (mutable.value.running != null) return
        mutable.update { it.copy(running = action, message = null, fieldError = null) }
        viewModelScope.launch {
            when (val result = apiResult { container.sessions.api().block() }) {
                is ApiResult.Ok -> mutable.update { it.copy(running = null, message = MailMessage(action, result.value.first, result.value.second)) }
                is ApiResult.Failed -> {
                    val text = mailErrorText(result)
                    val field = FIELDS[result.cause.apiCode]
                    mutable.update {
                        it.copy(
                            running = null,
                            fieldError = field?.let { name -> name to text },
                            message = if (field == null) MailMessage(action, MessageType.ERROR, text) else null,
                        )
                    }
                }
            }
        }
    }

    companion object {
        const val HOST = "host"
        const val PORT = "port"
        const val FROM = "from"
        const val TO = "to"
        private const val FORM = "form"
        private val FIELDS = mapOf(
            "invalid_smtpHost" to HOST, "smtp_host_not_allowed" to HOST, "smtp_host_not_found" to HOST,
            "invalid_smtpPort" to PORT, "invalid_fromAddress" to FROM, "invalid_toAddress" to TO,
        )
    }
}
