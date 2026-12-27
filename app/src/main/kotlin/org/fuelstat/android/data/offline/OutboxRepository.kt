package org.fuelstat.android.data.offline

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.sync.NewEntryKind
import org.fuelstat.core.sync.NewEntryRequest
import org.fuelstat.core.sync.OutboxEntry
import org.fuelstat.core.sync.OutboxError
import org.fuelstat.core.sync.OutboxRun
import org.fuelstat.core.sync.OutboxSender
import org.fuelstat.core.sync.OutboxStatus
import org.fuelstat.core.sync.OutboxStore
import org.fuelstat.core.sync.create
import org.fuelstat.core.sync.retried

/** Client and account of the session; a pair, so that entries never go to the account that signed in next. */
class OutboxSession(val account: String, val api: FuelstatApi)

/** Plans sending while the app is closed. */
interface OutboxScheduler {
    /** [restart] replaces planned work, so that a new entry does not wait for a long backoff of older ones. */
    fun schedule(delaySeconds: Long = 0, restart: Boolean = false)
    fun cancel()
}

/**
 * Entries captured without a connection. They belong to the account that captured them: when the server ends the
 * session they stay and are sent after the same account signed in again.
 */
class OutboxRepository(
    private val dao: OutboxDao,
    /** The current account, null while signed out. */
    private val account: StateFlow<String?>,
    /** Waits for the stored session; null when signed out. */
    private val session: suspend () -> OutboxSession?,
    private val onSent: () -> Unit,
    private val scheduler: OutboxScheduler,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val sender = OutboxSender(now)

    /** Null until loaded; oldest entry first. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val entries: StateFlow<List<OutboxEntry>?> = account
        .flatMapLatest { key -> if (key == null) flowOf(emptyList()) else dao.watch(key).map { rows -> rows.map(::toEntry) } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** Number of entries that would be lost by signing out. */
    suspend fun pendingCount(): Int = account.value?.let { dao.count(it) } ?: 0

    suspend fun enqueue(request: NewEntryRequest) {
        val key = checkNotNull(account.value) { "Signed out" }
        dao.insert(toRow(key, OutboxEntry(request, now())))
        scheduler.schedule(restart = true)
    }

    /** Sends one entry (or all) again now, also those the API refused. Null when signed out. */
    suspend fun retry(id: String? = null): OutboxRun? {
        val key = account.value ?: return null
        val rows = if (id == null) {
            dao.withStatus(key, OutboxStatus.WAITING.name) + dao.withStatus(key, OutboxStatus.FAILED.name)
        } else {
            listOfNotNull(dao.find(id)?.takeIf { it.status != OutboxStatus.SENDING.name })
        }
        rows.forEach { store(key).update(toEntry(it).retried()) }
        return flush()
    }

    suspend fun discard(id: String) = dao.discard(id, OutboxStatus.SENDING.name)

    /** The entry reached the server another way. */
    suspend fun remove(id: String) = dao.delete(id)

    suspend fun clear(account: String) {
        dao.clear(account)
        scheduler.cancel()
    }

    /** Sends in the background as long as the app runs. */
    fun kick() {
        scope.launch {
            try {
                flush()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Broken storage must not crash the app; the entries stay and the next run tries again.
            }
        }
    }

    /** Sends everything that is waiting. The worker passes [plan] = false because it repeats itself. */
    suspend fun flush(plan: Boolean = true): OutboxRun {
        val current = session() ?: return OutboxRun(0, OutboxRun.End.SignedOut)
        var sent = 0
        val run = try {
            sender.run(store(current.account)) { request ->
                current.api.create(request)
                sent++
            }
        } finally {
            // Also after a cancelled run: what was sent is on the server.
            if (sent > 0) onSent()
        }
        if (plan) {
            when (val end = run.end) {
                OutboxRun.End.Offline -> scheduler.schedule()
                is OutboxRun.End.Paused -> scheduler.schedule(end.seconds)
                OutboxRun.End.Done, OutboxRun.End.SignedOut -> Unit
            }
        }
        return run
    }

    private fun store(account: String) = object : OutboxStore {
        override suspend fun nextWaiting(): OutboxEntry? = dao.first(account, OutboxStatus.WAITING.name)?.let(::toEntry)

        override suspend fun update(entry: OutboxEntry) = dao.update(
            id = entry.request.id,
            status = entry.status.name,
            attempts = entry.attempts,
            notBefore = entry.notBeforeMillis,
            errorStatus = entry.error?.httpStatus,
            errorCode = entry.error?.code,
            errorMessage = entry.error?.message,
        )

        override suspend fun remove(id: String) = dao.delete(id)

        override suspend fun resetSending() =
            dao.changeStatus(account, OutboxStatus.SENDING.name, OutboxStatus.WAITING.name)
    }
}

private fun toEntry(row: OutboxRow) = OutboxEntry(
    request = NewEntryRequest(NewEntryKind.entries.first { it.apiValue == row.kind }, row.vehicleId, row.id, row.body),
    createdAtMillis = row.createdAt,
    status = OutboxStatus.valueOf(row.status),
    attempts = row.attempts,
    notBeforeMillis = row.notBefore,
    error = row.errorCode?.let { OutboxError(row.errorStatus ?: 0, it, row.errorMessage) },
)

private fun toRow(account: String, entry: OutboxEntry) = OutboxRow(
    id = entry.request.id,
    account = account,
    kind = entry.request.kind.apiValue,
    vehicleId = entry.request.vehicleId,
    body = entry.request.body,
    createdAt = entry.createdAtMillis,
    status = entry.status.name,
    attempts = entry.attempts,
    notBefore = entry.notBeforeMillis,
    errorStatus = entry.error?.httpStatus,
    errorCode = entry.error?.code,
    errorMessage = entry.error?.message,
)
