package org.fuelstat.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Channels of one occasion. */
@Serializable
public data class NotificationChannels(val email: Boolean = false, val push: Boolean = false)

/** `GET /notifications/preferences`. */
@Serializable
public data class NotificationPreferences(
    /** Keys as the API sends them, currently [REMINDERS], [ODOMETER], [REPORT] and [INACTIVE]. */
    val occasions: Map<String, NotificationChannels> = emptyMap(),
    /** Days before a due date the reminder is sent (1 to 180). */
    @SerialName("reminder_days") val reminderDays: Int = 30,
    @SerialName("email_available") val emailAvailable: Boolean = false,
    @SerialName("push_available") val pushAvailable: Boolean = false,
    @SerialName("push_devices") val pushDevices: Int = 0,
) {
    public companion object {
        public const val REMINDERS: String = "reminders"
        public const val ODOMETER: String = "odometer"
        public const val REPORT: String = "report"
        public const val INACTIVE: String = "inactive"
    }
}

/** `GET /auth/mail-settings`. The password itself is never sent, only [hasPassword]. */
@Serializable
public data class MailSettings(
    /** The server can send mail itself, an own SMTP server is optional. */
    @SerialName("default_available") val defaultAvailable: Boolean = false,
    @SerialName("default_from") val defaultFrom: String? = null,
    @SerialName("uses_default") val usesDefault: Boolean = false,
    @SerialName("smtp_host") val smtpHost: String? = null,
    @SerialName("smtp_port") val smtpPort: Int? = null,
    /** `tls`, `starttls` or `none`. */
    @SerialName("smtp_security") val smtpSecurity: String = "starttls",
    @SerialName("smtp_user") val smtpUser: String? = null,
    @SerialName("has_password") val hasPassword: Boolean = false,
    @SerialName("from_address") val fromAddress: String? = null,
    @SerialName("to_address") val toAddress: String? = null,
    @SerialName("reminders_enabled") val remindersEnabled: Boolean = false,
    @SerialName("reminder_days") val reminderDays: Int = 30,
    @SerialName("monthly_report") val monthlyReport: Boolean = false,
    @SerialName("last_sent_at") val lastSentAt: String? = null,
    @SerialName("last_error") val lastError: String? = null,
)

/**
 * Body of `PUT /auth/mail-settings`. Null clears a field, so always fill in the current values.
 * Occasions and lead time are left alone; set them with [updateNotificationPreferences].
 */
public data class MailSettingsUpdate(
    /** Null uses the mail server of the installation. */
    val smtpHost: String?,
    val smtpPort: Int?,
    val smtpSecurity: String,
    val smtpUser: String?,
    val fromAddress: String?,
    val toAddress: String?,
    /** Null keeps the stored password. */
    val newPassword: String? = null,
    val clearPassword: Boolean = false,
) {
    override fun toString(): String = "MailSettingsUpdate(smtpHost=$smtpHost)"
}

/** What `POST /auth/mail-settings/send-now` should send. */
public enum class MailNow(internal val apiValue: String) { REMINDERS("reminders"), REPORT("report") }

/** Answer of [sendMailNow]; [reason] is `nothing_due` when there was nothing to send. */
@Serializable
public data class MailNowResult(val sent: Boolean = false, val reason: String? = null, val count: Int? = null)

/** `GET /push/config`. */
@Serializable
public data class PushConfig(val enabled: Boolean = false, val vapidPublicKey: String? = null)

/** A device registered for push messages. */
@Serializable
public data class PushDevice(
    val id: String,
    val kind: String? = null,
    val name: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_used_at") val lastUsedAt: String? = null,
    @SerialName("last_error") val lastError: String? = null,
)

/** Answer of `POST /push/test`. */
@Serializable
public data class PushTestResult(val sent: Int = 0, val failed: Int = 0, val removed: Int = 0)

public suspend fun FuelstatApi.notificationPreferences(): NotificationPreferences =
    get("notifications/preferences", NotificationPreferences.serializer())

/** `PUT /notifications/preferences`: changes only the given occasions and, if set, the lead time. */
public suspend fun FuelstatApi.updateNotificationPreferences(
    occasions: Map<String, NotificationChannels> = emptyMap(),
    reminderDays: Int? = null,
): NotificationPreferences {
    val body = buildJsonObject {
        putJsonObject("occasions") {
            occasions.forEach { (name, channels) ->
                putJsonObject(name) {
                    put("email", channels.email)
                    put("push", channels.push)
                }
            }
        }
        if (reminderDays != null) put("reminder_days", reminderDays)
    }
    return send("PUT", "notifications/preferences", body, NotificationPreferences.serializer())
}

public suspend fun FuelstatApi.mailSettings(): MailSettings = get("auth/mail-settings", MailSettings.serializer())

public suspend fun FuelstatApi.updateMailSettings(update: MailSettingsUpdate): MailSettings {
    val body = buildJsonObject {
        put("smtpHost", update.smtpHost)
        put("smtpPort", update.smtpPort)
        put("smtpSecurity", update.smtpSecurity)
        put("smtpUser", update.smtpUser)
        put("fromAddress", update.fromAddress)
        put("toAddress", update.toAddress)
        if (update.newPassword != null) put("smtpPassword", update.newPassword)
        if (update.clearPassword) put("clearPassword", true)
    }
    return send("PUT", "auth/mail-settings", body, MailSettings.serializer())
}

/** `POST /auth/mail-settings/test`: sends a test mail with the saved settings. */
public suspend fun FuelstatApi.sendTestMail(): Unit = sendUnit("POST", "auth/mail-settings/test")

/** `POST /auth/mail-settings/send-now`. */
public suspend fun FuelstatApi.sendMailNow(type: MailNow): MailNowResult =
    send("POST", "auth/mail-settings/send-now", buildJsonObject { put("type", type.apiValue) }, MailNowResult.serializer())

public suspend fun FuelstatApi.pushConfig(): PushConfig = get("push/config", PushConfig.serializer())

public suspend fun FuelstatApi.pushDevices(page: Int = 1, perPage: Int = 100): Page<PushDevice> =
    get("push/devices", Page.serializer(PushDevice.serializer()), pageQuery(page, perPage))

/** `POST /push/devices`: registers a Web Push subscription. The API accepts no other kind yet. */
public suspend fun FuelstatApi.registerPushDevice(endpoint: String, p256dh: String, auth: String, name: String?): PushDevice {
    val body = buildJsonObject {
        put("kind", "webpush")
        put("endpoint", endpoint)
        putJsonObject("keys") {
            put("p256dh", p256dh)
            put("auth", auth)
        }
        if (name != null) put("name", name)
    }
    return send("POST", "push/devices", body, PushDevice.serializer())
}

public suspend fun FuelstatApi.deletePushDevice(id: String): Unit = sendUnit("DELETE", "push/devices/$id")

/** `POST /push/test`: test message to all own devices. */
public suspend fun FuelstatApi.sendTestPush(): PushTestResult =
    send("POST", "push/test", buildJsonObject {}, PushTestResult.serializer())
