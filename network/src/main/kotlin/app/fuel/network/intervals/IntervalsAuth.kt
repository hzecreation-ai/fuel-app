package app.fuel.network.intervals

import java.util.Base64

/**
 * Autorisation d'un appel Intervals.icu (ticket 054, ADR 008 § 3), définie dans `:network` pour ne pas dépendre de
 * `:data` (ticket 083) : l'appli la construit à partir du coffre au moment de l'appel.
 *
 * [toString] masque toujours le secret : une autorisation ne doit apparaître dans aucun journal, message d'erreur,
 * état d'écran ou export (ENF-5, conditions de l'API Intervals.icu § 3.3).
 */
sealed interface IntervalsAuth {
    /** Valeur de l'en-tête `Authorization`. */
    fun headerValue(): String

    /** Le secret a une forme acceptable (sinon : aucune requête, `InvalidRequest`). */
    fun isWellFormed(): Boolean

    /** Clé API personnelle (ADR 004) : HTTP Basic `API_KEY:<clé>`. Builds debug seulement (ADR 008 § 5). */
    class ApiKey(val key: String) : IntervalsAuth {
        override fun headerValue(): String =
            "Basic " + Base64.getEncoder().encodeToString("API_KEY:${key.trim()}".toByteArray(Charsets.UTF_8))

        override fun isWellFormed(): Boolean = IntervalsClient.isValidApiKey(key)

        override fun toString(): String = "IntervalsAuth.ApiKey(***)"

        override fun equals(other: Any?): Boolean = other is ApiKey && other.key == key

        override fun hashCode(): Int = key.hashCode()
    }

    /** Jeton OAuth (ADR 008) : `Authorization: Bearer <jeton>`. */
    class Bearer(val token: String) : IntervalsAuth {
        override fun headerValue(): String = "Bearer ${token.trim()}"

        override fun isWellFormed(): Boolean = isValidAccessToken(token)

        override fun toString(): String = "IntervalsAuth.Bearer(***)"

        override fun equals(other: Any?): Boolean = other is Bearer && other.token == token

        override fun hashCode(): Int = token.hashCode()
    }

    companion object {
        /** Jeton reçu d'Intervals.icu : 8 à 512 caractères sans espace (ADR 008 § 1.7). */
        fun isValidAccessToken(text: String): Boolean = text.length in 8..512 && text.none { it.isWhitespace() }
    }
}
