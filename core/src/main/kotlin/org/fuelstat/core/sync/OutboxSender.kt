package org.fuelstat.core.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Storage of the outbox of one account. */
public interface OutboxStore {
    /** Oldest entry with [OutboxStatus.WAITING]. */
    public suspend fun nextWaiting(): OutboxEntry?

    /** Writes status, attempts, pause and error; does nothing if the entry was discarded meanwhile. */
    public suspend fun update(entry: OutboxEntry)
    public suspend fun remove(id: String)

    /** Entries left in [OutboxStatus.SENDING] by a process that was killed wait again. */
    public suspend fun resetSending()
}

/** Result of a run. [sent] is the number of entries the server has now. */
public data class OutboxRun(val sent: Int, val end: End) {
    public sealed interface End {
        /** Nothing is waiting any more; refused entries may be left. */
        public data object Done : End
        public data object Offline : End
        public data object SignedOut : End
        public data class Paused(val seconds: Long) : End
    }
}

/**
 * Sends waiting entries one at a time, oldest first. Only one run is active at any time; a second caller waits and
 * then finds what is left. Nothing gets lost or doubled when a run is interrupted: an entry is removed only after the
 * server confirmed it, and its ID makes a repetition harmless.
 */
public class OutboxSender(private val now: () -> Long = System::currentTimeMillis) {
    private val mutex = Mutex()

    public suspend fun run(store: OutboxStore, send: suspend (NewEntryRequest) -> Unit): OutboxRun =
        mutex.withLock { runLocked(store, send) }

    private suspend fun runLocked(store: OutboxStore, send: suspend (NewEntryRequest) -> Unit): OutboxRun {
        store.resetSending()
        var sent = 0
        while (true) {
            val entry = store.nextWaiting() ?: return OutboxRun(sent, OutboxRun.End.Done)
            val pause = entry.remainingPause(now())
            if (pause > 0) return OutboxRun(sent, OutboxRun.End.Paused(pause))
            when (val step = attempt(store, entry, send)) {
                null -> sent++
                is OutboxStep.Refused -> Unit
                is OutboxStep.Pause -> return OutboxRun(sent, OutboxRun.End.Paused(step.seconds))
                OutboxStep.Offline -> return OutboxRun(sent, OutboxRun.End.Offline)
                OutboxStep.SignedOut -> return OutboxRun(sent, OutboxRun.End.SignedOut)
            }
        }
    }

    /** Null when the server has the entry. */
    private suspend fun attempt(store: OutboxStore, entry: OutboxEntry, send: suspend (NewEntryRequest) -> Unit): OutboxStep? {
        store.update(entry.copy(status = OutboxStatus.SENDING))
        val step = try {
            send(entry.request)
            null
        } catch (e: CancellationException) {
            withContext(NonCancellable) { store.update(entry) }
            throw e
        } catch (e: Exception) {
            stepAfter(e, entry.attempts)
        }
        withContext(NonCancellable) {
            if (step == null) store.remove(entry.request.id) else store.update(entry.after(step, now()))
        }
        return step
    }
}
