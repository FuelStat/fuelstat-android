package org.fuelstat.core.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Access token plus, for device sessions, the single-use refresh token. Never log this. */
public data class TokenPair(val accessToken: String, val refreshToken: String?) {
    override fun toString(): String = "TokenPair(***)"
}

/** Supplies the access token of a request and renews it when the server rejects it. */
public interface TokenSource {
    public suspend fun accessToken(): String?

    /**
     * Called after a 401. Returns a token to repeat the request with (once), or null when the session is over.
     * [rejected] is the token the server refused, so that parallel requests renew only once.
     */
    public suspend fun renew(rejected: String): String?
}

/** No session: sign-in, registration, health. */
public object NoTokens : TokenSource {
    override suspend fun accessToken(): String? = null
    override suspend fun renew(rejected: String): String? = null
}

/**
 * Tokens of a device session (docs/api.md, "Gerätesitzungen für Apps").
 *
 * Every refresh token is valid exactly once, so renewals run one at a time and the new pair is persisted with
 * [save] before anyone uses it. The exchange runs in [scope]: leaving a screen must not cancel it between the
 * server's answer and [save], otherwise the only valid refresh token would be lost.
 *
 * @param exchange `POST /auth/session/refresh`.
 * @param onEnded called once when the server ended the session; network errors do not end it.
 */
public class SessionTokens(
    initial: TokenPair,
    private val scope: CoroutineScope,
    private val exchange: suspend (refreshToken: String) -> TokenPair,
    private val save: suspend (TokenPair) -> Unit,
    private val onEnded: suspend () -> Unit,
) : TokenSource {
    private val mutex = Mutex()

    @Volatile
    private var current: TokenPair = initial

    @Volatile
    private var ended = false

    override suspend fun accessToken(): String = current.accessToken

    override suspend fun renew(rejected: String): String? {
        val job = scope.async { runCatching { renewLocked(rejected) } }
        return job.await().getOrThrow()
    }

    /** Replaces the tokens, e.g. after a password change that started a new session. */
    public suspend fun replace(tokens: TokenPair): Unit = mutex.withLock {
        save(tokens)
        current = tokens
    }

    private suspend fun renewLocked(rejected: String): String? = mutex.withLock {
        if (ended) return@withLock null
        // Another request renewed the token while this one was waiting.
        if (current.accessToken != rejected) return@withLock current.accessToken
        val refreshToken = current.refreshToken ?: return@withLock end()
        try {
            val renewed = exchange(refreshToken)
            save(renewed)
            current = renewed
            renewed.accessToken
        } catch (e: ApiException.Http) {
            if (e.status == 401 && e.code != "refresh_token_already_used") end() else throw e
        }
    }

    private suspend fun end(): String? {
        ended = true
        onEnded()
        return null
    }
}
