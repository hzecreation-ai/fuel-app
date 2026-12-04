package app.fuel.data.secrets

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Mode de connexion à Intervals.icu (ADR 008 § 3) : un seul actif à la fois. */
enum class IntervalsAuthMode {
    /** Jeton OAuth (connexion gérée par l'appli, ticket 054). */
    OAUTH,

    /** Clé API personnelle (ADR 004), builds debug seulement depuis le ticket 054. */
    API_KEY
}

/**
 * Identifiants Intervals.icu lus dans le coffre au moment d'un appel. [secret] est la clé API ([mode] `API_KEY`) ou le
 * jeton OAuth ([mode] `OAUTH`, l'athlète est alors toujours `0`, celui du jeton). [toString] masque le secret : il ne
 * doit jamais apparaître dans un journal, un message d'erreur, un état d'écran ou un export (ENF-5).
 */
class IntervalsCredentials(
    val athleteId: String,
    val secret: String,
    val mode: IntervalsAuthMode = IntervalsAuthMode.API_KEY
) {
    override fun toString(): String = "IntervalsCredentials(mode=$mode, athleteId=$athleteId, secret=***)"

    override fun equals(other: Any?): Boolean = other is IntervalsCredentials &&
        other.athleteId == athleteId &&
        other.secret == secret &&
        other.mode == mode

    override fun hashCode(): Int = (31 * athleteId.hashCode() + secret.hashCode()) * 31 + mode.hashCode()

    companion object {
        /** `0` = l'athlète de la clé ou du jeton ; sinon l'identifiant affiché dans Intervals.icu (ex. `i123456`). */
        const val DEFAULT_ATHLETE_ID = "0"
        // Règles de validité de l'identifiant et de la clé : `IntervalsClient.isValidAthleteId` / `isValidApiKey`
        // (`:network`, ticket 083), seul module qui les met dans une requête.
    }
}

/**
 * Ce qui s'affiche d'un compte connecté (aucun secret) : « Connecté à Intervals.icu (*nom*) » en OAuth, identifiant
 * masqué en mode clé API.
 */
data class IntervalsAccountInfo(val mode: IntervalsAuthMode, val athleteId: String, val athleteName: String?)

/**
 * Tentative de connexion OAuth en attente (ADR 008 § 1.2), rangée dans le coffre pour survivre à la mort du processus
 * pendant que l'onglet du navigateur est ouvert. [toString] masque le `state` et le vérificateur.
 */
class IntervalsPendingAuthorization(val state: String, val verifier: String, val createdAtMillis: Long) {
    override fun toString(): String =
        "IntervalsPendingAuthorization(state=***, verifier=***, createdAtMillis=$createdAtMillis)"
}

/**
 * Compte Intervals.icu enregistré dans le coffre (tickets 018 et 054, ADR 008 § 3).
 *
 * @param apiKeyAllowed `false` dans les builds release (ADR 008 § 5) : une clé API trouvée dans le coffre n'y compte pas
 * comme connexion et est effacée à la première lecture ([credentials], [purgeDisallowedApiKey]).
 */
class IntervalsAccountRepository(private val secrets: SecretStore, private val apiKeyAllowed: Boolean = true) {
    /** Mode de la connexion enregistrée (sans déchiffrer), `null` sans connexion. */
    val mode: Flow<IntervalsAuthMode?> = secrets.names.map(::modeOf).distinctUntilChanged()

    /** `true` si un jeton (ou, en debug, une clé) est enregistré, sans le déchiffrer. */
    val connected: Flow<Boolean> = mode.map { it != null }

    /** Le coffre a été réinitialisé (illisible) : il faut se reconnecter. */
    val wasReset: Boolean get() = secrets.wasReset

    private val _rejected = MutableStateFlow(false)

    /**
     * Le jeton OAuth a été refusé (401 ou 403 en lecture, ADR 008 § 4) : plus aucun appel automatique jusqu'à une
     * nouvelle connexion ou un « Tester la connexion » réussi. En mémoire seulement : un redémarrage refait un essai.
     */
    val rejected: StateFlow<Boolean> = _rejected.asStateFlow()

    fun markRejected() {
        _rejected.value = true
    }

    fun clearRejected() {
        _rejected.value = false
    }

    private fun modeOf(names: Set<String>): IntervalsAuthMode? = when {
        KEY_ACCESS_TOKEN in names -> IntervalsAuthMode.OAUTH
        KEY_API_KEY in names && apiKeyAllowed -> IntervalsAuthMode.API_KEY
        else -> null
    }

    suspend fun credentials(): IntervalsCredentials? {
        val storedMode = secrets.get(KEY_AUTH_MODE)?.let { name ->
            IntervalsAuthMode.entries.firstOrNull { it.name == name }
        }
        if (storedMode != IntervalsAuthMode.API_KEY) {
            secrets.get(KEY_ACCESS_TOKEN)?.let { token ->
                return IntervalsCredentials(IntervalsCredentials.DEFAULT_ATHLETE_ID, token, IntervalsAuthMode.OAUTH)
            }
        }
        // Mode absent : clé d'une installation antérieure au ticket 054 (compatibilité des builds de développement).
        val key = secrets.get(KEY_API_KEY) ?: return null
        if (!apiKeyAllowed) {
            purgeDisallowedApiKey()
            return null
        }
        val athlete = secrets.get(KEY_ATHLETE_ID) ?: IntervalsCredentials.DEFAULT_ATHLETE_ID
        return IntervalsCredentials(athlete, key, IntervalsAuthMode.API_KEY)
    }

