package org.fuelstat.core.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.fuelstat.core.api.ApiErrorBody
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.FillupPatch
import java.io.IOException
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class OutboxTest {
    private var now = 1_000_000L
    private val store = MemoryStore()
    private val sender = OutboxSender { now }
    private val sent = mutableListOf<String>()

    @Test
    fun `sends in order and removes what the server has`() = runTest {
        store.add("a", "b", "c")
        val run = sender.run(store) { sent += it.id }
        assertEquals(OutboxRun(3, OutboxRun.End.Done), run)
        assertEquals(listOf("a", "b", "c"), sent)
        assertEquals(emptyList(), store.entries)
    }

    @Test
    fun `stops without a connection and keeps everything waiting`() = runTest {
        store.add("a", "b")
        val run = sender.run(store) { sent += it.id; throw ApiException.Network(IOException()) }
        assertEquals(OutboxRun(0, OutboxRun.End.Offline), run)
        assertEquals(listOf("a"), sent)
        assertEquals(listOf(OutboxStatus.WAITING, OutboxStatus.WAITING), store.entries.map { it.status })
        assertEquals(0, store.entries[0].attempts)
    }

    @Test
    fun `a refused entry keeps its text and does not block the next`() = runTest {
        store.add("a", "b")
        val run = sender.run(store) { if (it.id == "a") throw http(409, "vehicle_archived", "Archiviert.") else sent += it.id }
        assertEquals(OutboxRun(1, OutboxRun.End.Done), run)
        val left = store.entries.single()
        assertEquals(OutboxStatus.FAILED, left.status)
        assertEquals(OutboxError(409, "vehicle_archived", "Archiviert."), left.error)

        assertEquals(OutboxRun(0, OutboxRun.End.Done), sender.run(store) { sent += it.id })
        store.update(left.retried())
        assertEquals(1, sender.run(store) { sent += it.id }.sent)
        assertEquals(listOf("b", "a"), sent)
    }

    @Test
    fun `401 stops and keeps the entry`() = runTest {
        store.add("a", "b")
        assertEquals(OutboxRun.End.SignedOut, sender.run(store) { throw http(401, "invalid_token") }.end)
        assertEquals(listOf(OutboxStatus.WAITING, OutboxStatus.WAITING), store.entries.map { it.status })
    }

    @Test
    fun `Retry-After pauses the whole queue even when the user retries`() = runTest {
        store.add("a", "b")
        val run = sender.run(store) { throw http(429, "too_many_requests", retryAfter = 120) }
        assertEquals(OutboxRun.End.Paused(120), run.end)
        store.update(store.entries[0].retried())
        now += 60_000
        assertEquals(OutboxRun.End.Paused(60), sender.run(store) { sent += it.id }.end)
        assertEquals(emptyList(), sent)
        now += 60_000
        assertEquals(2, sender.run(store) { sent += it.id }.sent)
    }

    @Test
    fun `an entry the server cannot handle steps aside after five attempts`() = runTest {
        store.add("a", "b")
        val pauses = mutableListOf<Long>()
        var end: OutboxRun.End
        do {
            end = sender.run(store) { if (it.id == "a") throw http(500, "internal_error") else sent += it.id }.end
            if (end is OutboxRun.End.Paused) {
                pauses += end.seconds
                now += end.seconds * 1000
            }
        } while (end is OutboxRun.End.Paused)
        assertEquals(listOf(30L, 60L, 120L, 240L), pauses)
        assertEquals(listOf("b"), sent)
        assertEquals(OutboxStatus.FAILED, store.entries.single().status)
    }

    @Test
    fun `server load never turns into a failure`() {
        assertIs<OutboxStep.Pause>(stepAfter(http(503, "server_busy"), attempts = 99))
        assertIs<OutboxStep.Pause>(stepAfter(http(409, "idempotency_in_progress", retryAfter = 2), attempts = 99))
        assertIs<OutboxStep.Pause>(stepAfter(http(426, "app_update_required"), attempts = 99))
        assertIs<OutboxStep.Refused>(stepAfter(http(404, "vehicle_not_found"), 0))
        assertIs<OutboxStep.Pause>(stepAfter(ApiException.InvalidResponse(), 0))
    }

    @Test
    fun `a pause far in the future is ignored`() {
        val entry = store.entry("a").copy(notBeforeMillis = now + 48L * 3600 * 1000)
        assertEquals(0, entry.remainingPause(now))
    }

    @Test
    fun `an interrupted run leaves the entry waiting`() = runTest {
        store.add("a")
        val job = async { sender.run(store) { awaitCancellation() } }
        runCurrent()
        assertEquals(OutboxStatus.SENDING, store.entries.single().status)
        job.cancel(CancellationException("stopped"))
        runCurrent()
        assertEquals(OutboxStatus.WAITING, store.entries.single().status)
    }

    @Test
    fun `entries left sending by a killed process are sent again`() = runTest {
        store.entries += store.entry("a").copy(status = OutboxStatus.SENDING)
        assertEquals(1, sender.run(store) { sent += it.id }.sent)
    }

    @Test
    fun `an entry discarded while sending does not come back`() = runTest {
        store.add("a")
        sender.run(store) { store.remove("a"); throw http(400, "invalid_amount") }
        assertNull(store.entries.firstOrNull())
    }

    @Test
    fun `request keeps cleared fields and the client id`() {
        val request = FillupPatch().apply { amount = 40.5; station = null }.toRequest("v1", "id1")
        assertEquals("""{"amount":40.5,"station":null,"vehicleId":"v1","id":"id1"}""", request.body)
    }

    @Test
    fun `account key contains server and user`() {
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"sub":"u1","exp":1}""".toByteArray())
        assertEquals("https://x/api/v1|u1", accountKey("https://x/api/v1", "h.$payload.s"))
        assertEquals("https://x/api/v1|", accountKey("https://x/api/v1", "opaque"))
    }

    private fun http(status: Int, code: String, message: String? = null, retryAfter: Int? = null) =
        ApiException.Http(status, code, ApiErrorBody(code, message = message), retryAfter)
}

private class MemoryStore : OutboxStore {
    val entries = mutableListOf<OutboxEntry>()

    fun entry(id: String) = OutboxEntry(NewEntryRequest(NewEntryKind.FILLUP, "v", id, "{}"), createdAtMillis = 0)
    fun add(vararg ids: String) = ids.forEach { entries += entry(it) }

    override suspend fun nextWaiting() = entries.firstOrNull { it.status == OutboxStatus.WAITING }
    override suspend fun update(entry: OutboxEntry) {
        val index = entries.indexOfFirst { it.request.id == entry.request.id }
        if (index >= 0) entries[index] = entry
    }
    override suspend fun remove(id: String) {
        entries.removeAll { it.request.id == id }
    }
    override suspend fun resetSending() =
        entries.replaceAll { if (it.status == OutboxStatus.SENDING) it.copy(status = OutboxStatus.WAITING) else it }
}
