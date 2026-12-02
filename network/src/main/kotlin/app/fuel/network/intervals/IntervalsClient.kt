package app.fuel.network.intervals

import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.common.safeGet
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import java.time.LocalDate
import java.util.Base64
import kotlinx.serialization.json.jsonArray

/**
 * Client Intervals.icu (ADR 004) : séances planifiées, clé API personnelle (HTTP Basic `API_KEY:<clé>`).
 *
 * Doc OpenAPI officielle lue le 25/11/2026 (https://intervals.icu/api/v1/docs) :
 * `GET /api/v1/athlete/{id}/events?oldest&newest&category&fields` (dates locales ISO-8601, bornes incluses),
 * réponse = tableau d'`Event` ; `fields` ne renvoie que les champs listés, sans valeurs nulles.
 *
 * La clé ne sort de ce client que dans l'en-tête `Authorization` : aucun journal HTTP n'est installé, les erreurs
 * sont typées sans texte de réponse, et [IntervalsCredentials.toString] la masque (ENF-5).
 */
class IntervalsClient(private val httpClient: HttpClient, private val baseUrl: String = BASE_URL) {
    /** Séances planifiées (entraînements et courses A/B/C) entre [oldest] et [newest] inclus. */
    suspend fun plannedWorkouts(
        credentials: IntervalsCredentials,
        oldest: LocalDate,
        newest: LocalDate
    ): NetworkResult<List<PlannedWorkout>> = events(credentials, oldest, newest, limit = null) { events ->
        events.filter { it.category in CATEGORIES }
            .map(PlannedWorkoutMapper::map)
            .filter { it.id.isNotEmpty() }
            .sortedWith(compareBy(nullsLast()) { it.start })
    }

    /** « Tester la connexion » : même requête, limitée à un événement (valide la clé et l'identifiant athlète). */
    suspend fun testConnection(credentials: IntervalsCredentials, today: LocalDate): NetworkResult<Unit> =
        events(credentials, today, today, limit = 1) { }

    private suspend fun <T> events(
        credentials: IntervalsCredentials,
        oldest: LocalDate,
        newest: LocalDate,
        limit: Int?,
        transform: (List<EventDto>) -> T
    ): NetworkResult<T> {
        val athleteId = credentials.athleteId.trim()
        if (!IntervalsCredentials.isValidAthleteId(athleteId) ||
            !IntervalsCredentials.isValidApiKey(credentials.apiKey)
        ) {
            return NetworkResult.Failure(NetworkError.InvalidRequest)
        }
        return httpClient.safeGet(
            url = "$baseUrl/api/v1/athlete/$athleteId/events",
            block = {
                header(HttpHeaders.Authorization, basicAuth(credentials.apiKey.trim()))
                parameter("oldest", oldest.toString())
                parameter("newest", newest.toString())
                parameter("category", CATEGORIES.joinToString(","))
                parameter("fields", FIELDS)
                limit?.let { parameter("limit", it) }
            }
        ) { body ->
            NetworkResult.Success(
                transform(decodeEvents(body))
            )
        }
    }

    /**
     * Décodage tolérant : un événement illisible est ignoré au lieu de rejeter toute la semaine ; une réponse qui
     * n'est pas un tableau reste une réponse invalide.
     */
    private fun decodeEvents(body: String): List<EventDto> =
        HttpClientFactory.json.parseToJsonElement(body).jsonArray.mapNotNull { element ->
            try {
                HttpClientFactory.json.decodeFromJsonElement(EventDto.serializer(), element)
            } catch (e: IllegalArgumentException) {
                null
            }
        }

    companion object {
        const val BASE_URL = "https://intervals.icu"
        val CATEGORIES = listOf("WORKOUT", "RACE_A", "RACE_B", "RACE_C")
        const val FIELDS = "id,name,category,type,start_date_local,moving_time,icu_intensity,icu_ftp,joules," +
            "icu_training_load,distance,indoor,carbs_per_hour,workout_doc,description"

        /** Nombre de jours affichés : aujourd'hui + 6 (INT-1 CA2). */
        const val DAYS = 7L

        private fun basicAuth(apiKey: String): String =
            "Basic " + Base64.getEncoder().encodeToString("API_KEY:$apiKey".toByteArray(Charsets.UTF_8))
    }
}
