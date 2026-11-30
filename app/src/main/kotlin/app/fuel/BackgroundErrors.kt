package app.fuel

import android.util.Log
import java.util.Collections
import java.util.IdentityHashMap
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
            runSafely { Log.e(TAG, "Signalement impossible pour $name\n${cleanTrace(failure)}") }
        }
    }

    /**
     * Message du journal : nom du traitement et classe de l'exception, **jamais** son message ni aucune donnée de
     * l'utilisateur (clé, coordonnées, contenu de séance).
     */
    fun message(name: String, error: Throwable): String =
        "Traitement de fond en échec : $name (${error.javaClass.name})"

    /**
     * Texte complet journalisé : [message] puis la pile **nettoyée** ([cleanTrace]). BUG-066 : on ne passe jamais
     * l'exception elle-même à `Log`, qui ajouterait `toString()`, donc son message, à chaque niveau de la pile.
     */
    fun logText(name: String, error: Throwable): String = message(name, error) + "\n" + cleanTrace(error)

    /** Journal local (`Log.e`, étiquette [TAG]) : [logText], sans l'exception brute. */
    fun log(name: String, error: Throwable) {
        Log.e(TAG, logText(name, error))
    }

    /**
     * Pile sans aucun message (BUG-066) : pour l'exception, ses causes et ses exceptions supprimées, la classe puis
     * les cadres (`at …`), au plus [MAX_FRAMES] par exception. Les cycles de causes sont coupés.
     */
    fun cleanTrace(error: Throwable): String = buildString {
        val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        fun appendThrowable(throwable: Throwable, prefix: String, indent: String) {
            if (!seen.add(throwable)) {
                append("$indent$prefix[cycle] ${throwable.javaClass.name}\n")
                return
            }
            append("$indent$prefix${throwable.javaClass.name}\n")
            val frames = throwable.stackTrace
            frames.take(MAX_FRAMES).forEach { append("$indent\tat $it\n") }
            if (frames.size > MAX_FRAMES) append("$indent\t… ${frames.size - MAX_FRAMES} de plus\n")
            throwable.suppressed.forEach { appendThrowable(it, "Suppressed: ", "$indent\t") }
            throwable.cause?.let { appendThrowable(it, "Caused by: ", indent) }
        }
        appendThrowable(error, "", "")
    }.trimEnd()

    /** Nombre maximal de cadres journalisés par exception. */
    const val MAX_FRAMES = 40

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
