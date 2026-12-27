package org.fuelstat.core.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A file delivered by the API (CSV export); [fileName] comes from `Content-Disposition`. */
public class ApiFile(public val fileName: String?, public val contentType: String?, public val bytes: ByteArray)

/**
 * Client for the REST API (`/api/v1`, see `docs/api.md` in FuelStat/fuelstat).
 *
 * The API is the source of truth: this class only transports data, it does not calculate anything.
 * The endpoints are extension functions grouped by area (`VehiclesApi.kt`, `AccountApi.kt` …) built on the
 * `internal` transport functions below.
 *
 * @param baseUrl API base URL, e.g. `https://biazu.de/api/v1` (see [org.fuelstat.core.ServerAddress]).
 * @param clientName value of the `X-Biazu-Client` header, `android/<version>`.
 * @param tokens access token and its renewal; [NoTokens] when signed out.
 * @param cache answers for reading without a connection; null turns this off.
 * @param cacheStatus is told when an answer comes from [cache] and when the server answers again.
 */
public class FuelstatApi(
    baseUrl: String,
    private val client: OkHttpClient,
    private val userAgent: String = "Biazu-Android",
    private val clientName: String = "android/0",
    private val tokens: TokenSource = NoTokens,
    private val cache: ResponseCache? = null,
    private val cacheStatus: CacheStatus = CacheStatus(),
) {
    private val base: HttpUrl = (baseUrl.trimEnd('/') + "/").toHttpUrl()

    /** Absolute address for a path the API delivers, e.g. a signed image (`/api/v1/files/…`). */
    public fun resolveUrl(path: String): String = base.resolve(path)?.toString() ?: path

    internal suspend fun <T> get(
        path: String,
        response: DeserializationStrategy<T>,
        query: Map<String, Any?> = emptyMap(),
        authenticated: Boolean = true,
    ): T {
        val key = if (authenticated && cache != null) cacheKey(path, query) else null
        val text = try {
            execute(path, "GET", null, query, authenticated).text()
        } catch (e: ApiException.Network) {
            return key?.let { readCached(it, response) } ?: throw e
        }
        val value = decode(response, text)
        if (key != null) ignoringErrors { cache?.write(key, text) }
        return value
    }

    /** The stored answer, or null if there is none or this app version cannot read it any more. */
    private suspend fun <T> readCached(key: String, response: DeserializationStrategy<T>): T? = ignoringErrors {
        cache?.read(key)?.let { stored ->
            decode(response, stored.body).also { cacheStatus.servedFromCache(stored.storedAtMillis) }
        }
    }

    /** The cache is only a convenience: a full disk or a broken database must not fail a request. */
    private suspend fun <T> ignoringErrors(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Sends [body] as JSON. Null values in the object are sent as `null` (they clear a field). */
    internal suspend fun <T> send(
        method: String,
        path: String,
        body: JsonObject,
        response: DeserializationStrategy<T>,
        authenticated: Boolean = true,
        headers: Map<String, String> = emptyMap(),
        query: Map<String, Any?> = emptyMap(),
    ): T = decode(response, execute(path, method, body.toString().toRequestBody(JSON), query, authenticated, headers).text())

    /** Like [send], for answers without a body or whose body does not matter. */
    internal suspend fun sendUnit(
        method: String,
        path: String,
        body: JsonObject? = null,
        authenticated: Boolean = true,
        query: Map<String, Any?> = emptyMap(),
    ) {
        val requestBody = when {
            body != null -> body.toString().toRequestBody(JSON)
            method == "DELETE" || method == "GET" -> null
            else -> "{}".toRequestBody(JSON)
        }
        execute(path, method, requestBody, query, authenticated)
    }

    internal suspend fun <T> delete(
        path: String,
        response: DeserializationStrategy<T>,
        query: Map<String, Any?> = emptyMap(),
    ): T = decode(response, execute(path, "DELETE", null, query, authenticated = true).text())

    /** Uploads an image as multipart field `file`. */
    internal suspend fun <T> upload(
        path: String,
        fileName: String,
        contentType: String,
        bytes: ByteArray,
        response: DeserializationStrategy<T>,
    ): T {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", fileName, bytes.toRequestBody(contentType.toMediaType()))
            .build()
        return decode(response, execute(path, "POST", body, emptyMap(), authenticated = true).text())
    }

    internal suspend fun download(path: String, query: Map<String, Any?> = emptyMap()): ApiFile {
        val answer = execute(path, "GET", null, query, authenticated = true, headers = mapOf("Accept" to "*/*"))
        val name = answer.disposition?.let { Regex("filename=\"?([^\";]+)").find(it)?.groupValues?.get(1)?.trim() }
        return ApiFile(name, answer.contentType, answer.bytes)
    }

    private class Answer(
        val status: Int,
        val bytes: ByteArray,
        val contentType: String?,
        val disposition: String?,
        val retryAfter: Int?,
    ) {
        fun text(): String = bytes.toString(Charsets.UTF_8)
    }

    private suspend fun execute(
        path: String,
        method: String,
        body: RequestBody?,
        query: Map<String, Any?>,
        authenticated: Boolean,
        headers: Map<String, String> = emptyMap(),
    ): Answer {
        val url = (base.resolve(path) ?: throw IllegalArgumentException("Invalid path: $path")).newBuilder().apply {
            query.forEach { (name, value) -> if (value != null) addQueryParameter(name, value.toString()) }
        }.build()
        val token = if (authenticated) tokens.accessToken() else null
        val first = call(url, method, body, headers, token)
        if (first.status in 200..299) return first.also { if (authenticated) cacheStatus.reset() }
        val error = first.toException()
        if (token == null || !error.isUnauthorized) throw error
        // The access token of a device session lives 30 minutes: renew it and repeat the request exactly once.
        val renewed = tokens.renew(token) ?: throw error
        val second = call(url, method, body, headers, renewed)
        if (second.status !in 200..299) throw second.toException()
        cacheStatus.reset()
        return second
    }

    private suspend fun call(
        url: HttpUrl,
        method: String,
        body: RequestBody?,
        headers: Map<String, String>,
        token: String?,
    ): Answer {
        val request = Request.Builder().url(url).method(method, body)
            .header("Accept", "application/json")
            .header("User-Agent", userAgent)
            .header("X-Biazu-Client", clientName)
            .apply {
                headers.forEach { (name, value) -> header(name, value) }
                if (token != null) header("Authorization", "Bearer $token")
            }
            .build()
        return try {
            client.newCall(request).await()
        } catch (e: IOException) {
            throw ApiException.Network(e)
        }
    }

    private fun Answer.toException(): ApiException.Http {
        val error = runCatching { FuelstatJson.decodeFromString(ApiErrorBody.serializer(), text()) }.getOrNull()
        return ApiException.Http(status, error?.error ?: "http_$status", error, retryAfter)
    }

    private fun <T> decode(serializer: DeserializationStrategy<T>, text: String): T = try {
        FuelstatJson.decodeFromString(serializer, text)
    } catch (e: SerializationException) {
        throw ApiException.InvalidResponse(e)
    } catch (e: IllegalArgumentException) {
        throw ApiException.InvalidResponse(e)
    }

    /** Runs the call and reads the body on OkHttp's thread, never on the caller's (which may be the main thread). */
    private suspend fun Call.await(): Answer = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            Answer(
                                status = it.code,
                                bytes = it.body.byteStream().use(InputStream::readBytes),
                                contentType = it.header("Content-Type"),
                                disposition = it.header("Content-Disposition"),
                                retryAfter = it.header("Retry-After")?.toIntOrNull(),
                            )
                        }
                    }
                    result.fold(continuation::resume, continuation::resumeWithException)
                }

                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
            },
        )
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
