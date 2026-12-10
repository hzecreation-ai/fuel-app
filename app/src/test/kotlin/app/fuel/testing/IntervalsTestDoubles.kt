package app.fuel.testing

import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.data.secrets.SecretStore
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.intervals.IntervalsClient
import app.fuel.repository.IntervalsPlannedWorkoutSource
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow

/** Coffre en mémoire (le chiffrement réel est testé dans `:data`). */
class MemorySecretStore : SecretStore {
    val values = MutableStateFlow<Map<String, String>>(emptyMap())
    override val names = MutableStateFlow<Set<String>>(emptySet())
    override val wasReset = false

    override suspend fun get(name: String) = values.value[name]

    override suspend fun put(name: String, value: String) {
        values.value = values.value + (name to value)
        names.value = values.value.keys
    }

    override suspend fun remove(name: String) {
        values.value = values.value - name
        names.value = values.value.keys
    }

    /** Une seule émission, comme le vrai coffre (une écriture du DataStore). */
    override suspend fun putAll(values: Map<String, String>, remove: Set<String>) {
        this.values.value = this.values.value + values - remove
        names.value = this.values.value.keys
    }

    override suspend fun clear() {
        values.value = emptyMap()
        names.value = emptySet()
    }
}

/**
 * Source Intervals.icu **réelle** (compte du coffre + [IntervalsClient]) sur un `MockEngine` : aucun appel réseau,
 * aucune vraie clé ([FAKE_KEY] est inventée pour le test).
 */
class MockIntervals(
    clock: Clock,
    var handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { json(WEEK_JSON) }
) {
    val store = MemorySecretStore()
    val account = IntervalsAccountRepository(store)
    val requests = mutableListOf<HttpRequestData>()
    private val client = IntervalsClient(
        HttpClientFactory.create(
            MockEngine { request ->
                requests += request
                handler(request)
            }
        )
    )
    val source = IntervalsPlannedWorkoutSource(account, client, clock)

    suspend fun connect() = account.save(IntervalsCredentials("0", FAKE_KEY))

    /** Ticket 054 : connexion OAuth (jeton inventé), mêmes appels avec `Authorization: Bearer`. */
    suspend fun connectOAuth() = account.saveOAuth(FAKE_TOKEN, "i424242", "Alex Martin", "CALENDAR:READ")

    companion object {
        const val FAKE_KEY = "testkey-022-not-real"
        const val FAKE_TOKEN = "token-054-not-real-0123"

        fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

        /**
         * Semaine construite d'après le schéma `Event` (champs `fields`, nulls omis), anonymisée, `icu_intensity`
         * en pourcentage (D5) : vélo complet demain, course A sans durée, entraînement vélo complet aujourd'hui,
         * natation sans intensité (à compléter ; reconnue depuis le 084-h), note (ignorée).
         */
        val WEEK_JSON = """
            [
              {"id": 92000002, "name": "Trail des Monts", "category": "RACE_A", "type": "TrailRun",
               "start_date_local": "2026-11-29T08:00:00", "distance": 30000},
              {"id": 92000001, "name": "Sortie longue Z2", "category": "WORKOUT", "type": "Ride",
               "start_date_local": "2026-11-26T09:30:00", "moving_time": 9000, "icu_intensity": 72.0,
               "icu_ftp": 250, "joules": 1620000},
              {"id": 92000003, "name": "Seuil 3 x 12 min", "category": "WORKOUT", "type": "Ride",
               "start_date_local": "2026-11-25T18:00:00", "moving_time": 4500, "icu_intensity": 85.0,
               "icu_ftp": 250},
              {"id": 92000004, "name": "Natation technique", "category": "WORKOUT", "type": "Swim",
               "start_date_local": "2026-11-27T12:15:00", "moving_time": 1800},
              {"id": 92000005, "name": "Note", "category": "NOTE", "start_date_local": "2026-11-27T00:00:00"}
            ]
        """.trimIndent()
    }
}
