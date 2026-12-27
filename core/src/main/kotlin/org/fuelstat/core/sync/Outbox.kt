package org.fuelstat.core.sync

import org.fuelstat.core.api.ApiException

public enum class OutboxStatus {
    /** Is sent with the next run. */
    WAITING,
    SENDING,

    /** The API refused it. Only the user can send it again or discard it. */
    FAILED,
}

/** Last answer of the API to an entry; [message] is its German text, if it sent one. */
public data class OutboxError(val httpStatus: Int, val code: String, val message: String?)

/** An entry captured on this device that the server does not have yet. */
public data class OutboxEntry(
    val request: NewEntryRequest,
    val createdAtMillis: Long,
    val status: OutboxStatus = OutboxStatus.WAITING,
    /** Attempts that failed because of a fault of the server; waiting on request (429, 503) does not count. */
    val attempts: Int = 0,
    val notBeforeMillis: Long = 0,
    val error: OutboxError? = null,
)

/** What happens after an attempt to send an entry. */
public sealed interface OutboxStep {
    /** Refused for good: keep it with the text and go on with the next entry. */
    public data class Refused(val error: OutboxError) : OutboxStep

    /** Nothing gets through at the moment: keep the entry waiting and stop for [seconds]. */
    public data class Pause(val error: OutboxError, val seconds: Long, val countsAsAttempt: Boolean) : OutboxStep

    /** No connection: stop until there is one. */
    public data object Offline : OutboxStep

    /** The session is over: stop until the user signed in again. */
    public data object SignedOut : OutboxStep
}

/** Rules for repeating; [attempts] as in [OutboxEntry.attempts], without the current one. */
public fun stepAfter(error: Exception, attempts: Int): OutboxStep = when (error) {
    is ApiException.Network -> OutboxStep.Offline
    is ApiException.Http -> stepAfterHttp(error, attempts)
    // The answer was not from the API, e.g. the sign-in page of a public Wi-Fi.
    is ApiException.InvalidResponse -> serverFault(OutboxError(0, INVALID_RESPONSE, null), attempts)
    else -> OutboxStep.Refused(OutboxError(0, UNEXPECTED, null))
}

private fun stepAfterHttp(e: ApiException.Http, attempts: Int): OutboxStep {
    val error = OutboxError(e.status, e.code, e.body?.message?.takeIf(String::isNotBlank))
    fun pause(defaultSeconds: Long) = OutboxStep.Pause(
        error,
        (e.retryAfterSeconds?.toLong() ?: defaultSeconds).coerceIn(1, MAX_PAUSE_SECONDS),
        countsAsAttempt = false,
    )
    return when {
        e.status == 401 -> OutboxStep.SignedOut
        e.status == 429 || e.status == 503 -> pause(60)
        e.code == "idempotency_in_progress" -> pause(2)
        // Every request is refused until the app is updated, so the entries themselves are fine.
        e.status == 426 -> pause(15 * 60)
        e.status == 408 || e.status >= 500 -> serverFault(error, attempts)
        else -> OutboxStep.Refused(error)
    }
}

/** After [MAX_ATTEMPTS] the entry steps aside, so that one the server cannot handle does not block the others. */
private fun serverFault(error: OutboxError, attempts: Int): OutboxStep =
    if (attempts + 1 >= MAX_ATTEMPTS) {
        OutboxStep.Refused(error)
    } else {
        OutboxStep.Pause(error, 30L shl attempts.coerceIn(0, 6), countsAsAttempt = true)
    }

/** The entry as it is stored after [step]. */
public fun OutboxEntry.after(step: OutboxStep, nowMillis: Long): OutboxEntry = when (step) {
    is OutboxStep.Refused -> copy(status = OutboxStatus.FAILED, error = step.error, notBeforeMillis = 0)
    is OutboxStep.Pause -> copy(
        status = OutboxStatus.WAITING,
        error = step.error,
        attempts = if (step.countsAsAttempt) attempts + 1 else attempts,
        notBeforeMillis = nowMillis + step.seconds * 1000,
    )
    OutboxStep.Offline, OutboxStep.SignedOut -> copy(status = OutboxStatus.WAITING)
}

/** The user wants to send now. A pause the server asked for (429, 503) still counts. */
public fun OutboxEntry.retried(): OutboxEntry {
    val askedToWait = status == OutboxStatus.WAITING && (error?.httpStatus == 429 || error?.httpStatus == 503)
    return if (askedToWait) this else copy(status = OutboxStatus.WAITING, attempts = 0, notBeforeMillis = 0, error = null)
}

/** Seconds to wait before sending; a pause far in the future means that the clock was changed and is ignored. */
internal fun OutboxEntry.remainingPause(nowMillis: Long): Long {
    val millis = notBeforeMillis - nowMillis
    return if (millis <= 0 || millis > MAX_PAUSE_SECONDS * 1000) 0 else (millis + 999) / 1000
}

public const val INVALID_RESPONSE: String = "invalid_response"
public const val UNEXPECTED: String = "unexpected"

private const val MAX_ATTEMPTS = 5
private const val MAX_PAUSE_SECONDS = 24 * 60 * 60L
