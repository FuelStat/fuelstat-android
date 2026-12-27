package org.fuelstat.android.ui.auth

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.fuelstat.android.R
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.login.LoginActions
import org.fuelstat.android.ui.login.LoginContent
import org.fuelstat.android.ui.login.LoginUiState
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Health
import org.fuelstat.core.api.TermsStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** Renders the pages around sign-in to build/outputs/roborazzi. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "de-w400dp-h860dp-xhdpi")
class AuthScreenshotTest(private val variant: String, private val dark: Boolean, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    private val health = Health("healthy", termsVersion = "2026-11-09", passkeysEnabled = true)

    @Test
    fun login() = capture("login") {
        LoginContent(LoginUiState(health = health, email = "mia@example.test"), false, showPasskey = true, LoginActions())
    }

    @Test
    fun loginError() = capture("login-error") {
        LoginContent(
            LoginUiState(
                server = "tanken.example.de", customServer = true, health = health, email = "mia@example.test",
                password = "geheim", error = UiText(R.string.error_invalid_credentials), confirmFirst = true,
            ),
            false, showPasskey = false, LoginActions(),
        )
    }

    @Test
    fun code() = capture("code") {
        LoginContent(LoginUiState(mfaToken = "x", code = "123"), false, showPasskey = false, LoginActions())
    }

    @Test
    fun register() = capture("register") {
        RegisterContent(
            RegisterUiState("biazu.de", health, email = "mia@example.test", password = "kurz", termsError = UiText(R.string.auth_terms_missing)),
            RegisterActions(),
        )
    }

    @Test
    fun almostDone() = capture("almost") { AlmostDoneContent("mia@example.test", {}, {}) }

    @Test
    fun reset() = capture("reset") {
        MailLinkContent(MailLinkState.NewPassword("neues-passwort", "neu", repeatError = UiText(R.string.auth_password_mismatch)), MailLinkActions())
    }

    @Test
    fun confirm() = capture("confirm") {
        MailLinkContent(MailLinkState.AskPassword("mia@example.test", passwordError = UiText(R.string.auth_confirm_wrong_password)), MailLinkActions())
    }

    @Test
    fun terms() = capture("terms") {
        TermsPromptContent(TermsStatus("2026-11-09", "2026-01-01", required = true), TermsPromptState(), {}, {}, {})
    }

    @Test
    fun update() = capture("update") { UpdateRequiredContent(AppUpdateState(required = true), {}, {}, {}) }

    @Test
    fun welcome() = capture("onboarding-welcome") { OnboardingContent(OnboardingUiState(), 1, OnboardingActions()) }

    @Test
    fun vehicle() = capture("onboarding-vehicle") {
        OnboardingContent(
            OnboardingUiState(OnboardingStep.VEHICLE, FuelType.E10, odometer = "48200", nameError = UiText(R.string.auth_onboarding_name_missing)),
            0, OnboardingActions(),
        )
    }

    @Test
    fun ready() = capture("onboarding-ready") {
        OnboardingContent(OnboardingUiState(OnboardingStep.READY, FuelType.ELECTRIC, "Zoe"), 0, OnboardingActions())
    }

    @Test
    fun banner() = capture("banner") {
        AuthPage("Start") {
            EmailConfirmationContent("mia@example.test", null, ResendState(), {}, {})
            EmailConfirmationContent("mia@example.test", "neu@example.test", ResendState(), {}, {})
            EmailConfirmationContent("mia@example.test", null, ResendState(message = UiText(R.string.auth_error_resend_too_soon), failed = true), {}, {})
        }
    }

    private fun capture(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FuelstatTheme(dark, content)
            }
        }
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/auth-$name-$variant.png")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = listOf(
            arrayOf<Any>("light", false, 1f),
            arrayOf<Any>("dark", true, 1f),
            arrayOf<Any>("large", false, 2f),
        )
    }
}
