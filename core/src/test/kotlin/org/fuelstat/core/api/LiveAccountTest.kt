package org.fuelstat.core.api

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.ByteBuffer
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Runs against a real backend when `BIAZU_TEST_API` names one, e.g. `http://127.0.0.1:3900/api/v1`. */
class LiveAccountTest {
    private val baseUrl = System.getenv("BIAZU_TEST_API").orEmpty()
    private val device = DeviceInfo("Live-Test", "0.3.0")
    private var tokens: TokenPair? = null
    private val source = object : TokenSource {
        override suspend fun accessToken() = tokens?.accessToken
        override suspend fun renew(rejected: String): String? = null
    }

    @Test
    fun `account life cycle`() = runBlocking {
        if (baseUrl.isEmpty()) return@runBlocking
        // Creates and deletes accounts, so never against a real server.
        check(URI(baseUrl).host in setOf("127.0.0.1", "localhost")) { "Only a local backend is allowed" }
        val api = FuelstatApi(baseUrl, OkHttpClient(), clientName = "android/0.3.0", tokens = source)
        val email = "live-${UUID.randomUUID()}@example.org"
        val password = "Startwert-4711"

        val health = api.health()
        val registered = assertIs<RegisterResult.SignedIn>(api.register(email, password, health.termsVersion, device))
        tokens = registered.tokens
        val id = registered.user.id
        try {
            val user = api.whoami()
            assertEquals(email, user.email)
            assertNotNull(user.features)
            assertEquals(health.termsVersion, user.terms?.acceptedVersion)
            assertFalse(user.terms!!.required || user.isAdmin)
            health.termsVersion?.let { api.acceptTerms(it) }

            profile(api, id)
            val changed = passwordAndSessions(api, password)
            twoFactor(api, email, changed)
            otherAreas(api)
        } finally {
            api.deleteAccount(id)
        }
        assertEquals(401, assertFailsWith<ApiException.Http> { api.whoami() }.status)
    }

    private suspend fun profile(api: FuelstatApi, id: String) {
        assertEquals("Mia", api.updateUser(id, username = Change("Mia")).username)
        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", it) }
        val image = api.uploadProfileImage("bild.png", "image/png", png.toByteArray())
        assertNotNull(api.updateUser(id, profileImageUrl = Change(image.url)).profileImageUrl)
        val path = assertNotNull(api.whoami().profileImageUrl)
        assertTrue(api.download(api.resolveUrl(path)).bytes.isNotEmpty())
        val cleared = api.updateUser(id, username = Change(null), profileImageUrl = Change(null))
        assertEquals(null to null, cleared.username to cleared.profileImageUrl)
    }

    private suspend fun passwordAndSessions(api: FuelstatApi, password: String): String {
        assertTrue(api.deviceSessions().data.single().current)
        val before = tokens!!
        tokens = api.refreshSession(before.refreshToken!!, "0.3.1")
        assertNotEquals(before.refreshToken, tokens!!.refreshToken)
        assertEquals("0.3.1", api.deviceSessions().data.single().appVersion)

        val wrong = assertFailsWith<ApiException.Http> { api.changePassword("falsch", "Neuer-Wert-4712") }
        assertEquals("invalid_current_password", wrong.code)
        assertFalse(wrong.isUnauthorized)
        val short = assertFailsWith<ApiException.Http> { api.changePassword(password, "kurz") }
        assertEquals(8, short.body?.min)
        assertNotNull(short.body?.message)
        val changed = "Neuer-Wert-4712"
        tokens = api.changePassword(password, changed)
        assertNotNull(tokens!!.refreshToken)
        assertTrue(api.deviceSessions().data.single().current)
        return changed
    }

    private suspend fun twoFactor(api: FuelstatApi, email: String, password: String) {
        val setup = api.setupMfa()
        assertTrue(setup.otpauthUrl.startsWith("otpauth://totp/"))
        assertEquals("invalid_mfa_code", assertFailsWith<ApiException.Http> { api.enableMfa("abc") }.code)
        // The API accepts every code once and tolerates one step of clock difference.
        val step = System.currentTimeMillis() / 30_000
        api.enableMfa(totp(setup.secret, step - 1))
        assertEquals(true, api.whoami().mfaEnabled)

        val pending = assertIs<LoginResult.MfaRequired>(api.login(email, password, DeviceInfo("Zweites", "0.3.0")))
        api.loginMfa(pending.mfaToken, totp(setup.secret, step), DeviceInfo("Zweites", "0.3.0"))
        val other = api.deviceSessions().data.single { !it.current }
        assertEquals("Zweites", other.name)
        api.endDeviceSession(other.id)
        assertEquals(1, api.deviceSessions().data.size)

        api.disableMfa(password, totp(setup.secret, step + 1))
        assertEquals(false, api.whoami().mfaEnabled)
    }

    private suspend fun otherAreas(api: FuelstatApi) {
        assertTrue(api.notificationPreferences().occasions.containsKey(NotificationPreferences.REMINDERS))
        assertEquals(14, api.updateNotificationPreferences(reminderDays = 14).reminderDays)
        assertEquals(14, api.mailSettings().reminderDays)
        val mail = MailSettingsUpdate(null, null, "starttls", null, null, "ziel@example.org")
        assertEquals("ziel@example.org", api.updateMailSettings(mail).toAddress)
        api.pushConfig()
        assertTrue(api.pushDevices().data.isEmpty())
        assertTrue(api.passkeys().data.isEmpty())
        assertTrue(api.invitations().data.isEmpty())
        api.sendFeedback(FeedbackCategory.PRAISE, "Automatischer Test", "LiveAccountTest")

        val sync = api.syncChanges()
        assertTrue(sync.full && sync.vehicles.isEmpty())
        assertFalse(api.syncChanges(sync.nextSince).full)

        val denied = assertFailsWith<ApiException.Http> { api.users() }
        assertEquals(403, denied.status)
        assertEquals("already_verified", assertFailsWith<ApiException.Http> { api.resendVerification() }.code)
        assertEquals("invalid_token", assertFailsWith<ApiException.Http> { api.verifyEmail("x") }.code)
        assertEquals("invalid_token", assertFailsWith<ApiException.Http> { api.resetPassword("x", "Neuer-Wert-4713") }.code)
    }

    private fun totp(secret: String, step: Long): String {
        val bits = secret.map { "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(it).toString(2).padStart(5, '0') }.joinToString("")
        val key = bits.chunked(8).filter { it.length == 8 }.map { it.toInt(2).toByte() }.toByteArray()
        val hash = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(key, "HmacSHA1")) }
            .doFinal(ByteBuffer.allocate(8).putLong(step).array())
        val offset = hash.last().toInt() and 0xf
        val number = ByteBuffer.wrap(hash, offset, 4).int and 0x7fffffff
        return (number % 1_000_000).toString().padStart(6, '0')
    }
}
