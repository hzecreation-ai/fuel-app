package app.fuel

import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Signalement d'une erreur imprévue d'un traitement de fond (ADR 007) : [name] est le `CoroutineName` du traitement.
 * Injecté dans [AppContainer] : journal (release), journal et message court (debug), signalement strict (tests).
 */
fun interface BackgroundErrorReporter {
    fun report(name: String, error: Throwable)
}

/**
 * Filet de sécurité des traitements de fond (ticket 044, ADR 007) : gestionnaire commun de `appScope`, hérité par
 * chaque `appScope.launch`. Une exception non rattrapée y est signalée au lieu de tuer le processus, ce qui est
 * critique pendant une séance (R4). Aucun service externe : le journal reste local (ENF-3).
 */
object BackgroundErrors {
    /** Étiquette du journal local : `adb logcat -s FuelBackground`. */
    const val TAG = "FuelBackground"

    /** Nom affiché pour un lancement sans `CoroutineName` (interdit par le garde-fou, mais possible). */
    const val UNNAMED = "sans-nom"

    /**
     * Gestionnaire commun : ignore l'annulation, lit le nom de la coroutine et transmet au [reporter]. Il ne lève
     * jamais d'exception lui-même, sinon il ferait planter l'appli à son tour.
     */
    fun handler(reporter: BackgroundErrorReporter): CoroutineExceptionHandler =
        CoroutineExceptionHandler { context, error -> handle(context, error, reporter) }

    internal fun handle(context: CoroutineContext, error: Throwable, reporter: BackgroundErrorReporter) {
        if (error is CancellationException) return
        val name = context[CoroutineName]?.name ?: UNNAMED
        try {
            reporter.report(name, error)
        } catch (failure: Throwable) {
            // Le signalement lui-même a échoué : on n'a plus rien de sûr à faire, surtout ne rien relancer.
            runSafely { Log.e(TAG, "Signalement impossible pour $name", failure) }
        }
    }

    /**
     * Message du journal : nom du traitement et classe de l'exception, **jamais** son message ni aucune donnée de
     * l'utilisateur (clé, coordonnées, contenu de séance). La pile suit, dans le journal local seulement.
     */
    fun message(name: String, error: Throwable): String =
        "Traitement de fond en échec : $name (${error.javaClass.name})"

    /** Journal local (`Log.e`, étiquette [TAG]) avec la pile. */
    fun log(name: String, error: Throwable) {
        Log.e(TAG, message(name, error), error)
    }

    /**
     * Signalement de l'appli : journal toujours ; avec [debug], en plus, [signal] (message court visible, sans
     * plantage, décision P1 du porteur). Chaque étape est protégée : un message impossible n'empêche pas le journal.
     */
    fun reporter(
        debug: Boolean,
        signal: (String) -> Unit,
        log: (String, Throwable) -> Unit = ::log
    ): BackgroundErrorReporter = BackgroundErrorReporter { name, error ->
        runSafely { log(name, error) }
        if (debug) runSafely { signal(name) }
    }

    /** Texte du message de debug (non traduit, jamais affiché en release). */
    fun debugText(name: String): String = "Erreur en arrière-plan : $name"

    private inline fun runSafely(block: () -> Unit) {
        try {
            block()
        } catch (ignored: Throwable) {
            // Volontairement ignoré : le filet de sécurité ne doit jamais devenir une cause de plantage.
        }
    }
}

/**
 * Lance [block] sous le nom [name] et appelle [finish] **exactement une fois**, quelle que soit l'issue : succès,
 * exception, `Error`, annulation, y compris une annulation avant même le démarrage. L'erreur éventuelle remonte
 * ensuite au gestionnaire commun de la portée (ADR 007). Cœur de `runAsync` des récepteurs, testable sans Android.
 */
internal fun CoroutineScope.launchUntilFinished(name: String, finish: () -> Unit, block: suspend () -> Unit): Job {
    val finished = AtomicBoolean(false)
    val finishOnce = { if (finished.compareAndSet(false, true)) finish() }
    val job = launch(CoroutineName(name)) {
        try {
            block()
        } finally {
            finishOnce()
        }
    }
    // Annulée avant d'avoir démarré : le bloc `finally` n'a jamais tourné.
    job.invokeOnCompletion { finishOnce() }
    return job
}
