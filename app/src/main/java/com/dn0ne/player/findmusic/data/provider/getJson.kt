package com.dn0ne.player.findmusic.data.provider

import android.util.Log
import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.channels.UnresolvedAddressException

internal const val LOG_TAG = "Find Music"
internal const val SEARCH_TIMEOUT_MILLIS = 20_000L

/** Falls back to defaults on nulls, so one odd track doesn't lose the whole page. */
internal val providerJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

internal suspend inline fun <reified T> HttpClient.getJson(
    url: String,
    crossinline readError: (status: HttpStatusCode, body: String) -> DataError.Network =
        { status, _ -> status.toNetworkError() },
    crossinline block: HttpRequestBuilder.() -> Unit
): Result<T, DataError.Network> {
    return try {
        val response = get(url) {
            timeout { requestTimeoutMillis = SEARCH_TIMEOUT_MILLIS }
            block()
        }

        if (response.status.isSuccess()) {
            Result.Success(providerJson.decodeFromString<T>(response.bodyAsText()))
        } else {
            Result.Error(readError(response.status, response.bodyAsText()))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: UnresolvedAddressException) {
        Result.Error(DataError.Network.NoInternet)
    } catch (_: HttpRequestTimeoutException) {
        Result.Error(DataError.Network.RequestTimeout)
    } catch (e: IOException) {
        Log.d(LOG_TAG, e.message, e)
        Result.Error(DataError.Network.Unknown)
    } catch (e: Exception) {
        Log.d(LOG_TAG, e.message, e)
        Result.Error(DataError.Network.ParseError)
    }
}

internal fun HttpStatusCode.toNetworkError(): DataError.Network = when (this) {
    HttpStatusCode.BadRequest -> DataError.Network.BadRequest
    HttpStatusCode.Unauthorized -> DataError.Network.Unauthorized
    HttpStatusCode.Forbidden -> DataError.Network.Forbidden
    HttpStatusCode.NotFound -> DataError.Network.NotFound
    HttpStatusCode.RequestTimeout -> DataError.Network.RequestTimeout
    HttpStatusCode.InternalServerError -> DataError.Network.InternalServerError
    HttpStatusCode.TooManyRequests,
    HttpStatusCode.BadGateway,
    HttpStatusCode.ServiceUnavailable,
    HttpStatusCode.GatewayTimeout -> DataError.Network.ServiceUnavailable

    else -> DataError.Network.Unknown
}