    /** Compte affiché (mode, identifiant, nom), `null` sans connexion. */
    suspend fun info(): IntervalsAccountInfo? {
        val credentials = credentials() ?: return null
        return when (credentials.mode) {
            IntervalsAuthMode.OAUTH -> IntervalsAccountInfo(
                IntervalsAuthMode.OAUTH,
                secrets.get(KEY_ATHLETE_ID) ?: IntervalsCredentials.DEFAULT_ATHLETE_ID,
                secrets.get(KEY_ATHLETE_NAME)
            )

            IntervalsAuthMode.API_KEY -> IntervalsAccountInfo(IntervalsAuthMode.API_KEY, credentials.athleteId, null)
        }
    }

    /** Jeton OAuth enregistré (pour le révoquer), `null` hors mode OAuth. */
    suspend fun accessToken(): String? = credentials()?.takeIf { it.mode == IntervalsAuthMode.OAUTH }?.secret

    /**
     * Enregistre une clé API (mode `API_KEY`, builds debug) et efface la connexion OAuth : un seul mode actif.
     * Refusé (exception) si la clé n'est pas permise dans ce build.
     */
    suspend fun save(credentials: IntervalsCredentials) {
        check(apiKeyAllowed) { "API key entry is disabled in this build" }
        secrets.putAll(
            values = mapOf(
                KEY_ATHLETE_ID to credentials.athleteId.trim(),
                KEY_API_KEY to credentials.secret.trim(),
                KEY_AUTH_MODE to IntervalsAuthMode.API_KEY.name
            ),
            remove = OAUTH_ENTRIES
        )
        clearRejected()
    }

    /**
     * Enregistre la connexion OAuth (ADR 008 § 1.8) et efface la clé API : un seul mode actif. Une seule écriture du
     * coffre : en cas d'échec, l'ancienne connexion reste intacte.
     */
    suspend fun saveOAuth(accessToken: String, athleteId: String, athleteName: String?, scope: String) {
        val values = buildMap {
            put(KEY_ACCESS_TOKEN, accessToken)
            put(KEY_ATHLETE_ID, athleteId)
            put(KEY_SCOPE, scope)
            put(KEY_AUTH_MODE, IntervalsAuthMode.OAUTH.name)
            athleteName?.let { put(KEY_ATHLETE_NAME, it) }
        }
        val remove = if (athleteName == null) setOf(KEY_API_KEY, KEY_ATHLETE_NAME) else setOf(KEY_API_KEY)
        secrets.putAll(values, remove)
        clearRejected()
    }

    /**
     * Release : efface une clé API trouvée dans le coffre (ADR 008 § 5). Renvoie `true` si une clé a été effacée
     * (l'écran invite alors à se connecter).
     */
    suspend fun purgeDisallowedApiKey(): Boolean {
        if (apiKeyAllowed || KEY_API_KEY !in secrets.names.first()) return false
        // Une connexion OAuth éventuelle garde son identifiant d'athlète et son mode.
        val oauth = KEY_ACCESS_TOKEN in secrets.names.first()
        secrets.putAll(emptyMap(), remove = if (oauth) setOf(KEY_API_KEY) else API_KEY_ENTRIES)
        return true
    }

    /** Range la tentative en attente ; une nouvelle remplace l'ancienne (une seule à la fois). */
    suspend fun savePending(pending: IntervalsPendingAuthorization) {
        val dto = PendingDto(pending.state, pending.verifier, pending.createdAtMillis)
        secrets.put(KEY_PENDING, json.encodeToString(PendingDto.serializer(), dto))
    }

    /** Lit **et consomme** la tentative en attente (ADR 008 § 1.5 : effacée dès le premier retour). */
    suspend fun takePending(): IntervalsPendingAuthorization? {
        val raw = secrets.get(KEY_PENDING) ?: return null
        secrets.remove(KEY_PENDING)
        return try {
            json.decodeFromString(PendingDto.serializer(), raw).let {
                IntervalsPendingAuthorization(it.state, it.verifier, it.createdAtMillis)
            }
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** Une tentative est en attente (sans la lire ni la consommer). */
    suspend fun hasPending(): Boolean = KEY_PENDING in secrets.names.first()

    /** Déconnexion = effacement de toute la connexion (jeton, clé, athlète, droits, tentative en attente). */
    suspend fun disconnect() {
        secrets.putAll(emptyMap(), remove = ALL_ENTRIES)
        clearRejected()
    }

    @Serializable
    private class PendingDto(val state: String, val verifier: String, val createdAtMillis: Long)

    companion object {
        const val KEY_AUTH_MODE = "intervals_auth_mode"
        const val KEY_ACCESS_TOKEN = "intervals_access_token"
        const val KEY_API_KEY = "intervals_api_key"
        const val KEY_ATHLETE_ID = "intervals_athlete_id"
        const val KEY_ATHLETE_NAME = "intervals_athlete_name"
        const val KEY_SCOPE = "intervals_scope"
        const val KEY_PENDING = "intervals_oauth_pending"

        private val OAUTH_ENTRIES = setOf(KEY_ACCESS_TOKEN, KEY_ATHLETE_NAME, KEY_SCOPE)
        private val API_KEY_ENTRIES = setOf(KEY_API_KEY, KEY_ATHLETE_ID, KEY_AUTH_MODE)
        private val ALL_ENTRIES = OAUTH_ENTRIES + API_KEY_ENTRIES + KEY_PENDING

        private val json = Json { ignoreUnknownKeys = true }
    }
}
