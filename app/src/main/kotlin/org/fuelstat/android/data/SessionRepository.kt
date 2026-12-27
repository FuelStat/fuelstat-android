package org.fuelstat.android.data

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import org.fuelstat.android.BuildConfig
import org.fuelstat.core.ServerAddress
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.CacheStatus
import org.fuelstat.core.api.DeviceInfo
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.NoTokens
import org.fuelstat.core.api.ResponseCache
import org.fuelstat.core.api.SessionTokens
import org.fuelstat.core.api.TokenPair
import org.fuelstat.core.api.TokenSource
import org.fuelstat.core.api.endCurrentSession
import org.fuelstat.core.api.refreshSession
import org.fuelstat.core.sync.accountKey
import java.util.concurrent.TimeUnit

/** The signed-in account on one server. */
data class Session(val apiBaseUrl: String)

sealed interface SessionState {
    data object Loading : SessionState

    /** [expired] is true when the server ended the session (signed out elsewhere, password changed). */
    data class SignedOut(val expired: Boolean = false) : SessionState

    data class SignedIn(val session: Session) : SessionState
}

private val Context.sessionStore by preferencesDataStore(name = "session")

/**
 * Holds the device session: server address, access token and refresh token.
 *
 * Both tokens are stored only encrypted with a Keystore key ([TokenCipher]) and are never logged.
 */
