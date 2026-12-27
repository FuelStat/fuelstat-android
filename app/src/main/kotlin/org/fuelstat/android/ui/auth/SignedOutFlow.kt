package org.fuelstat.android.ui.auth

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.login.LoginScreen
import org.fuelstat.android.ui.login.LoginViewModel
import org.fuelstat.core.AppLink

@Serializable internal data object SignInRoute
@Serializable internal data class RegisterRoute(val baseUrl: String, val email: String)
@Serializable internal data class AlmostDoneRoute(val baseUrl: String, val email: String)
@Serializable internal data class ForgotPasswordRoute(val baseUrl: String, val email: String)
@Serializable internal data class MailCodeRoute(val baseUrl: String, val reset: Boolean)

/** Opens the signed-out flow at a certain place, e.g. after a mail link was handled. */
data class SignInRequest(val email: String? = null, val notice: UiText? = null, val forgotPassword: Boolean = false)

/** Sign-in, registration and "Passwort vergessen". [onMailLink] gets links built from a code typed by hand. */
@Composable
internal fun SignedOutFlow(
    container: AppContainer,
    sessionExpired: Boolean,
    request: SignInRequest?,
    onRequestHandled: () -> Unit,
    onMailLink: (String) -> Unit,
) {
    val nav = rememberNavController()
    val login = viewModel { LoginViewModel(createSavedStateHandle(), container.sessions) }

    fun showSignIn() = nav.popBackStack(SignInRoute, inclusive = false)
    fun openForgotPassword() {
        login.baseUrl()?.let { nav.navigate(ForgotPasswordRoute(it, login.uiState.value.email.trim())) }
    }

    NavHost(nav, startDestination = SignInRoute) {
        composable<SignInRoute> {
            LoginScreen(
                login,
                sessionExpired,
                onForgotPassword = ::openForgotPassword,
                onRegister = { login.baseUrl()?.let { nav.navigate(RegisterRoute(it, login.uiState.value.email.trim())) } },
            )
        }
        composable<RegisterRoute> { entry ->
            val route = entry.toRoute<RegisterRoute>()
            RegisterScreen(
                viewModel { RegisterViewModel(createSavedStateHandle(), container.sessions, route.baseUrl, route.email) },
                route.baseUrl,
                onBack = { nav.popBackStack() },
                onMailSent = { email ->
                    login.prefill(email, justRegistered = true)
                    nav.navigate(AlmostDoneRoute(route.baseUrl, email)) { popUpTo(SignInRoute) }
                },
            )
        }
        composable<AlmostDoneRoute> { entry ->
            val route = entry.toRoute<AlmostDoneRoute>()
            AlmostDoneContent(
                route.email,
                onSignIn = { showSignIn() },
                onEnterCode = { nav.navigate(MailCodeRoute(route.baseUrl, reset = false)) },
            )
        }
        composable<ForgotPasswordRoute> { entry ->
            val route = entry.toRoute<ForgotPasswordRoute>()
            ForgotPasswordScreen(
                viewModel { ForgotPasswordViewModel(createSavedStateHandle(), container.sessions, route.baseUrl, route.email) },
                onBack = { nav.popBackStack() },
                onSignIn = { email ->
                    login.prefill(email, justRegistered = false)
                    showSignIn()
                },
                onEnterCode = { nav.navigate(MailCodeRoute(route.baseUrl, reset = true)) },
            )
        }
        composable<MailCodeRoute> { entry ->
            val route = entry.toRoute<MailCodeRoute>()
            MailCodeScreen(onBack = { nav.popBackStack() }, onToken = { onMailLink(mailLink(it, route.baseUrl, route.reset)) })
        }
    }

    // After the NavHost, because the graph must be set before navigating.
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        login.prefill(request.email, justRegistered = false, request.notice)
        showSignIn()
        if (request.forgotPassword) openForgotPassword()
        onRequestHandled()
    }
}

/** Same form as the links of the web page, so that typed codes take the same way as opened links. */
private fun mailLink(token: String, baseUrl: String, reset: Boolean): String = Uri.Builder()
    .scheme(AppLink.SCHEME)
    .authority(if (reset) "reset-password" else "email-bestaetigt")
    .appendQueryParameter("token", token)
    .appendQueryParameter("server", baseUrl)
    .build().toString()
