package org.fuelstat.core.api

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountApiTest {
    private val server = MockWebServer()
    private val signedIn = object : TokenSource {
        override suspend fun accessToken() = "jwt"
        override suspend fun renew(rejected: String): String? = null
    }
    private val api by lazy { FuelstatApi(server.url("/api/v1").toString(), OkHttpClient(), tokens = signedIn) }

    @BeforeTest
    fun setUp() = server.start()

    @AfterTest
    fun tearDown() = server.close()

    private fun respond(code: Int, body: String = "") =
        server.enqueue(MockResponse.Builder().code(code).body(body).build())

    private fun assertRequest(line: String, body: String? = null): RecordedRequest {
        val request = server.takeRequest()
        val query = request.url.encodedQuery?.let { "?$it" }.orEmpty()
        assertEquals(line, "${request.method} ${request.url.encodedPath.removePrefix("/api/v1/")}$query")
        if (body != null) assertEquals(Json.parseToJsonElement(body), Json.parseToJsonElement(request.body!!.utf8()))
        return request
    }

    @Test
    fun `whoami reads plan, rights and terms`() = runTest {
        respond(
            200,
            """{"id":"u1","email":"a@b.de","username":null,"mfa_enabled":false,"profile_image_url":"/api/v1/files/a.jpg?exp=1&sig=x",
            "beta_tester":true,"email_verified":false,"pending_email":"n@b.de","unverified_limits":{"maxVehicles":1,"maxEntries":1},
            "pending_invitations":2,"terms":{"version":"2026-11-09","accepted_version":null,"accepted_at":null,"required":true},
            "is_admin":true,"plan":"free","planUntil":null,"effectivePlan":"plus","limitsEnabled":false,
            "features":{"maxVehicles":null,"tripCategories":2,"tripExport":true,"customCategories":10,"sharing":true,"budget":true,"neu":[1]}}""",
        )
        val user = api.whoami()
        assertTrue(user.isAdmin && user.betaTester && user.terms!!.required)
        assertEquals(1, user.unverifiedLimits?.maxVehicles)
        assertEquals(2, user.pendingInvitations)
        val features = user.features!!
        assertNull(features.maxVehicles)
        assertEquals(10, features.customCategories)
        assertTrue(features.sharing && features.budget && features.tripExport)
        assertFalse(features.fleet)
    }

    @Test
    fun `confirming a registration asks for the password`() = runTest {
        respond(400, """{"error":"password_required","email":"a@b.de"}""")
        val error = assertFailsWith<ApiException.Http> { api.verifyEmail("t") }
        assertEquals("password_required" to "a@b.de", error.code to error.body?.email)
        assertNull(assertRequest("POST auth/verify-email", """{"token":"t"}""").headers["Authorization"])

        respond(200, """{"verified":true,"email":"a@b.de","accountCreated":true}""")
        assertTrue(api.verifyEmail("t", "geheim123x").accountCreated)
        assertRequest("POST auth/verify-email", """{"token":"t","password":"geheim123x"}""")
    }

    @Test
    fun `password change returns the new session`() = runTest {
        respond(200, """{"token":"n","refreshToken":"r","expiresIn":1800}""")
        assertEquals(TokenPair("n", "r"), api.changePassword("alt", "neu"))
        assertRequest("POST auth/password", """{"currentPassword":"alt","newPassword":"neu"}""")
    }

    @Test
    fun `account update tells unchanged from cleared`() = runTest {
        respond(200, """{"id":"u1","email":"a@b.de"}""")
        api.updateUser("u1", username = Change(null))
        assertRequest("PATCH auth/users/u1", """{"username":null}""")
        respond(200, """{"id":"u1","email":"a@b.de"}""")
        api.updateUser("u1", email = "n@b.de", profileImageUrl = Change("https://x/a.jpg"))
        assertRequest("PATCH auth/users/u1", """{"email":"n@b.de","profileImageUrl":"https://x/a.jpg"}""")
    }

    @Test
    fun `deleting the account needs no body and accepts 204`() = runTest {
        respond(204)
        api.deleteAccount("u1")
        assertRequest("DELETE auth/users/u1")
    }

    @Test
    fun `preferences change only the given occasions`() = runTest {
        respond(200, """{"occasions":{"reminders":{"email":true,"push":false},"neu":{"email":true}},"reminder_days":14}""")
        val result = api.updateNotificationPreferences(mapOf(NotificationPreferences.REMINDERS to NotificationChannels(email = true)))
        assertEquals(14, result.reminderDays)
        assertRequest("PUT notifications/preferences", """{"occasions":{"reminders":{"email":true,"push":false}}}""")
    }

    @Test
    fun `mail settings keep the password unless a new one is given`() = runTest {
        respond(200, """{"smtp_host":"mail.b.de","smtp_port":587,"has_password":true}""")
        assertTrue(api.updateMailSettings(MailSettingsUpdate("mail.b.de", 587, "starttls", "a", null, null)).hasPassword)
        assertRequest(
            "PUT auth/mail-settings",
            """{"smtpHost":"mail.b.de","smtpPort":587,"smtpSecurity":"starttls","smtpUser":"a","fromAddress":null,"toAddress":null}""",
        )
    }

    @Test
    fun `passkey options pass through unchanged`() = runTest {
        respond(200, """{"options":{"challenge":"c","rpId":"biazu.de"},"challengeId":"id1"}""")
        assertEquals(PasskeyChallenge("""{"challenge":"c","rpId":"biazu.de"}""", "id1"), api.passkeyLoginOptions())
        assertNull(assertRequest("POST auth/passkeys/login/options").headers["Authorization"])

        respond(200, """{"token":"jwt","refreshToken":"r","user":{"id":"u1","email":"a@b.de"}}""")
        api.loginWithPasskey("id1", """{"id":"k"}""", DeviceInfo("Pixel", "0.3.0"))
        assertRequest(
            "POST auth/passkeys/login",
            """{"challengeId":"id1","response":{"id":"k"},"device":{"name":"Pixel","platform":"android","appVersion":"0.3.0"}}""",
        )
    }

    @Test
    fun `invitations are listed and accepted`() = runTest {
        respond(200, """{"data":[{"id":"i1","vehicle_id":"v1","vehicle_name":"Golf","role":"neu"}],"pagination":{"total":1}}""")
        assertEquals("Golf", api.invitations().data.single().vehicleName)
        assertRequest("GET invitations?page=1&per_page=100")
        respond(200, """{"accepted":true,"vehicleId":"v1"}""")
        assertEquals("v1", api.acceptInvitation("i1"))
        assertRequest("POST invitations/i1/accept")
    }

    @Test
    fun `admin calls send filter and plan`() = runTest {
        respond(200, """{"data":[{"id":"u1","email":"a@b.de","entries_recent":3}],"pagination":{"total":1}}""")
        assertEquals(3, api.users(activeDays = 7).data.single().entriesRecent)
        assertRequest("GET auth/users?page=1&per_page=25&active_days=7")
        respond(200, """{"updated":2,"changed":1,"plan":"plus","planUntil":null}""")
        assertEquals(BulkPlanResult(2, 1), api.setPlans(listOf("a", "b"), "plus", note = "Tester"))
        assertRequest("PUT auth/plans", """{"userIds":["a","b"],"plan":"plus","planUntil":null,"note":"Tester"}""")
    }

    @Test
    fun `metrics decode, including services without calls`() = runTest {
        respond(
            200,
            """{"day":"2026-12-27","periods":{"today":{"requests":5,"avg_ms":null}},"last_error":{"at":"x","status":500},
            "routes":[{"route":"GET /health","requests":5}],"clients":[{"client":"android","requests":1}],"top_accounts":[],
            "external":[{"service":"tankerkoenig","daily_limit":null,"today":{"calls":2,"by_client":[]},"quota_used_percent":null}]}""",
        )
        val metrics = api.apiMetrics()
        assertEquals(5, metrics.periods["today"]?.requests)
        assertEquals(2, metrics.external.single().today.calls)
    }

    @Test
    fun `sync keeps unknown fields of the records`() = runTest {
        respond(
            200,
            """{"server_time":"s","next_since":"n","since":"o","full":false,"vehicles":[],"entries":[],"trips":[],
            "fillups":[{"id":"f1","vehicle_id":"v1","updated_at":"u","neu":1}],
            "deleted":[{"type":"trip","id":"t1","vehicle_id":"v1","deleted_at":"d"}]}""",
        )
        val changes = api.syncChanges("2026-12-27T10:00:00.000Z")
        assertRequest("GET sync/changes?since=2026-12-27T10%3A00%3A00.000Z")
        val fillup = changes.fillups.single()
        assertEquals(listOf("f1", "v1", "u"), listOf(fillup.id, fillup.vehicleId, fillup.updatedAt))
        assertTrue("neu" in fillup.json)
        assertEquals("trip", changes.deleted.single().type)
    }

    @Test
    fun `a sync record without id is an invalid answer`() = runTest {
        respond(200, """{"next_since":"n","full":true,"trips":[{"x":1}]}""")
        assertFailsWith<ApiException.InvalidResponse> { api.syncChanges() }
    }
}
