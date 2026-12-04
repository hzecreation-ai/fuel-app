package app.fuel.network.common

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.request
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Fabrique du client HTTP partagé (moteur OkHttp en production, `MockEngine` dans les tests).
 * Aucun journal des requêtes : rien ne doit fuiter (coordonnées, clé Intervals.icu — ENF-3/ENF-5).
 */
object HttpClientFactory {
    const val CONNECT_TIMEOUT_MS: Long = 10_000
    const val SOCKET_TIMEOUT_MS: Long = 10_000
    const val REQUEST_TIMEOUT_MS: Long = 15_000

    /** JSON tolérant : les services ajoutent des champs sans prévenir. */
    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    fun create(engine: HttpClientEngine = OkHttp.create(), requestTimeoutMs: Long = REQUEST_TIMEOUT_MS): HttpClient =
        HttpClient(engine) {
            // Les statuts hors 2xx sont traités par [safeRequest], pas par des exceptions.
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = minOf(CONNECT_TIMEOUT_MS, requestTimeoutMs)
                socketTimeoutMillis = minOf(SOCKET_TIMEOUT_MS, requestTimeoutMs)
                requestTimeoutMillis = requestTimeoutMs
            }
        }
}

/**
 * GET puis décodage du corps, sans jamais lever d'exception (hors annulation de la coroutine appelante).
 * [decode] reçoit le corps texte d'une réponse 2xx ; s'il lève, la réponse est jugée invalide.
 */
internal suspend fun <T> HttpClient.safeGet(
    url: String,
    block: HttpRequestBuilder.() -> Unit = {},
    decode: (String) -> NetworkResult<T>
): NetworkResult<T> = safeRequest(HttpMethod.Get, url, block, decode)

/**
 * Requête sûre commune GET / POST / DELETE (ticket 054, ADR 008 § 4) : même contrat que [safeGet] pour toute
 * méthode. Aucun texte de réponse ne remonte dans l'erreur (il pourrait contenir un jeton ou un code).
 */
internal suspend fun <T> HttpClient.safeRequest(
    method: HttpMethod,
    url: String,
    block: HttpRequestBuilder.() -> Unit = {},
    decode: (String) -> NetworkResult<T>
): NetworkResult<T> {
    val status: Int
    val body: String
    val retryAfter: String?
    try {
        val response = request(url) {
            this.method = method
            block()
        }
        status = response.status.value
        body = response.bodyAsText()
        retryAfter = response.headers[HttpHeaders.RetryAfter]
    } catch (e: HttpRequestTimeoutException) {
        return NetworkResult.Failure(NetworkError.Timeout)
    } catch (e: ConnectTimeoutException) {
        return NetworkResult.Failure(NetworkError.Timeout)
    } catch (e: SocketTimeoutException) {
        return NetworkResult.Failure(NetworkError.Timeout)
    } catch (e: java.net.SocketTimeoutException) {
        return NetworkResult.Failure(NetworkError.Timeout)
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        return NetworkResult.Failure(NetworkError.NoNetwork)
    } catch (e: Exception) {
        return NetworkResult.Failure(NetworkError.Unexpected)
    }
    return when {
        status in 200..299 -> try {
            decode(body)
        } catch (e: SerializationException) {
            NetworkResult.Failure(NetworkError.InvalidResponse)
        } catch (e: IllegalArgumentException) {
            NetworkResult.Failure(NetworkError.InvalidResponse)
        }

        status == 401 || status == 403 -> NetworkResult.Failure(NetworkError.Unauthorized)

        status == 429 -> NetworkResult.Failure(NetworkError.RateLimited(retryAfter?.trim()?.toLongOrNull()))

        else -> NetworkResult.Failure(NetworkError.Http(status))
    }
}
