package app.fuel.network.intervals

import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.common.safeRequest
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Parameters
import java.net.URLDecoder
import java.net.URLEncoder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * Paramètres du flux OAuth d'Intervals.icu à confirmer par l'essai réel du lot 0 (ADR 008 § 1.3 et 1.6) : on les
 * envoie par défaut (forme standard RFC 6749) ; si Intervals.icu en refuse un, on le retire ici, en un seul endroit.
 *
 * @property sendResponseType `response_type=code` dans l'URL d'autorisation (non cité par le guide d'Intervals.icu).
 * @property sendRedirectUriOnExchange `redirect_uri` dans le corps de l'échange du code.
 * @property sendGrantType `grant_type=authorization_code` dans le corps de l'échange du code.
 */
data class IntervalsOAuthParameters(
    val sendResponseType: Boolean = true,
    val sendRedirectUriOnExchange: Boolean = true,
    val sendGrantType: Boolean = true
)

/**
 * Jeton reçu d'Intervals.icu après l'échange du code (ADR 008 § 1.7), déjà validé : `token_type` Bearer,
 * [accessToken] de 8 à 512 caractères sans espace, [athleteId] présent. [toString] masque le jeton.
 *
 * @property scope droits accordés, tels que reçus (ex. `CALENDAR:READ`).
 */
class IntervalsTokenGrant(val accessToken: String, val athleteId: String, val athleteName: String?, val scope: String) {
    /** Le jeton permet de lire les séances planifiées (`CALENDAR:READ` ou `CALENDAR:WRITE`, qui l'inclut). */
    val canReadCalendar: Boolean get() = IntervalsOAuthClient.grantsCalendarRead(scope)

    override fun toString(): String =
        "IntervalsTokenGrant(accessToken=***, athleteId=$athleteId, athleteName=***, scope=$scope)"
}

/**
 * Paramètres d'un retour vers l'adresse de retour de l'appli (ADR 008 § 1.4-1.5), lus sans rien valider : les
 * contrôles (`state`, âge de la tentative, erreur, code) sont faits par l'appli dans l'ordre de l'ADR. [toString]
 * masque le code et le `state`.
 */
class IntervalsRedirect(val code: String?, val state: String?, val error: String?) {
    override fun toString(): String = "IntervalsRedirect(code=***, state=***, error=$error)"

    companion object {
        /**
         * Lit [uri] s'il vise exactement [redirectUri] (schéma, chemin ; casse du schéma ignorée), sinon `null`.
         * Une valeur répétée garde la première occurrence ; fragment ignoré.
         */
        fun parse(uri: String, redirectUri: String): IntervalsRedirect? {
            val withoutFragment = uri.substringBefore('#')
            val base = withoutFragment.substringBefore('?')
            if (!sameRedirect(base, redirectUri)) return null
            val query = withoutFragment.substringAfter('?', missingDelimiterValue = "")
            val params = mutableMapOf<String, String>()
            query.split('&').filter { it.isNotEmpty() }.forEach { pair ->
                val name = decode(pair.substringBefore('=')) ?: return@forEach
                val value = decode(pair.substringAfter('=', missingDelimiterValue = "")) ?: return@forEach
                params.putIfAbsent(name, value)
            }
            return IntervalsRedirect(
                code = params["code"]?.takeIf { it.isNotBlank() },
                state = params["state"]?.takeIf { it.isNotEmpty() },
                error = params["error"]?.takeIf { it.isNotBlank() }
            )
        }

        private fun sameRedirect(base: String, redirectUri: String): Boolean {
            val scheme = base.substringBefore(':', missingDelimiterValue = "")
            val expectedScheme = redirectUri.substringBefore(':', missingDelimiterValue = "")
            return scheme.isNotEmpty() &&
                scheme.equals(expectedScheme, ignoreCase = true) &&
                base.substringAfter(':') == redirectUri.substringAfter(':')
        }

        private fun decode(text: String): String? = try {
            URLDecoder.decode(text, Charsets.UTF_8.name())
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}

/**
 * Connexion OAuth à Intervals.icu en client public avec PKCE, **sans secret client** (ticket 054, ADR 008) :
 * construction de l'URL d'autorisation, échange du code, révocation. Ne lève jamais d'exception (hors annulation) :
 * les échecs sont des [NetworkResult.Failure] typés, sans texte de réponse.
 *
 * Guide officiel (forum « Intervals.icu OAuth support », lu le 04/12/2026) : autorisation
 * `GET https://intervals.icu/oauth/authorize`, échange `POST https://intervals.icu/api/oauth/token` dans les 2 minutes,
 * révocation `DELETE https://intervals.icu/api/v1/disconnect-app` avec le Bearer.
 */
class IntervalsOAuthClient(
    private val httpClient: HttpClient,
    private val parameters: IntervalsOAuthParameters = IntervalsOAuthParameters(),
    private val baseUrl: String = IntervalsClient.BASE_URL
) {
    /**
     * URL d'autorisation à ouvrir dans le navigateur (ADR 008 § 1.3) : jamais de `client_secret`, droit
     * [SCOPE] seulement, valeurs encodées.
     */
    fun authorizationUrl(clientId: String, redirectUri: String, state: String, codeChallenge: String): String {
        val query = buildList {
            add("client_id" to clientId)
            add("redirect_uri" to redirectUri)
            if (parameters.sendResponseType) add("response_type" to "code")
            add("scope" to SCOPE)
            add("state" to state)
            add("code_challenge" to codeChallenge)
            add("code_challenge_method" to Pkce.METHOD)
        }.joinToString("&") { (name, value) -> "$name=${encode(value)}" }
        return "$baseUrl$AUTHORIZE_PATH?$query"
    }

    /**
     * Échange du [code] contre un jeton (ADR 008 § 1.6-1.7), formulaire `application/x-www-form-urlencoded`, **sans
     * `client_secret`**. Réponse incomplète ou incohérente (type, jeton, athlète) : `InvalidResponse`. Le droit
     * accordé n'est pas contrôlé ici : voir [IntervalsTokenGrant.canReadCalendar] (le jeton doit alors être révoqué).
     */
    suspend fun exchange(
        clientId: String,
        code: String,
        codeVerifier: String,
        redirectUri: String
    ): NetworkResult<IntervalsTokenGrant> {
        if (clientId.isBlank() || code.isBlank() || !Pkce.isValidVerifier(codeVerifier)) {
            return NetworkResult.Failure(NetworkError.InvalidRequest)
        }
        val form = Parameters.build {
            append("client_id", clientId)
            append("code", code)
            append("code_verifier", codeVerifier)
            if (parameters.sendRedirectUriOnExchange) append("redirect_uri", redirectUri)
            if (parameters.sendGrantType) append("grant_type", "authorization_code")
        }
        return httpClient.safeRequest(
            method = HttpMethod.Post,
            url = "$baseUrl$TOKEN_PATH",
            block = { setBody(FormDataContent(form)) }
        ) { body -> decodeGrant(body) }
    }

    /** Révocation du jeton (ADR 008 § 4) : `DELETE /api/v1/disconnect-app`, tentative unique (pas de relance). */
    suspend fun revoke(token: IntervalsAuth.Bearer): NetworkResult<Unit> {
        if (!token.isWellFormed()) return NetworkResult.Failure(NetworkError.InvalidRequest)
        return httpClient.safeRequest(
            method = HttpMethod.Delete,
            url = "$baseUrl$DISCONNECT_PATH",
            block = { header(HttpHeaders.Authorization, token.headerValue()) }
        ) { NetworkResult.Success(Unit) }
    }

    private fun decodeGrant(body: String): NetworkResult<IntervalsTokenGrant> {
        val dto = HttpClientFactory.json.decodeFromString(TokenDto.serializer(), body)
        val token = dto.accessToken
        val athleteId = (dto.athlete?.id as? JsonPrimitive)?.content?.trim()
        val valid = dto.tokenType.equals("Bearer", ignoreCase = true) &&
            token != null && IntervalsAuth.isValidAccessToken(token) &&
            !athleteId.isNullOrEmpty() && athleteId.length <= MAX_ATHLETE_ID
        if (!valid) return NetworkResult.Failure(NetworkError.InvalidResponse)
        return NetworkResult.Success(
            IntervalsTokenGrant(
                accessToken = token!!,
                athleteId = athleteId!!,
                athleteName = dto.athlete?.name?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_NAME),
                scope = dto.scope.orEmpty().trim()
            )
        )
    }

    @Serializable
    private class TokenDto(
        @SerialName("token_type") val tokenType: String? = null,
        @SerialName("access_token") val accessToken: String? = null,
        val scope: String? = null,
        val athlete: AthleteDto? = null
    )

    @Serializable
    private class AthleteDto(val id: JsonElement? = null, val name: String? = null)

    companion object {
        /** Seul droit demandé (ADR 008 § 2, moindre privilège). */
        const val SCOPE = "CALENDAR:READ"

        const val AUTHORIZE_PATH = "/oauth/authorize"
        const val TOKEN_PATH = "/api/oauth/token"
        const val DISCONNECT_PATH = "/api/v1/disconnect-app"

        private const val MAX_ATHLETE_ID = 64
        private const val MAX_NAME = 200

        /** `CALENDAR:READ` ou `CALENDAR:WRITE` (qui inclut la lecture), séparés par des virgules ou des espaces. */
        fun grantsCalendarRead(scope: String): Boolean = scope.split(',', ' ')
            .map { it.trim().uppercase() }
            .any { it == "CALENDAR:READ" || it == "CALENDAR:WRITE" }

        private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
    }
}
