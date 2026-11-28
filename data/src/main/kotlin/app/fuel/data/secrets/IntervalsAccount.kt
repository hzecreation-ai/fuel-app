package app.fuel.data.secrets

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Identifiants Intervals.icu (ADR 004). [toString] masque la clé : elle ne doit jamais apparaître dans un journal,
 * un message d'erreur, un état d'écran ou un export (ENF-5).
 */
class IntervalsCredentials(val athleteId: String, val apiKey: String) {
    override fun toString(): String = "IntervalsCredentials(athleteId=$athleteId, apiKey=***)"

    override fun equals(other: Any?): Boolean =
        other is IntervalsCredentials && other.athleteId == athleteId && other.apiKey == apiKey

    override fun hashCode(): Int = 31 * athleteId.hashCode() + apiKey.hashCode()

    companion object {
        /** `0` = l'athlète de la clé ; sinon l'identifiant affiché dans Intervals.icu (ex. `i123456`). */
        const val DEFAULT_ATHLETE_ID = "0"
        private val ATHLETE_ID = Regex("^(0|i?[0-9]{1,12})$")

        fun isValidAthleteId(text: String): Boolean = ATHLETE_ID.matches(text.trim())

        /** Clé API : caractères imprimables sans espace, longueur raisonnable. */
        fun isValidApiKey(text: String): Boolean =
            text.trim().length in 8..200 && text.trim().none { it.isWhitespace() }
    }
}

/** Compte Intervals.icu enregistré dans le coffre (ticket 018). */
class IntervalsAccountRepository(private val secrets: SecretStore) {
    /** `true` si une clé est enregistrée (sans la déchiffrer). */
    val connected: Flow<Boolean> = secrets.names.map { KEY_API_KEY in it }

    /** Le coffre a été réinitialisé (illisible) : la clé doit être ressaisie. */
    val wasReset: Boolean get() = secrets.wasReset

    suspend fun credentials(): IntervalsCredentials? {
        val key = secrets.get(KEY_API_KEY) ?: return null
        val athlete = secrets.get(KEY_ATHLETE_ID) ?: IntervalsCredentials.DEFAULT_ATHLETE_ID
        return IntervalsCredentials(athlete, key)
    }

    suspend fun save(credentials: IntervalsCredentials) {
        secrets.put(KEY_ATHLETE_ID, credentials.athleteId.trim())
        secrets.put(KEY_API_KEY, credentials.apiKey.trim())
    }

    /** Déconnexion = suppression de la clé et de l'identifiant. */
    suspend fun disconnect() {
        secrets.remove(KEY_API_KEY)
        secrets.remove(KEY_ATHLETE_ID)
    }

    private companion object {
        const val KEY_API_KEY = "intervals_api_key"
        const val KEY_ATHLETE_ID = "intervals_athlete_id"
    }
}
