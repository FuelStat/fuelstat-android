package org.fuelstat.android.ui.notifications

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.fuelstat.android.R
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.reminders.LocalReminderSettings
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.widget.WidgetConfigContent
import org.fuelstat.android.widget.WidgetConfigState
import org.fuelstat.core.api.MailSettings
import org.fuelstat.core.api.NotificationChannels
import org.fuelstat.core.api.NotificationPreferences
import org.fuelstat.core.api.Vehicle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h1500dp-xhdpi")
class NotificationsScreenshotTest(private val variant: String, private val dark: Boolean, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    private val preferences = NotificationPreferences(
        occasions = mapOf(
            "reminders" to NotificationChannels(email = true, push = true),
            "odometer" to NotificationChannels(),
            "report" to NotificationChannels(email = true),
            "inactive" to NotificationChannels(),
            "future" to NotificationChannels(),
        ),
        emailAvailable = true, pushAvailable = true, pushDevices = 1,
    )

    @Test
    fun notifications() = capture("notifications") {
        NotificationsContent(
            NotificationsState(LoadState(preferences, loading = false), LocalReminderSettings(enabled = true), blocked = true),
            NotificationsActions(),
        )
    }

    @Test
    fun offline() = capture("notifications-offline") {
        NotificationsContent(NotificationsState(LoadState(loading = false, error = UiText(R.string.error_network))), NotificationsActions())
    }

    @Test
    fun ownMailServer() {
        val settings = MailSettings(smtpHost = "smtp.gmx.net", smtpPort = 465, smtpSecurity = "tls", smtpUser = "a@example.test", hasPassword = true)
        capture("mail-own") {
            MailSettingsContent(
                MailSettingsState(
                    LoadState(settings, loading = false), MailForm.of(settings).copy(host = "smtp gmx"),
                    fieldError = MailSettingsViewModel.HOST to UiText(R.string.notify_error_host),
                ),
                MailSettingsActions(),
            )
        }
    }

    @Test
    fun defaultMailServer() = capture("mail-default") {
        MailSettingsContent(
            MailSettingsState(
                LoadState(MailSettings(defaultAvailable = true, defaultFrom = "info@example.test", usesDefault = true), loading = false),
                message = MailMessage(MailAction.TEST, MessageType.SUCCESS, UiText(R.string.notify_mail_test_sent)),
            ),
            MailSettingsActions(),
        )
    }

    @Test
    fun widgetConfig() = capture("widget-config") {
        val vehicles = listOf(Vehicle(id = "1", name = "Golf", licensePlate = "AA-B 123"), Vehicle(id = "2", name = "ID.3", brand = "VW", model = "ID.3"))
        WidgetConfigContent(WidgetConfigState.Choice(vehicles), {}, {}, {}, {})
    }

    private fun capture(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FuelstatTheme(dark, content)
            }
        }
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/notify-$name-$variant.png")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = listOf(
            arrayOf<Any>("light", false, 1f),
            arrayOf<Any>("dark", true, 1f),
            arrayOf<Any>("font200", false, 2f),
        )
    }
}