class SessionRepository(
    context: Context,
    private val scope: CoroutineScope,
    /** Storage for offline reading of one account (see [accountKey]). */
    private val responseCache: (account: String) -> ResponseCache? = { null },
) {
    private val store = context.applicationContext.sessionStore
    private val cipher = TokenCipher()
    private val state = MutableStateFlow<SessionState>(SessionState.Loading)
    private var tokens: SessionTokens? = null
    private var client: FuelstatApi? = null
    private val currentAccount = MutableStateFlow<String?>(null)

    /** Removes everything that belongs to the account (cache, reminders, widgets); runs before the state changes. */
    private val cleanups = mutableListOf<suspend () -> Unit>()

    private val accountCleanups = mutableListOf<suspend (account: String, expired: Boolean) -> Unit>()

    val sessionState: StateFlow<SessionState> = state.asStateFlow()

    /** Key of the signed-in account for data stored on the device; null while signed out. */
    val account: StateFlow<String?> = currentAccount.asStateFlow()

    /** Tells whether the shown data comes from the cache ("Stand von …"). */
    val cacheStatus = CacheStatus()
    private val outdated = MutableStateFlow(false)

    /** True after the server refused a request because this app version is too old (426). */
    val appOutdated: StateFlow<Boolean> = outdated.asStateFlow()

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request()).also { if (it.code == 426) outdated.value = true }
        }
        .build()

    /** Shown in the list of signed-in devices; the model name only, nothing that identifies this device. */
    val device: DeviceInfo = DeviceInfo(
        name = listOf(Build.MANUFACTURER.replaceFirstChar(Char::uppercase), Build.MODEL).distinct().joinToString(" ").take(60),
        appVersion = BuildConfig.VERSION_NAME,
    )

    private val userAgent = "Biazu-Android/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})"

    init {
        scope.launch {
            val prefs = store.data.first()
            val baseUrl = prefs[KEY_SERVER]?.let(ServerAddress::current)
            val access = prefs[KEY_TOKEN]?.let(cipher::decrypt)
            if (baseUrl != null && access != null) {
                start(baseUrl, TokenPair(access, prefs[KEY_REFRESH_TOKEN]?.let(cipher::decrypt)))
            } else {
                state.value = SessionState.SignedOut()
            }
        }
    }

    /** Server used last, to prefill the sign-in screen. */
    suspend fun lastServer(): String =
        store.data.first()[KEY_SERVER]?.let(ServerAddress::current) ?: ServerAddress.DEFAULT_API_BASE_URL

    /** Remembers the chosen server before the first sign-in, so links from its registration and reset mails are accepted. */
    suspend fun rememberServer(apiBaseUrl: String) {
        if (state.value is SessionState.SignedOut) store.edit { it[KEY_SERVER] = apiBaseUrl }
    }

    fun resetAppOutdated() {
        outdated.value = false
    }

    /** Waits until the stored session is loaded; for workers, widgets and tiles that run without the UI. */
    suspend fun awaitSession(): Session? =
        (sessionState.first { it != SessionState.Loading } as? SessionState.SignedIn)?.session

    suspend fun signIn(apiBaseUrl: String, tokenPair: TokenPair) {
        store.edit { it[KEY_SERVER] = apiBaseUrl }
        save(tokenPair)
        start(apiBaseUrl, tokenPair)
    }

    /** Keeps this device signed in during [call] (password change), which ends all previous sessions. */
    suspend fun replaceTokens(call: suspend () -> TokenPair) {
        tokens?.replaceWith(call)
    }

    /** Signs out here and, if the server can be reached, ends the device session there. */
    suspend fun signOut() {
        client?.let { api -> withTimeoutOrNull(5_000) { runCatching { api.endCurrentSession() } } }
        clear(expired = false)
    }

    /** Forgets the session without telling the server, e.g. after the account was deleted. */
    suspend fun clearSession() = clear(expired = false)

    fun onSignOut(cleanup: suspend () -> Unit) {
        cleanups += cleanup
    }

    /** Like [onSignOut]; `expired` is true when the server ended the session and the user did not decide it. */
    fun onAccountEnded(cleanup: suspend (account: String, expired: Boolean) -> Unit) {
        accountCleanups += cleanup
    }

    /** Client without a token, for sign-in, registration and mail links. */
    fun publicApi(apiBaseUrl: String): FuelstatApi = client(apiBaseUrl, NoTokens)

    /** Client of the current session. It renews the access token itself. */
    fun api(): FuelstatApi = client ?: throw ApiException.Http(401, "missing_token", null)

    private fun client(baseUrl: String, source: TokenSource, cache: ResponseCache? = null) =
        FuelstatApi(baseUrl, httpClient, userAgent, "android/${BuildConfig.VERSION_NAME}", source, cache, cacheStatus)

    private fun start(apiBaseUrl: String, tokenPair: TokenPair) {
        val source = SessionTokens(
            initial = tokenPair,
            scope = scope,
            exchange = { publicApi(apiBaseUrl).refreshSession(it, BuildConfig.VERSION_NAME) },
            save = ::save,
            onEnded = { clear(expired = true) },
        )
        tokens = source
        val key = accountKey(apiBaseUrl, tokenPair.accessToken)
        client = client(apiBaseUrl, source, responseCache(key))
        currentAccount.value = key
        state.value = SessionState.SignedIn(Session(apiBaseUrl))
    }

    private suspend fun save(tokenPair: TokenPair) {
        store.edit { prefs ->
            prefs[KEY_TOKEN] = cipher.encrypt(tokenPair.accessToken)
            val refresh = tokenPair.refreshToken
            if (refresh != null) prefs[KEY_REFRESH_TOKEN] = cipher.encrypt(refresh) else prefs.remove(KEY_REFRESH_TOKEN)
        }
    }

    private suspend fun clear(expired: Boolean) {
        store.edit {
            it.remove(KEY_TOKEN)
            it.remove(KEY_REFRESH_TOKEN)
        }
        tokens = null
        client = null
        val endedAccount = currentAccount.value
        currentAccount.value = null
        cacheStatus.reset()
        cleanups.forEach { runCatching { it() } }
        if (endedAccount != null) accountCleanups.forEach { runCatching { it(endedAccount, expired) } }
        state.value = SessionState.SignedOut(expired)
    }

    private companion object {
        val KEY_SERVER = stringPreferencesKey("api_base_url")
        val KEY_TOKEN = stringPreferencesKey("token_encrypted")
        val KEY_REFRESH_TOKEN = stringPreferencesKey("refresh_token_encrypted")
    }
}
