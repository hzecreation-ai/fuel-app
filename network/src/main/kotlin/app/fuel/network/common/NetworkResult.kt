package app.fuel.network.common

/**
 * Résultat typé d'un appel réseau : les clients de `:network` ne lèvent jamais d'exception vers l'appelant
 * (hors annulation de coroutine). L'interface décide quoi afficher (saisie manuelle, message…).
 */
sealed interface NetworkResult<out T> {
    data class Success<out T>(val value: T) : NetworkResult<T>

    data class Failure(val error: NetworkError) : NetworkResult<Nothing>
}

/** Causes d'échec communes aux clients HTTP (architecture §4, `common/`). */
sealed interface NetworkError {
    /** Pas de connexion, hôte injoignable, coupure pendant l'échange. */
    data object NoNetwork : NetworkError

    /** Délai de connexion, de lecture ou de requête dépassé. */
    data object Timeout : NetworkError

    /** 401 / 403 : clé absente ou refusée (Intervals.icu, ticket 018). */
    data object Unauthorized : NetworkError

    /** 429 : quota du service dépassé ; [retryAfterSeconds] = en-tête `Retry-After` s'il est lisible. */
    data class RateLimited(val retryAfterSeconds: Long? = null) : NetworkError

    /** Autre statut HTTP hors 2xx (4xx/5xx). */
    data class Http(val status: Int) : NetworkError

    /** Corps illisible ou incohérent (JSON invalide, champs manquants, tailles différentes…). */
    data object InvalidResponse : NetworkError

    /** Le service a répondu, mais sans donnée pour la demande (ex. heure hors de l'horizon de prévision). */
    data object NoData : NetworkError

    /** Paramètres refusés avant tout appel (ex. coordonnées hors bornes). */
    data object InvalidRequest : NetworkError

    /** Erreur inattendue du moteur HTTP (non classée ci-dessus). */
    data object Unexpected : NetworkError
}
