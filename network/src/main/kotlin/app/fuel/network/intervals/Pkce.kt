package app.fuel.network.intervals

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * PKCE S256 (RFC 7636) et `state` de la connexion Intervals.icu (ticket 054, ADR 008 § 1.2).
 *
 * Vérificateur et `state` : [RANDOM_BYTES] octets tirés par [SecureRandom], encodés en base64url sans remplissage,
 * soit 43 caractères de l'alphabet non réservé (`A-Z a-z 0-9 - _`). Défi = `BASE64URL(SHA-256(vérificateur))`.
 */
object Pkce {
    const val RANDOM_BYTES = 32

    /** Longueur d'un vérificateur ou d'un `state` tiré ici : 32 octets en base64url sans remplissage. */
    const val TOKEN_LENGTH = 43

    const val METHOD = "S256"

    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val UNRESERVED = Regex("^[A-Za-z0-9._~-]{43,128}$")

    /** Nouveau vérificateur aléatoire (43 caractères). */
    fun newVerifier(random: SecureRandom = SecureRandom()): String = randomToken(random)

    /** Nouveau `state` aléatoire (43 caractères), indépendant du vérificateur. */
    fun newState(random: SecureRandom = SecureRandom()): String = randomToken(random)

    /** Défi S256 du [verifier]. */
    fun challenge(verifier: String): String =
        encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    /** Vérificateur conforme à la RFC 7636 § 4.1 (43 à 128 caractères non réservés). */
    fun isValidVerifier(text: String): Boolean = UNRESERVED.matches(text)

    /** Comparaison à temps constant (ADR 008 § 1.5 : `state` reçu contre `state` attendu). */
    fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private fun randomToken(random: SecureRandom): String {
        val bytes = ByteArray(RANDOM_BYTES)
        random.nextBytes(bytes)
        return encoder.encodeToString(bytes)
    }
}
