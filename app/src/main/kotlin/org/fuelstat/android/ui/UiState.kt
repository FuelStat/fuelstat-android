package org.fuelstat.android.ui

import kotlinx.coroutines.CancellationException

/** State of a screen or section that loads data from the API. [data] stays visible while refreshing. */
data class LoadState<out T>(
    val data: T? = null,
    val loading: Boolean = true,
    val error: UiText? = null,
)

/** Runs an API call and turns failures into text for the user; cancellation passes through. */
suspend inline fun <T> apiResult(block: () -> T): ApiResult<T> = try {
    ApiResult.Ok(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    ApiResult.Failed(e, e.toUiText())
}

sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data class Failed(val cause: Exception, val text: UiText) : ApiResult<Nothing>
}
