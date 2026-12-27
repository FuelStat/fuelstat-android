package org.fuelstat.android.ui.auth

import android.app.Application
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.fuelstat.android.AppContainer
import org.fuelstat.android.data.SessionState
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.ui.FuelstatAppRoot
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The signed-out app as a whole; the server is a closed local port, so nothing leaves the machine. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "de-w400dp-h860dp-xhdpi")
class AppRootTest {
    @get:Rule
    val rule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val container by lazy { AppContainer(RuntimeEnvironment.getApplication(), scope) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun mailLinkOpensAboveSignInAndLeadsBack() {
        start()
        container.pendingLink.value = "fuelstat://reset-password?token=abc&server=https%3A%2F%2F127.0.0.1%3A9"
        waitFor("Passwort speichern")
        assertNull(container.pendingLink.value)
        rule.onNode(hasContentDescription("Schließen")).performClick()
        waitFor("Anmelden")
    }

    @Test
    fun otherLinksStayForTheApp() {
        start()
        container.pendingLink.value = "fuelstat://erfassen?art=tanken"
        rule.waitForIdle()
        assertEquals("fuelstat://erfassen?art=tanken", container.pendingLink.value)
        rule.onNodeWithText("Anmelden").assertExists()
    }

    @Test
    fun registrationAndForgottenPasswordTakeOverTheAddress() {
        start()
        rule.onNodeWithText("E-Mail-Adresse").performTextInput("mia@example.test")
        rule.onNodeWithText("Registrieren").performScrollTo().performClick()
        waitFor("Konto erstellen")
        rule.onNode(hasContentDescription("Zurück")).performClick()
        waitFor("Passwort vergessen?")
        rule.onNodeWithText("Passwort vergessen?").performScrollTo().performClick()
        waitFor("Link schicken")
        rule.onNodeWithText("mia@example.test").assertExists()
    }

    private fun start() {
        runBlocking {
            container.sessions.sessionState.first { it != SessionState.Loading }
            container.sessions.clearSession()
            container.sessions.rememberServer("https://127.0.0.1:9/api/v1")
        }
        rule.setContent { FuelstatTheme { FuelstatAppRoot(container) } }
        waitFor("Anmelden")
        waitFor("127.0.0.1:9")
    }

    private fun waitFor(text: String) =
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
}
