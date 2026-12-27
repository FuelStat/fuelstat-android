package org.fuelstat.android.ui.account

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.fuelstat.android.data.ThemeMode
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.lock.CoveredContent
import org.fuelstat.android.lock.LockScreen
import org.fuelstat.android.lock.LockSettings
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.admin.AdminContent
import org.fuelstat.android.ui.admin.AdminFeedbackContent
import org.fuelstat.android.ui.admin.AdminFeedbackUi
import org.fuelstat.android.ui.admin.AdminUi
import org.fuelstat.android.ui.admin.AdminUserContent
import org.fuelstat.android.ui.admin.AdminUserUi
import org.fuelstat.android.ui.admin.matching
import org.fuelstat.core.api.AdminUser
import org.fuelstat.core.api.ApiMetrics
import org.fuelstat.core.api.DeviceSession
import org.fuelstat.core.api.ExternalService
import org.fuelstat.core.api.FeedbackItem
import org.fuelstat.core.api.MfaSetup
import org.fuelstat.core.api.Passkey
import org.fuelstat.core.api.PlanChange
import org.fuelstat.core.api.PlanFeatures
import org.fuelstat.core.api.RegistrationStatus
import org.fuelstat.core.api.RequestStats
import org.fuelstat.core.api.User
import org.fuelstat.core.api.Vehicle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** Renders the account and admin screens to build/outputs/roborazzi. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h1900dp-xhdpi")
class AccountScreenshotTest(private val variant: String, private val dark: Boolean, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    private val user = User(
        id = "1", email = "mika@example.test", username = "Mika", mfaEnabled = true, emailVerified = true, isAdmin = true,
        pendingInvitations = 2, plan = "free", effectivePlan = "plus", createdAt = "2026-03-01T10:00:00Z",
        pendingEmail = "neu@example.test",
        features = PlanFeatures(maxVehicles = 5, customCategories = 0, tripExport = true, sharing = true, budget = true),
    )
    private val golf = Vehicle(id = "v1", name = "Golf")
    private val account = AdminUser(
        id = "u1", email = "mika@example.test", username = "Mika", emailVerified = true, plan = "plus", betaTester = true,
        planUntil = "2027-03-31T21:59:59Z", vehicleCount = 2, fillupCount = 1240, tripCount = 12, expenseCount = 8,
        createdAt = "2026-03-01T10:00:00Z", lastSeenAt = "2026-12-27T09:12:00Z",
    )

    @Test
    fun profile() = capture("profile") {
        ProfileContent(
            ProfileUi(user, vehicleCount = 3, vehicle = golf, server = "biazu.de", version = "0.2.0", whatsNew = true),
            {}, {}, {}, {},
        )
    }

    @Test
    fun account() = capture("account") {
        AccountContent(loaded(user), ActionState(), null, {}, {}, {}, { _, _ -> }, {}, {}, {}, {})
    }

    @Test
    fun password() = capture("password") {
        PasswordContent(PasswordUi("alt", "neu", "neuu", error = UiText("Das Passwort ist zu kurz.")), {}, {}, {})
    }

    @Test
    fun twoFactor() = capture("two-factor") {
        val setup = MfaSetup("JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP", "otpauth://totp/Biazu:a?secret=JBSWY3DPEHPK3PXP")
        TwoFactorContent(loaded(TwoFactorUi(false, setup)), ActionState(), {}, {}, {}, {}, {}, {}, {}, { _, _ -> })
    }

    @Test
    fun twoFactorOn() = capture("two-factor-on") {
        TwoFactorContent(loaded(TwoFactorUi(true)), ActionState(), {}, {}, {}, {}, {}, {}, {}, { _, _ -> })
    }

    @Test
    fun devices() = capture("devices") {
        val devices = listOf(
            DeviceSession("1", "Google Pixel 8", "android", "0.2.0", current = true),
            DeviceSession("2", "iPhone", "ios", "0.2.2", lastUsedAt = "2026-12-20T18:05:00Z"),
        )
        DevicesContent(loaded(devices), ActionState(), {}, {}, {}, {}, {})
    }

    @Test
    fun passkeys() = capture("passkeys") {
        val passkeys = listOf(Passkey("1", "Google Pixel 8", createdAt = "2026-12-01T10:00:00Z", lastUsedAt = "2026-12-20T10:00:00Z"))
        PasskeysContent(loaded(PasskeysUi(true, passkeys)), ActionState(), {}, {}, {}, {}, { _, _ -> }, {})
    }

    @Test
    fun delete() = capture("delete") {
        val action = ActionState(message = ScreenMessage(MessageType.ERROR, UiText("Das Passwort ist falsch.")))
        DeleteAccountContent(loaded(DeleteAccountUi(user, listOf(golf))), action, false, {}, {}, {}, {}, {}, {}, {})
    }

    @Test
    fun plan() = capture("plan") { PlanContent(loaded(user), {}, {}) }

    @Test
    fun planError() = capture("plan-error") { PlanContent(LoadState(loading = false, error = UiText("Keine Verbindung.")), {}, {}) }

    @Test
    fun appearance() = capture("appearance") { AppearanceContent(ThemeMode.DARK, {}) {} }

    @Test
    fun appLock() = capture("app-lock") { AppLockContent(LockSettings(enabled = true), true, {}, {}, {}) }

    @Test
    fun locked() = capture("locked") { LockScreen(true, {}, {}) }

    @Test
    fun coveredContentStaysButIsHidden() {
        rule.setContent { FuelstatTheme(dark) { CoveredContent(true) { Text("Entwurf") } } }
        rule.onNodeWithText("Entwurf").assertDoesNotExist()
    }

    @Test
    fun news() = capture("news") { ReleaseNotesContent(false, {}, {}) }

    @Test
    fun feedback() = capture("feedback") { FeedbackContent(FeedbackUi(), "Android-App 0.2.0, Android 16, Google Pixel 8", {}, { _, _ -> }) }

    @Test
    fun about() = capture("about") { AboutContent("biazu.de", false, {}, {}, {}) }

    @Test
    fun licenses() = capture("licenses") { LicensesContent(false, {}, {}) }

    @Test
    fun admin() = capture("admin") {
        val stats = RequestStats(requests = 12_345, success = 12_000, clientErrors = 340, serverErrors = 5, averageMs = 42.3, p95Ms = 180.0)
        val ui = AdminUi(
            listOf(account), total = 48, activeWeek = 12,
            registrations = RegistrationStatus(3, 60, 5, blockedLast24h = 4, lastBlockedAt = "2026-12-27T08:00:00Z", pendingRegistrations = 2),
            metrics = ApiMetrics(periods = mapOf("today" to stats, "month" to stats), external = listOf(ExternalService("tankerkoenig", 5000, 12))),
        )
        AdminContent(loaded(ui), 7, {}, {}, {}, {}, {})
    }

    @Test
    fun adminUser() = capture("admin-user") {
        val history = listOf(PlanChange("free", null, "plus", "2027-03-31T21:59:59Z", note = "Tester", createdAt = "2026-12-01T10:00:00Z"))
        AdminUserContent(loaded(AdminUserUi(account, history, false)), ActionState(), {}, {}, {}, {}, { _, _, _ -> }, {}, {})
    }

    @Test
    fun adminFeedback() = capture("admin-feedback") {
        val items = listOf(
            FeedbackItem("1", "idee", "Mehr Diagramme wären schön.", "/pages/statistik.php", "Firefox", createdAt = "2026-12-20T10:00:00Z", userEmail = "a@example.test", username = "Alex"),
            FeedbackItem("2", "neu", "Danke", done = true, createdAt = "2026-12-19T10:00:00Z"),
        )
        AdminFeedbackContent(loaded(AdminFeedbackUi(items, 2)), ActionState(), {}, {}, {}, {}, { _, _ -> }, {})
    }

    @Test
    fun adminSearch() {
        val users = listOf(account, account.copy(id = "u2", email = "alex@example.test", username = null))
        assertEquals(listOf("u2"), users.matching(" ALEX example").map { it.id })
        assertEquals(2, users.matching(" ").size)
    }

    private fun <T> loaded(value: T) = LoadState(value, loading = false)

    private fun capture(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FuelstatTheme(dark) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().testTag("page")) { content() }
                    }
                }
            }
        }
        rule.onNodeWithTag("page").assertIsDisplayed().captureRoboImage("build/outputs/roborazzi/account-$name-$variant.png")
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
