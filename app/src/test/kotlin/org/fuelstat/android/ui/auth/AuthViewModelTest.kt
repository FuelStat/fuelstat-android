package org.fuelstat.android.ui.auth

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionState
import org.fuelstat.core.AppLink
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.TokenPair
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AuthViewModelTest {
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val answers = mutableMapOf<String, MockResponse>()
    private val bodies = mutableMapOf<String, String>()
    private lateinit var container: AppContainer
    private lateinit var baseUrl: String

    @Before
    fun setUp() {
        FakeKeyStore.install()
        Dispatchers.setMain(Dispatchers.Unconfined)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath.removePrefix("/api/v1/")
                bodies[path] = request.body?.utf8().orEmpty()
                return answers[path] ?: json(404, """{"error":"not_found"}""")
            }
        }
        server.start()
        baseUrl = server.url("/api/v1").toString()
        container = AppContainer(RuntimeEnvironment.getApplication(), scope)
        runBlocking {
            container.sessions.sessionState.await { it != SessionState.Loading }
            container.sessions.clearSession()
            container.sessions.rememberServer(baseUrl)
        }
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
        Dispatchers.resetMain()
    }

    @Test
    fun registrationWithMailServerCreatesNoSession() = runBlocking {
        answers["health"] = json(200, """{"status":"healthy","terms_version":"2026-11-09"}""")
        answers["auth/register"] = json(202, """{"verificationRequired":true,"email":"a@example.test"}""")
        val viewModel = register()
        viewModel.submit()
        assertNotNull(viewModel.uiState.value.termsError)
        assertNull(bodies["auth/register"])
        viewModel.onTerms(true)
        viewModel.submit()
        assertEquals("a@example.test", viewModel.uiState.await { it.mailSentTo != null }.mailSentTo)
        assertTrue("\"termsVersion\":\"2026-11-09\"" in bodies.getValue("auth/register"))
        assertIs<SessionState.SignedOut>(container.sessions.sessionState.value)
        Unit
    }

    @Test
    fun registrationWithoutMailServerSignsIn() = runBlocking {
        answers["health"] = json(200, """{"status":"healthy"}""")
        answers["auth/register"] = json(201, """{"token":"t","refreshToken":"r","user":{"id":"1","email":"a@example.test"}}""")
        register().submit()
        container.sessions.sessionState.await { it is SessionState.SignedIn }
        Unit
    }

    @Test
    fun registrationShowsPasswordErrorAtTheField() = runBlocking {
        answers["health"] = json(200, """{"status":"healthy"}""")
        answers["auth/register"] = json(400, """{"error":"password_too_short","min":8}""")
        val viewModel = register()
        viewModel.submit()
        val state = viewModel.uiState.await { it.passwordError != null }
        assertEquals(R.string.auth_password_too_short, state.passwordError?.id)
        assertFalse(state.busy)
    }

    @Test
    fun confirmingARegistrationAsksForThePassword() = runBlocking {
        answers["auth/verify-email"] = json(400, """{"error":"password_required","email":"a@example.test"}""")
        val viewModel = mail(AppLink.ConfirmEmail("tok", null))
        val form = assertIs<MailLinkState.AskPassword>(viewModel.uiState.await { it is MailLinkState.AskPassword })
        assertEquals("a@example.test", form.email)

        answers["auth/verify-email"] = json(400, """{"error":"invalid_password"}""")
        viewModel.onPassword("wrong")
        viewModel.submit()
        viewModel.uiState.await { (it as? MailLinkState.AskPassword)?.passwordError != null }

        answers["auth/verify-email"] = json(200, """{"verified":true,"email":"a@example.test","accountCreated":true}""")
        viewModel.onPassword("right-password")
        viewModel.submit()
        val done = assertIs<MailLinkState.Done>(viewModel.uiState.await { it is MailLinkState.Done })
        assertTrue(done.signIn)
        assertEquals("a@example.test", done.signInAs)
        assertTrue("right-password" in bodies.getValue("auth/verify-email"))
    }

    @Test
    fun linkOfAnotherServerSendsNothing() = runBlocking {
        val viewModel = mail(AppLink.ResetPassword("tok", "https://evil.example/api/v1"))
        val failed = assertIs<MailLinkState.Failed>(viewModel.uiState.await { it is MailLinkState.Failed })
        assertEquals("evil.example", failed.text.args.first())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun resetOfAnotherAccountKeepsTheSession() = runBlocking {
        signIn()
        answers["whoami"] = json(200, """{"id":"1","email":"me@example.test"}""")
        answers["auth/reset-password"] = json(200, """{"reset":true,"email":"other@example.test"}""")
        val done = reset()
        assertEquals(R.string.auth_reset_done_other, done.text.id)
        assertFalse(done.signIn)
        assertIs<SessionState.SignedIn>(container.sessions.sessionState.value)
        Unit
    }

    @Test
    fun resetOfTheOwnAccountLeadsToSignIn() = runBlocking {
        signIn()
        answers["whoami"] = json(401, """{"error":"invalid_token"}""")
        answers["auth/session/refresh"] = json(401, """{"error":"invalid_refresh_token"}""")
        answers["auth/reset-password"] = json(200, """{"reset":true,"email":"me@example.test"}""")
        val done = reset()
        assertTrue(done.signIn)
        assertEquals("me@example.test", done.signInAs)
        assertIs<SessionState.SignedOut>(container.sessions.sessionState.value)
        Unit
    }

    @Test
    fun refusedRequestBlocksUntilTheServerAcceptsTheVersion() = runBlocking {
        signIn()
        answers["whoami"] = json(426, """{"error":"app_update_required"}""")
        answers["health"] = json(200, """{"status":"healthy","apps":{"android":{"minimum_version":"99.0.0","recommended_version":null}}}""")
        val viewModel = AppUpdateViewModel(container)
        viewModel.uiState.await { it.required }
        answers["health"] = json(200, """{"status":"healthy","apps":{"android":{"minimum_version":null,"recommended_version":"99.0.0"}}}""")
        viewModel.recheck()
        assertEquals("99.0.0", viewModel.uiState.await { !it.required }.recommended)

        runCatching { container.account.refresh() }
        viewModel.uiState.await { it.required }
        Unit
    }

    /** Against a local backend: BIAZU_TEST_API=http://127.0.0.1:3900/api/v1 */
    @Test
    fun liveRegistrationToFirstVehicle() = runBlocking {
        val live = System.getenv("BIAZU_TEST_API")
        Assume.assumeTrue(live != null && live.startsWith("http://127.0.0.1"))
        val email = "auth-${UUID.randomUUID()}@example.test"
        val register = RegisterViewModel(SavedStateHandle(), container.sessions, live!!, email)
        register.uiState.await { it.health != null }
        register.onPassword("demo-pass-1234")
        register.onRepeat("demo-pass-1234")
        register.onTerms(true)
        register.submit()
        container.sessions.sessionState.await { it is SessionState.SignedIn }
        assertEquals(false, container.account.refresh().terms?.required)

        val onboarding = OnboardingViewModel(container, SavedStateHandle())
        onboarding.createVehicle()
        assertNotNull(onboarding.uiState.value.nameError)
        onboarding.onFuelType(FuelType.ELECTRIC)
        onboarding.onName(" Zoe ")
        onboarding.onOdometer("12345")
        onboarding.createVehicle()
        val ready = onboarding.uiState.await { it.step == OnboardingStep.READY }
        val vehicle = assertNotNull(container.vehicles.find(ready.vehicleId!!))
        assertEquals("Zoe", vehicle.name)
        assertEquals(12345.0, vehicle.odometerKm)

        // The link of the mail cannot be tested without a mail server, but a dead one can.
        val link = MailLinkViewModel(AppLink.ConfirmEmail("no-such-token", null), container.sessions, container.account)
        val failed = assertIs<MailLinkState.Failed>(link.uiState.await { it is MailLinkState.Failed })
        assertEquals(R.string.auth_error_invalid_token, failed.text.id)
        container.sessions.signOut()
    }

    private suspend fun signIn() = container.sessions.signIn(baseUrl, TokenPair("access", "refresh"))

    private suspend fun reset(): MailLinkState.Done {
        val viewModel = mail(AppLink.ResetPassword("tok", null))
        viewModel.uiState.await { it is MailLinkState.NewPassword }
        viewModel.onPassword("new-password")
        viewModel.onRepeat("new-password")
        viewModel.submit()
        return viewModel.uiState.await { it is MailLinkState.Done } as MailLinkState.Done
    }

    private suspend fun register(): RegisterViewModel {
        val viewModel = RegisterViewModel(SavedStateHandle(), container.sessions, baseUrl, "a@example.test")
        viewModel.uiState.await { it.health != null }
        viewModel.onPassword("long-enough")
        viewModel.onRepeat("long-enough")
        return viewModel
    }

    private fun mail(link: AppLink) = MailLinkViewModel(link, container.sessions, container.account)

    private fun json(status: Int, body: String) =
        MockResponse.Builder().code(status).setHeader("Content-Type", "application/json").body(body).build()

    private suspend fun <T> StateFlow<T>.await(condition: (T) -> Boolean): T = withTimeout(10_000) { first(condition) }
}
