package org.fuelstat.android.data.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.fuelstat.android.data.DataChanges
import org.fuelstat.android.data.OfflineEntryWriter
import org.fuelstat.android.data.SaveResult
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.CacheStatus
import org.fuelstat.core.api.DeviceInfo
import org.fuelstat.core.api.EntryPatch
import org.fuelstat.core.api.FillupPatch
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.NoTokens
import org.fuelstat.core.api.RegisterResult
import org.fuelstat.core.api.TokenSource
import org.fuelstat.core.api.TripPatch
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.VehiclePatch
import org.fuelstat.core.api.createVehicle
import org.fuelstat.core.api.deleteAccount
import org.fuelstat.core.api.health
import org.fuelstat.core.api.register
import org.fuelstat.core.api.timeline
import org.fuelstat.core.api.vehicle
import org.fuelstat.core.sync.NewEntryKind
import org.fuelstat.core.sync.NewEntryRequest
import org.fuelstat.core.sync.OutboxRun
import org.fuelstat.core.sync.OutboxStatus
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.URI
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Storage, writer and transmission together, with a database in memory. */
@RunWith(RobolectricTestRunner::class)
class OfflineTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, OfflineDatabase::class.java).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = MockWebServer()
    private val account = MutableStateFlow<String?>("A")
    private val changes = DataChanges()
    private val status = CacheStatus()
    private val scheduler = RecordingScheduler()
    private var token = "t"
    private var baseUrl = ""

    private fun api(url: String = baseUrl) = FuelstatApi(
        url,
        OkHttpClient(),
        tokens = object : TokenSource {
            override suspend fun accessToken() = token
            override suspend fun renew(rejected: String): String? = null
        },
        cache = account.value?.let { RoomResponseCache(database.cache(), it) },
        cacheStatus = status,
    )

    private val outbox = OutboxRepository(
        database.outbox(), account, { account.value?.let { OutboxSession(it, api()) } }, changes::notifyChanged, scheduler, scope,
    )
    private val writer = OfflineEntryWriter({ api() }, outbox, changes)

    @Before
    fun start() {
        server.start()
        baseUrl = server.url("/api/v1").toString()
    }

    @After
    fun stop() {
        scope.cancel()
        server.close()
        database.close()
    }

    @Test
    fun `cache is limited and separate for each account`() = runBlocking {
        var time = 0L
        val cache = RoomResponseCache(database.cache(), "A", maxRows = 2) { ++time }
        cache.write("a", "1")
        cache.write("b", "2")
        cache.write("a", "3")
        cache.write("c", "4")
        assertNull(cache.read("b"), "the oldest answer goes first")
        assertEquals("3", cache.read("a")?.body)
        assertEquals(3, cache.read("a")?.storedAtMillis)
        assertNull(RoomResponseCache(database.cache(), "B").read("a"))
        cache.write("a", "x".repeat(500_001))
        assertNull(cache.read("a"), "an answer that is too large must not leave the old one behind")
        database.cache().clearOthers("B")
        assertEquals(0, database.cache().count())
    }

    @Test
    fun `offline entries are sent in order when the connection is back`() = runBlocking {
        val port = server.port
        server.close()
        assertEquals(SaveResult.Queued, writer.createFillup("v", FillupPatch().apply { amount = 40.0 }, "id1"))
        assertEquals(SaveResult.Queued, writer.createTrip("v", TripPatch().apply { purpose = TripPurpose.PRIVATE }, "id2"))
        assertEquals(2, outbox.pendingCount())
        assertEquals(listOf(true, true), scheduler.restarts)
        assertEquals(0, changes.version.value)
        assertEquals(OutboxRun(0, OutboxRun.End.Offline), outbox.flush())

        val again = MockWebServer().apply { start(port) }
        again.enqueue(MockResponse.Builder().code(201).body("""{"id":"id1"}""").build())
        again.enqueue(MockResponse.Builder().code(201).body("""{"id":"id2"}""").build())
        assertEquals(OutboxRun(2, OutboxRun.End.Done), outbox.flush())
        assertEquals(0, outbox.pendingCount())
        assertEquals(1, changes.version.value)
        val first = again.takeRequest()
        assertEquals("/api/v1/fillups", first.url.encodedPath)
        assertEquals("id1", first.headers["Idempotency-Key"])
        assertEquals("""{"amount":40.0,"vehicleId":"v","id":"id1"}""", first.body?.utf8())
        assertEquals("/api/v1/trips", again.takeRequest().url.encodedPath)
        again.close()
    }

    @Test
    fun `errors of the API are thrown and not queued`() = runBlocking {
        server.enqueue(MockResponse.Builder().code(400).body("""{"error":"invalid_amount","message":"Menge fehlt."}""").build())
        assertFailsWith<ApiException.Http> { writer.createFillup("v", FillupPatch(), "id1") }
        assertEquals(0, outbox.pendingCount())
    }

    @Test
    fun `a request that takes too long goes to the outbox`() = runBlocking {
        server.enqueue(MockResponse.Builder().headersDelay(5, java.util.concurrent.TimeUnit.SECONDS).code(201).body("{}").build())
        val impatient = OfflineEntryWriter({ api() }, outbox, changes, timeoutMillis = 200)
        assertEquals(SaveResult.Queued, impatient.createEntry("v", EntryPatch(), "id1"))
        assertEquals(1, outbox.pendingCount())
    }

    @Test
    fun `refused entries keep the text and can be sent again or discarded`() = runBlocking {
        outbox.enqueue(NewEntryRequest(NewEntryKind.ENTRY, "v", "id1", "{}"))
        server.enqueue(MockResponse.Builder().code(409).body("""{"error":"vehicle_archived","message":"Archiviert."}""").build())
        outbox.flush()
        val refused = outbox.entries.first { it?.singleOrNull()?.status == OutboxStatus.FAILED }!!.single()
        assertEquals("Archiviert.", refused.error?.message)
        assertEquals(0, outbox.flush().sent)
        assertEquals(1, server.requestCount)

        server.enqueue(MockResponse.Builder().code(201).body("""{"id":"id1"}""").build())
        assertEquals(1, outbox.retry("id1")?.sent)

        outbox.enqueue(NewEntryRequest(NewEntryKind.ENTRY, "v", "id2", "{}"))
        outbox.discard("id2")
        assertEquals(0, outbox.pendingCount())
    }

    @Test
    fun `entries stay with the account that captured them`() = runBlocking {
        outbox.enqueue(NewEntryRequest(NewEntryKind.ENTRY, "v", "id1", "{}"))
        account.value = "B"
        assertEquals(0, outbox.pendingCount())
        assertEquals(OutboxRun(0, OutboxRun.End.Done), outbox.flush())
        assertEquals(0, server.requestCount)
        outbox.clear("B")
        account.value = "A"
        assertEquals(1, outbox.pendingCount())
    }

    @Test
    fun `429 plans the next run after the pause`() = runBlocking {
        outbox.enqueue(NewEntryRequest(NewEntryKind.ENTRY, "v", "id1", "{}"))
        server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "90").body("""{"error":"too_many_requests"}""").build())
        assertEquals(OutboxRun.End.Paused(90), outbox.flush().end)
        assertEquals(90, scheduler.delays.last())
    }

    /** Against the backend named by `BIAZU_TEST_API`: read, go offline, capture, come back. */
    @Test
    fun `live check`() = runBlocking {
        val url = System.getenv("BIAZU_TEST_API").orEmpty()
        if (url.isEmpty()) return@runBlocking
        check(URI(url).host in setOf("127.0.0.1", "localhost")) { "Only a local backend is allowed" }
        baseUrl = url
        val open = FuelstatApi(url, OkHttpClient(), tokens = NoTokens)
        val registered = assertIs<RegisterResult.SignedIn>(
            open.register("offline-${UUID.randomUUID()}@example.org", "Startwert-4711", open.health().termsVersion, DeviceInfo("Test", "0")),
        )
        token = registered.tokens.accessToken
        try {
            val vehicle = api().createVehicle(VehiclePatch().apply { name = "Golf"; fuelType = FuelType.E5 })
            assertEquals("Golf", api().vehicle(vehicle.id).name)

            baseUrl = "http://127.0.0.1:1/api/v1"
            assertEquals("Golf", api().vehicle(vehicle.id).name)
            assertNotNull(status.servedFromCacheSince.value)
            val fillup = FillupPatch().apply {
                amount = 40.5; unit = "l"; totalCostEur = 70.2; odometerKm = 1000; filledAt = "2026-12-01T08:00:00Z"; isFull = true
            }
            val id = UUID.randomUUID().toString()
            assertEquals(SaveResult.Queued, writer.createFillup(vehicle.id, fillup, id))
            assertEquals(
                SaveResult.Queued,
                writer.createEntry(vehicle.id, EntryPatch().apply { category = "Parken"; amountEur = 4.5; occurredAt = "2026-12-02T08:00:00Z" }),
            )
            assertEquals(SaveResult.Queued, writer.createEntry(UUID.randomUUID().toString(), EntryPatch().apply { category = "Parken"; amountEur = 1.0; occurredAt = "2026-12-02T08:00:00Z" }))

            baseUrl = url
            assertEquals(OutboxRun(2, OutboxRun.End.Done), outbox.flush())
            assertNull(status.servedFromCacheSince.value)
            assertEquals("vehicle_not_found", outbox.entries.first { it?.singleOrNull()?.error != null }!!.single().error?.code)
            // Sending the same entry again creates nothing.
            assertEquals(id, assertIs<SaveResult.Saved>(writer.createFillup(vehicle.id, fillup, id)).id)
            assertEquals(2, api().timeline(vehicle.id).pagination.total)
        } finally {
            api().deleteAccount(registered.user.id)
        }
    }
}

private class RecordingScheduler : OutboxScheduler {
    val delays = mutableListOf<Long>()
    val restarts = mutableListOf<Boolean>()

    override fun schedule(delaySeconds: Long, restart: Boolean) {
        delays += delaySeconds
        if (restart) restarts += true
    }

    override fun cancel() = Unit
}
