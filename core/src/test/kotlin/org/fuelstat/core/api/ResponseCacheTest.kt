package org.fuelstat.core.api

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ResponseCacheTest {
    private val server = MockWebServer()
    private val stored = mutableMapOf<String, CachedResponse>()
    private val status = CacheStatus()
    private val cache = object : ResponseCache {
        override suspend fun read(key: String) = stored[key]
        override suspend fun write(key: String, body: String) {
            stored[key] = CachedResponse(body, 42)
        }
    }
    private val tokens = object : TokenSource {
        override suspend fun accessToken() = "t"
        override suspend fun renew(rejected: String): String? = null
    }
    private lateinit var api: FuelstatApi

    @BeforeTest
    fun start() {
        server.start()
        api = FuelstatApi(server.url("/api/v1").toString(), OkHttpClient(), tokens = tokens, cache = cache, cacheStatus = status)
    }

    @AfterTest
    fun stop() = server.close()

    private fun answer(body: String, code: Int = 200) =
        server.enqueue(MockResponse.Builder().code(code).body(body).build())

    @Test
    fun `serves the stored answer without a connection and says since when`() = runBlocking {
        answer(TRIPS)
        assertEquals(1, api.trips("v", year = 2026).data.size)
        assertEquals(setOf("vehicles/v/trips?page=1&per_page=25&year=2026"), stored.keys)
        assertNull(status.servedFromCacheSince.value)

        val port = server.port
        server.close()
        assertEquals("t1", api.trips("v", year = 2026).data.single().id)
        assertEquals(42, status.servedFromCacheSince.value)
        assertFailsWith<ApiException.Network> { api.trips("v", year = 2025) }

        val again = MockWebServer()
        again.start(port)
        again.enqueue(MockResponse.Builder().body(TRIPS).build())
        api.trips("v", year = 2026)
        assertNull(status.servedFromCacheSince.value)
        again.close()
    }

    @Test
    fun `an error of the API is not replaced by an old answer`() = runBlocking {
        answer(TRIPS)
        api.trips("v")
        answer("""{"error":"vehicle_not_found"}""", 404)
        assertEquals(404, assertFailsWith<ApiException.Http> { api.trips("v") }.status)
    }

    @Test
    fun `a stored answer this version cannot read counts as no answer`() = runBlocking<Unit> {
        stored["trips/t1"] = CachedResponse("<html>", 1)
        server.close()
        assertFailsWith<ApiException.Network> { api.trip("t1") }
    }

    @Test
    fun `only answers needed for reading are stored`() {
        listOf(
            "auth/mail-settings", "auth/sessions", "auth/passkeys", "auth/users", "admin/metrics", "feedback", "health",
            "vehicles/v/export", "vehicles/v/trips/export", "vehicles/v/members", "push/config", "sync/changes", "stations",
        ).forEach { assertNull(cacheKey(it, emptyMap()), it) }
        listOf("whoami", "vehicles", "vehicles/v", "vehicles/v/stats", "vehicles/v/timeline", "fillups/f", "categories")
            .forEach { assertNotNull(cacheKey(it, emptyMap()), it) }
        assertNull(cacheKey("vehicles/v/timeline", mapOf("q" to "Aral")))
    }

    private companion object {
        const val TRIPS = """{"data":[{"id":"t1","vehicle_id":"v","started_at":"2026-12-01T08:00:00Z","purpose":"private"}],
            "pagination":{"page":1,"per_page":25,"total":1,"total_pages":1}}"""
    }
}
