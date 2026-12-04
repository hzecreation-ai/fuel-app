package app.fuel.repository

import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsPendingAuthorization
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.IntervalsAuth
import app.fuel.network.intervals.IntervalsOAuthClient
import app.fuel.network.intervals.IntervalsRedirect
import app.fuel.network.intervals.IntervalsTokenGrant
import app.fuel.network.intervals.Pkce
import app.fuel.runSuspendCatching
import java.security.SecureRandom
import java.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Configuration de la connexion OAuth (ADR 008 § 7) : valeurs de build, jamais dans le coffre.
 *
 * @property clientId identifiant client Intervals.icu (`BuildConfig.INTERVALS_CLIENT_ID`) ; vide = non configurée.
 * @property redirectUri adresse de retour exacte, `${applicationId}:/oauth/intervals`.
 * @property revokePreviousOnReconnect **[LOT 0]** `true` si `disconnect-app` ne révoque que le jeton appelant :
 * l'ancien jeton est alors révoqué après l'enregistrement du nouveau. `false` (par défaut, prudent) s'il révoque toute
 * l'autorisation de l'appli : l'ancien jeton est seulement effacé, sinon le nouveau tomberait aussi (ADR 008 § 4).
 */
data class IntervalsOAuthConfig(
    val clientId: String,
    val redirectUri: String,
    val revokePreviousOnReconnect: Boolean = false
) {
    val configured: Boolean get() = clientId.isNotBlank()

    /** Ne montre jamais l'identifiant client (propre au compte du porteur). */
    override fun toString(): String =
        "IntervalsOAuthConfig(configured=$configured, redirectUri=$redirectUri, revokePrevious=$revokePreviousOnReconnect)"

    companion object {
        const val REDIRECT_PATH = "/oauth/intervals"

        /** Adresse de retour d'un build : schéma privé = `applicationId` (RFC 8252 § 7.1, ADR 008 § 1.C). */
        fun redirectUriFor(applicationId: String): String = "$applicationId:$REDIRECT_PATH"
    }
}

/** Cause d'un échec de connexion, traduite en texte par l'écran (ADR 011 : pas de `R` ici). */
enum class IntervalsAuthFailure {
    /** Refus sur la page d'Intervals.icu (`access_denied`) ou onglet fermé : « Connexion annulée ». */
    CANCELLED,

    /** `state` absent, inconnu ou consommé, tentative trop ancienne, autre erreur, code absent, échange en échec. */
    FAILED,

    /** Le jeton reçu ne permet pas de lire le calendrier : révoqué, rien d'enregistré. */
    INSUFFICIENT_SCOPE,

    /** Le coffre n'a pas pu enregistrer la tentative ou la connexion. */
    SAVE_FAILED,

    /** Aucun identifiant client dans ce build. */
    NOT_CONFIGURED,

    /** Aucun navigateur pour ouvrir la page d'Intervals.icu. */
    NO_BROWSER
}

/** État de la connexion en cours (aucun secret ici : ni code, ni `state`, ni jeton). */
sealed interface IntervalsAuthState {
    data object Idle : IntervalsAuthState

    /** Page d'Intervals.icu ouverte dans le navigateur. */
    data object Awaiting : IntervalsAuthState

    /** Retour reçu, échange du code en cours. */
    data object Exchanging : IntervalsAuthState

    /** Connexion enregistrée. */
    data object Connected : IntervalsAuthState

    data class Failed(val reason: IntervalsAuthFailure) : IntervalsAuthState
}

/** Issue de la révocation du jeton auprès d'Intervals.icu (déconnexion, suppression des données). */
enum class IntervalsRevocation {
    /** Pas de jeton OAuth (clé API ou rien) : rien à révoquer. */
    NOT_NEEDED,

    REVOKED,

    /** Hors ligne, délai de 5 s dépassé, refus : l'athlète peut retirer Kerozen dans Intervals.icu › Réglages › Apps. */
    FAILED
}

/**
 * Connexion à Intervals.icu par OAuth, client public + PKCE, sans secret (ticket 054, ADR 008 § 1 et § 4).
 *
 * - [begin] tire vérificateur et `state`, range la tentative dans le coffre (elle survit à la mort du processus) et
 *   renvoie l'URL à ouvrir ; l'URL n'est jamais gardée dans un état.
 * - [complete] est le **seul** point d'entrée des deux chemins de retour (résultat de l'Auth Tab, filtre d'intent de
 *   `IntervalsRedirectActivity`) ; contrôles dans l'ordre de l'ADR, puis échange du code dans [appScope]
 *   (`intervals-oauth-exchange`), enregistrement, vidage des caches.
 * - [disconnect] et [revokeForWipe] révoquent le jeton (`intervals-revoke`, tentative unique bornée à 5 s), puis la
 *   connexion locale est effacée dans tous les cas (sauf pour la suppression totale, qui efface tout elle-même).
 *
 * Jamais journalisés ni mis dans [state] : code, vérificateur, `state`, jeton, URI de retour.
 */
