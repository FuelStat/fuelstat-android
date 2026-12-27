package org.fuelstat.core.api

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FuelstatApiTest {
    private val server = MockWebServer()
    private val device = DeviceInfo("Pixel 9", "0.2.0")

    @BeforeTest
    fun setUp() = server.start()

    @AfterTest
    fun tearDown() = server.close()

    private fun api(tokens: TokenSource = NoTokens) = FuelstatApi(
        baseUrl = server.url("/api/v1").toString(),
        client = OkHttpClient(),
        clientName = "android/0.2.0",
        tokens = tokens,
    )

    private fun respond(code: Int, body: String, vararg headers: Pair<String, String>) =
        server.enqueue(MockResponse.Builder().code(code).body(body).apply { headers.forEach { addHeader(it.first, it.second) } }.build())

    @Test
    fun `login sends the device and returns the session tokens`() = runTest {
        respond(200, """{"token":"jwt","refreshToken":"r1","expiresIn":1800,"user":{"id":"u1","email":"a@b.de"}}""")

        val result = api().login("a@b.de", "pw", device)

        assertEquals(LoginResult.Success(TokenPair("jwt", "r1"), User(id = "u1", email = "a@b.de")), result)
        val request = server.takeRequest()
        assertEquals("/api/v1/auth/login", request.url.encodedPath)
        assertNull(request.headers["Authorization"], "sign-in must not send an old token")
        assertEquals("android/0.2.0", request.headers["X-Biazu-Client"])
        val body = request.body!!.utf8()
        assertTrue(body.contains("\"platform\":\"android\"") && body.contains("\"name\":\"Pixel 9\""))
    }

    @Test
    fun `login with two-factor asks for the code`() = runTest {
        respond(401, """{"error":"mfa_required","mfaToken":"mfa-1"}""")
        assertEquals(LoginResult.MfaRequired("mfa-1"), api().login("a@b.de", "pw", device))

        respond(200, """{"token":"jwt","user":{"id":"u1","email":"a@b.de"}}""")
        assertEquals("jwt", api().loginMfa("mfa-1", "123456", device).tokens.accessToken)
    }

    @Test
    fun `registration handles both answers`() = runTest {
        respond(202, """{"verificationRequired":true,"email":"a@b.de"}""")
        assertEquals(RegisterResult.VerificationRequired("a@b.de"), api().register("a@b.de", "pw", "2026-11-09", device))
        respond(201, """{"token":"jwt","refreshToken":"r","user":{"id":"u1","email":"a@b.de"}}""")
        assertIs<RegisterResult.SignedIn>(api().register("a@b.de", "pw", null, device))
    }

    @Test
    fun `a wrong password does not end the session`() = runTest {
        val tokens = RecordingTokens()
        respond(401, """{"error":"invalid_current_password"}""")
        val error = assertFailsWith<ApiException.Http> { api(tokens).whoami() }
        assertEquals("invalid_current_password", error.code)
        assertEquals(0, tokens.renewals)
    }

    @Test
    fun `an expired token is renewed and the request repeated once`() = runTest {
        val tokens = RecordingTokens(next = "new")
        respond(401, """{"error":"invalid_token"}""")
        respond(200, """{"id":"u1","email":"a@b.de"}""")
        assertEquals("u1", api(tokens).whoami().id)
        assertEquals("Bearer old", server.takeRequest().headers["Authorization"])
        assertEquals("Bearer new", server.takeRequest().headers["Authorization"])

        respond(401, """{"error":"invalid_token"}""")
        respond(401, """{"error":"invalid_token"}""")
        assertFailsWith<ApiException.Http> { api(tokens).whoami() }
        assertEquals(4, server.requestCount, "no endless loop")
    }

    @Test
    fun `parallel requests swap the refresh token only once`() = runTest {
        val refreshes = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                return when {
                    path.endsWith("/auth/session/refresh") -> {
                        refreshes.incrementAndGet()
                        MockResponse(200, body = """{"token":"new","refreshToken":"r2","expiresIn":1800}""")
                    }
                    request.headers["Authorization"] == "Bearer new" -> MockResponse(200, body = """{"id":"u1","email":"a@b.de"}""")
                    else -> MockResponse(401, body = """{"error":"invalid_token"}""")
                }
            }
        }
        val saved = mutableListOf<TokenPair>()
        val public = api()
        val tokens = SessionTokens(
            TokenPair("old", "r1"), backgroundScope,
            exchange = { public.refreshSession(it, "0.2.0") }, save = { saved += it }, onEnded = { error("must not end") },
        )
        val api = api(tokens)
        coroutineScope { List(8) { async { api.whoami() } }.awaitAll() }
        assertEquals(1, refreshes.get())
        assertEquals(listOf(TokenPair("new", "r2")), saved)
    }

    @Test
    fun `a rejected refresh token ends the session, a network error does not`() = runTest {
        var ended = 0
        var failure: Exception = ApiException.Network(java.io.IOException())
        val tokens = SessionTokens(
            TokenPair("old", "r1"), backgroundScope,
            exchange = { throw failure }, save = {}, onEnded = { ended++ },
        )
        assertFailsWith<ApiException.Network> { tokens.renew("old") }
        assertEquals(0, ended)
        failure = ApiException.Http(401, "session_revoked", null)
        assertNull(tokens.renew("old"))
        assertNull(tokens.renew("old"))
        assertEquals(1, ended)
    }

    @Test
    fun `a password change keeps the session for parallel requests`() = runTest {
        val tokens = SessionTokens(
            TokenPair("old", "r1"), backgroundScope,
            exchange = { if (it == "r1") TokenPair("fresh", "r2") else throw ApiException.Http(401, "session_revoked", null) },
            save = {}, onEnded = { error("must not end") },
        )
        val change = async { tokens.replaceWith { delay(100); TokenPair("new", "r3") } }
        delay(50)
        assertEquals("new", tokens.renew("fresh"))
        change.await()
    }

    @Test
    fun `non-JSON answer is an invalid response`() = runTest {
        respond(200, "<html>something else</html>")
        assertIs<ApiException.InvalidResponse>(runCatching { api().health() }.exceptionOrNull())
    }

    @Test
    fun `errors carry status, message and Retry-After`() = runTest {
        respond(429, """{"error":"too_many_requests","message":"Zu viele Anfragen."}""", "Retry-After" to "30")
        val error = assertFailsWith<ApiException.Http> { api().whoami() }
        assertEquals(30, error.retryAfterSeconds)
        assertEquals("Zu viele Anfragen.", error.body?.message)
        respond(502, "Bad Gateway")
        assertEquals("http_502", assertFailsWith<ApiException.Http> { api().whoami() }.code)
    }

    private class RecordingTokens(private val next: String? = null) : TokenSource {
        var renewals = 0
        override suspend fun accessToken() = "old"
        override suspend fun renew(rejected: String): String? {
            renewals++
            return next
        }
    }
}
