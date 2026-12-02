package app.fuel

import kotlinx.coroutines.CancellationException

/**
 * Équivalent de `runCatching` pour du code `suspend` (ADR 007, décision 6, ticket 088) : l'annulation de la
 * coroutine ([CancellationException]) est **relancée**, jamais avalée ; seules les [Exception] sont rattrapées
 * (une `Error` remonte). `runCatching` nu autour d'un appel `suspend` est interdit (`BackgroundScopeGuardTest`).
 *
 * `inline` : [block] peut appeler des fonctions `suspend` quand l'appelant l'est.
 */
inline fun <T> runSuspendCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