class IntervalsAuthorizer(
    private val account: IntervalsAccountRepository,
    private val oauth: IntervalsOAuthClient,
    private val config: IntervalsOAuthConfig,
    private val appScope: CoroutineScope,
    private val clock: Clock,
    private val random: SecureRandom = SecureRandom(),
    /** Vide les caches mémoire des séances (022, 025) après une connexion ou une déconnexion. */
    private val onConnectionChanged: suspend () -> Unit = {},
    /** Borne de la révocation (ADR 008 § 4 : 5 s), réduite dans les tests. */
    private val revokeTimeoutMs: Long = REVOKE_TIMEOUT_MS
) {
    private val _state = MutableStateFlow<IntervalsAuthState>(IntervalsAuthState.Idle)
    val state: StateFlow<IntervalsAuthState> = _state.asStateFlow()

    val configured: Boolean get() = config.configured

    /** Un retour à la fois : les deux chemins (Auth Tab et intent) peuvent livrer le même retour. */
    private val mutex = Mutex()

    /** `state` de la dernière connexion réussie : sa seconde livraison est ignorée (rien à afficher de plus). */
    private var lastSucceededState: String? = null

    /**
     * Prépare une tentative et renvoie l'URL d'autorisation à ouvrir, ou `null` (non configurée, coffre en échec :
     * [state] l'indique). Une nouvelle tentative remplace l'ancienne.
     */
    suspend fun begin(): String? {
        if (!config.configured) {
            _state.value = IntervalsAuthState.Failed(IntervalsAuthFailure.NOT_CONFIGURED)
            return null
        }
        val verifier = Pkce.newVerifier(random)
        val requestState = Pkce.newState(random)
        val saved = runSuspendCatching {
            account.savePending(IntervalsPendingAuthorization(requestState, verifier, clock.millis()))
        }
        if (saved.isFailure) {
            _state.value = IntervalsAuthState.Failed(IntervalsAuthFailure.SAVE_FAILED)
            return null
        }
        _state.value = IntervalsAuthState.Awaiting
        return oauth.authorizationUrl(config.clientId, config.redirectUri, requestState, Pkce.challenge(verifier))
    }

    /** Aucun navigateur n'a pu ouvrir la page : la tentative préparée ne servira pas. */
    fun browserUnavailable() {
        _state.value = IntervalsAuthState.Failed(IntervalsAuthFailure.NO_BROWSER)
    }

    /**
     * Onglet fermé sans retour (`RESULT_CANCELED` de l'Auth Tab, ou retour à l'appli pendant l'attente) : « Connexion
     * annulée », **sans** invalider la tentative, car avec un Custom Tab le retour peut encore arriver par l'intent.
     */
    fun cancelled() {
        _state.compareAndSet(IntervalsAuthState.Awaiting, IntervalsAuthState.Failed(IntervalsAuthFailure.CANCELLED))
    }

    /** Retour vers l'adresse de l'appli (deux chemins, même traitement) : contrôle puis échange en arrière-plan. */
    fun complete(uri: String) {
        // Tout de suite : un « onglet fermé » qui arriverait après ne doit plus afficher « Connexion annulée ».
        _state.value = IntervalsAuthState.Exchanging
        appScope.launch(CoroutineName(EXCHANGE_NAME)) {
            mutex.withLock {
                val result = handle(uri)
                // Doublon d'une connexion déjà réussie : on revient à « connecté », sans nouvel échange.
                _state.value = result ?: IntervalsAuthState.Connected
            }
        }
    }

    /** Remet l'état au repos après affichage (écran quitté), sauf pendant un échange. */
    fun acknowledge() {
        val current = _state.value
        if (current is IntervalsAuthState.Failed || current == IntervalsAuthState.Connected) {
            _state.value = IntervalsAuthState.Idle
        }
    }

    /**
     * Déconnexion (ADR 008 § 4) : révocation tentée (≤ 5 s, `intervals-revoke` dans [appScope]), puis effacement local
     * **dans tous les cas** et vidage des caches. Renvoie l'issue de la révocation (texte « Réglages › Apps » si échec).
     */
    suspend fun disconnect(): IntervalsRevocation = inAppScope {
        val revocation = revokeStored()
        runSuspendCatching { account.disconnect() }
        runSuspendCatching { onConnectionChanged() }
        _state.value = IntervalsAuthState.Idle
        revocation
    }

    /** « Supprimer toutes mes données » (017) : révocation seule (≤ 5 s), l'effacement est fait par l'appelant. */
    suspend fun revokeForWipe(): IntervalsRevocation = inAppScope {
        val revocation = revokeStored()
        _state.value = IntervalsAuthState.Idle
        revocation
    }

    /**
     * Lance [block] dans [appScope] (il survit à la fermeture de l'écran) et attend son issue. Pas d'`async` sur la
     * portée de fond (ADR 007) : un `launch` nommé qui complète un résultat ; en cas d'erreur, révocation en échec.
     */
    private suspend fun inAppScope(block: suspend () -> IntervalsRevocation): IntervalsRevocation {
        val done = CompletableDeferred<IntervalsRevocation>()
        appScope.launch(CoroutineName(REVOKE_NAME)) {
            try {
                done.complete(block())
            } finally {
                done.complete(IntervalsRevocation.FAILED)
            }
        }
        return done.await()
    }

    private suspend fun revokeStored(): IntervalsRevocation {
        val token = runSuspendCatching { account.accessToken() }.getOrNull() ?: return IntervalsRevocation.NOT_NEEDED
        return if (revoke(token)) IntervalsRevocation.REVOKED else IntervalsRevocation.FAILED
    }

    /** Tentative unique, bornée à [revokeTimeoutMs]. */
    private suspend fun revoke(token: String): Boolean =
        withTimeoutOrNull(revokeTimeoutMs) { oauth.revoke(IntervalsAuth.Bearer(token)) } is NetworkResult.Success

    /** Traite un retour ; `null` = doublon d'une connexion déjà réussie (rien à refaire). Sous [mutex]. */
    private suspend fun handle(uri: String): IntervalsAuthState? {
        val redirect = IntervalsRedirect.parse(uri, config.redirectUri)
        // Consommée dès le premier retour, réussi ou non (ADR 008 § 1.5).
        val pending = runSuspendCatching { account.takePending() }.getOrNull()
        val received = redirect?.state
        if (received != null && pending == null &&
            lastSucceededState?.let { Pkce.constantTimeEquals(it, received) } == true
        ) {
            return null
        }
        val failure = check(redirect, pending)
        if (failure != null) return IntervalsAuthState.Failed(failure)
        val grant = when (val exchanged = exchange(redirect!!.code!!, pending!!.verifier)) {
            is NetworkResult.Success -> exchanged.value
            is NetworkResult.Failure -> return IntervalsAuthState.Failed(IntervalsAuthFailure.FAILED)
        }
        if (!grant.canReadCalendar) {
            revoke(grant.accessToken)
            return IntervalsAuthState.Failed(IntervalsAuthFailure.INSUFFICIENT_SCOPE)
        }
        return save(grant, pending.state)
    }

    /** Contrôles du retour, dans l'ordre de l'ADR 008 § 1.5 ; `null` si tout est bon. */
    private fun check(redirect: IntervalsRedirect?, pending: IntervalsPendingAuthorization?): IntervalsAuthFailure? {
        val received = redirect?.state
        val age = pending?.let { clock.millis() - it.createdAtMillis }
        return when {
            redirect == null || received == null || pending == null -> IntervalsAuthFailure.FAILED
            !Pkce.constantTimeEquals(received, pending.state) -> IntervalsAuthFailure.FAILED
            age == null || age > PENDING_MAX_AGE_MS || age < -CLOCK_TOLERANCE_MS -> IntervalsAuthFailure.FAILED
            redirect.error == ACCESS_DENIED -> IntervalsAuthFailure.CANCELLED
            redirect.error != null -> IntervalsAuthFailure.FAILED
            redirect.code == null -> IntervalsAuthFailure.FAILED
            !config.configured -> IntervalsAuthFailure.NOT_CONFIGURED
            else -> null
        }
    }

    private suspend fun exchange(code: String, verifier: String): NetworkResult<IntervalsTokenGrant> =
        oauth.exchange(config.clientId, code, verifier, config.redirectUri)

    /** Enregistrement (une seule écriture du coffre), puis sort de l'ancien jeton selon le lot 0 (ADR 008 § 4). */
    private suspend fun save(grant: IntervalsTokenGrant, requestState: String): IntervalsAuthState {
        val previous = runSuspendCatching { account.accessToken() }.getOrNull()
        val saved = runSuspendCatching {
            account.saveOAuth(grant.accessToken, grant.athleteId, grant.athleteName, grant.scope)
        }
        if (saved.isFailure) return IntervalsAuthState.Failed(IntervalsAuthFailure.SAVE_FAILED)
        lastSucceededState = requestState
        runSuspendCatching { onConnectionChanged() }
        if (config.revokePreviousOnReconnect && previous != null && previous != grant.accessToken) {
            revoke(previous)
        }
        return IntervalsAuthState.Connected
    }

    companion object {
        /** Une tentative de plus de 10 minutes est refusée (ADR 008 § 1.5). */
        const val PENDING_MAX_AGE_MS: Long = 10 * 60_000L

        /** Révocation : tentative unique bornée à 5 s (ADR 008 § 4). */
        const val REVOKE_TIMEOUT_MS: Long = 5_000L

        /** Horloge recalée en arrière pendant la tentative : petite tolérance, au-delà la tentative est refusée. */
        private const val CLOCK_TOLERANCE_MS: Long = 60_000L

        const val EXCHANGE_NAME = "intervals-oauth-exchange"
        const val REVOKE_NAME = "intervals-revoke"
        private const val ACCESS_DENIED = "access_denied"
    }
}
