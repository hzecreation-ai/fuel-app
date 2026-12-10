package app.fuel.network.intervals

import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.common.safeGet
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import java.time.LocalDate
import kotlinx.serialization.json.jsonArray

/**
 * Client Intervals.icu (ADR 004) : séances planifiées, avec la clé API personnelle (HTTP Basic `API_KEY:<clé>`,
 * builds debug) ou un jeton OAuth (`Bearer`, ticket 054, ADR 008), selon l'[IntervalsAuth] reçue.
 *
 * Doc OpenAPI officielle lue le 25/11/2026 (https://intervals.icu/api/v1/docs) :
 * `GET /api/v1/athlete/{id}/events?oldest&newest&category&fields` (dates locales ISO-8601, bornes incluses),
 * réponse = tableau d'`Event` ; `fields` ne renvoie que les champs listés, sans valeurs nulles.
 *
 * Le secret ne sort de ce client que dans l'en-tête `Authorization` : aucun journal HTTP n'est installé, les erreurs
 * sont typées sans texte de réponse (ENF-5). Les identifiants sont passés en paramètres (ticket 083 : `:network` ne
 * dépend plus de `:data`, où le coffre les garde).
 */
class IntervalsClient(private val httpClient: HttpClient, private val baseUrl: String = BASE_URL) {
    /** Séances planifiées (entraînements et courses A/B/C) entre [oldest] et [newest] inclus. */
    suspend fun plannedWorkouts(
        athleteId: String,
        auth: IntervalsAuth,
        oldest: LocalDate,
        newest: LocalDate
    ): NetworkResult<List<PlannedWorkout>> = events(athleteId, auth, oldest, newest, limit = null) { events ->
        events.filter { it.category in CATEGORIES }
            .map(PlannedWorkoutMapper::map)
            .filter { it.id.isNotEmpty() }
            .sortedWith(compareBy(nullsLast()) { it.start })
    }

    /** Raccourci clé API (ADR 004) : même chose avec `IntervalsAuth.ApiKey(apiKey)`. */
    suspend fun plannedWorkouts(
        athleteId: String,
        apiKey: String,
        oldest: LocalDate,
        newest: LocalDate
    ): NetworkResult<List<PlannedWorkout>> = plannedWorkouts(athleteId, IntervalsAuth.ApiKey(apiKey), oldest, newest)

    /** « Tester la connexion » : même requête, limitée à un événement (valide l'autorisation et l'athlète). */
    suspend fun testConnection(athleteId: String, auth: IntervalsAuth, today: LocalDate): NetworkResult<Unit> =
        events(athleteId, auth, today, today, limit = 1) { }

    /** Raccourci clé API de [testConnection]. */
    suspend fun testConnection(athleteId: String, apiKey: String, today: LocalDate): NetworkResult<Unit> =
        testConnection(athleteId, IntervalsAuth.ApiKey(apiKey), today)

    private suspend fun <T> events(
        athleteId: String,
        auth: IntervalsAuth,
        oldest: LocalDate,
        newest: LocalDate,
        limit: Int?,
        transform: (List<EventDto>) -> T
    ): NetworkResult<T> {
        val athlete = athleteId.trim()
        if (!isValidAthleteId(athlete) || !auth.isWellFormed()) {
            return NetworkResult.Failure(NetworkError.InvalidRequest)
        }
        return httpClient.safeGet(
            url = "$baseUrl/api/v1/athlete/$athlete/events",
            block = {
                header(HttpHeaders.Authorization, auth.headerValue())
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

        private val ATHLETE_ID = Regex("^(0|i?[0-9]{1,12})$")

        /**
         * Identifiant d'athlète : `0` (l'athlète de la clé) ou l'identifiant affiché dans Intervals.icu (ex.
         * `i123456`). Rien d'autre n'entre dans le chemin de l'URL.
         */
        fun isValidAthleteId(text: String): Boolean = ATHLETE_ID.matches(text.trim())

        /** Clé API : caractères imprimables sans espace, longueur raisonnable. */
        fun isValidApiKey(text: String): Boolean =
            text.trim().length in 8..200 && text.trim().none { it.isWhitespace() }
    }
}
