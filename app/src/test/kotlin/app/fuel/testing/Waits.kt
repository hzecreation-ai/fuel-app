package app.fuel.testing

import android.os.Looper
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import java.util.concurrent.locks.LockSupport
import kotlinx.coroutines.runBlocking
import org.robolectric.shadows.ShadowLooper

/**
 * Aide d'attente commune des tests (ticket 090) : remplace les `waitFor` / `await` / `awaitUntil` recopiés dans chaque
 * fichier, dont beaucoup bouclaient sur `Thread.sleep(10)` avec des délais différents.
 *
 * Pourquoi une scrutation : l'état attendu est produit sur d'autres fils (exécuteurs de Room, `Dispatchers.Default`),
 * sans point d'accroche commun. La scrutation est faite **ici seulement**, au pas de [POLL_NANOS] (1 ms au lieu de
 * 10 à 20 ms), et fait tourner le fil principal de Robolectric entre deux essais quand le test tourne dessus.
 *
 * Le délai [WAIT_TIMEOUT_MS] est large pour les machines de CI partagées : il ne coûte que si le test échoue.
 */
const val WAIT_TIMEOUT_MS: Long = 10_000L

/** Pas de la scrutation : 1 ms. */
private const val POLL_NANOS: Long = 1_000_000L

private const val NANOS_PER_MILLI: Long = 1_000_000L

/**
 * Attend que [block] rende une valeur non nulle et la renvoie. [block] peut appeler des fonctions `suspend` (lecture
 * d'un dépôt) ; il est relancé jusqu'au délai [timeoutMillis], au-delà duquel le test échoue avec [what].
 * [between] est appelé avant chaque essai : par défaut, il fait tourner le fil principal de Robolectric.
 */
fun <T : Any> awaitValue(
    what: String = "valeur attendue",
    timeoutMillis: Long = WAIT_TIMEOUT_MS,
    between: () -> Unit = mainLooperIdler(),
    block: suspend () -> T?
): T = poll(what, timeoutMillis, between) { runBlocking { block() } }

/** Attend que [condition] soit vraie (voir [awaitValue]). */
fun awaitCondition(
    what: String = "condition attendue",
    timeoutMillis: Long = WAIT_TIMEOUT_MS,
    between: () -> Unit = mainLooperIdler(),
    condition: suspend () -> Boolean
) {
    awaitValue(what, timeoutMillis, between) { if (condition()) Unit else null }
}

/**
 * Vérifie que [condition] **reste** vraie pendant [durationMillis] (par exemple : un calcul annulé ne rend aucun
 * résultat). Remplace les `Thread.sleep(100)` suivis d'une assertion : la condition est contrôlée pendant toute la
 * fenêtre, pas seulement à la fin. [between] comme pour [awaitValue].
 */
fun assertHoldsFor(
    what: String,
    durationMillis: Long = 100L,
    between: () -> Unit = mainLooperIdler(),
    condition: suspend () -> Boolean
) {
    val end = System.nanoTime() + durationMillis * NANOS_PER_MILLI
    while (true) {
        between()
        if (!runBlocking { condition() }) throw AssertionError("$what : condition fausse avant $durationMillis ms")
        if (System.nanoTime() - end >= 0) return
        LockSupport.parkNanos(POLL_NANOS)
    }
}

/** Attend qu'un nœud porte le texte [value] (en partie si [substring]), délai commun [WAIT_TIMEOUT_MS]. */
fun ComposeTestRule.waitForText(value: String, substring: Boolean = false, timeoutMillis: Long = WAIT_TIMEOUT_MS) =
    waitUntil(timeoutMillis) { onAllNodesWithText(value, substring = substring).fetchSemanticsNodes().isNotEmpty() }

/** Attend qu'aucun nœud ne porte plus le texte [value]. */
fun ComposeTestRule.waitForNoText(value: String, timeoutMillis: Long = WAIT_TIMEOUT_MS) =
    waitUntil(timeoutMillis) { onAllNodesWithText(value).fetchSemanticsNodes().isEmpty() }

/** `waitUntil` de Compose avec le délai commun [WAIT_TIMEOUT_MS]. */
fun ComposeTestRule.waitFor(timeoutMillis: Long = WAIT_TIMEOUT_MS, condition: () -> Boolean) =
    waitUntil(timeoutMillis, condition)

/**
 * Attend [condition] en laissant Compose et le fil principal se stabiliser entre deux essais : pour un travail posté
 * sur le fil principal depuis un autre fil (portée de l'appli), que `waitUntil` ne fait pas toujours avancer.
 */
fun ComposeTestRule.awaitOnMainLooper(
    what: String = "condition attendue",
    timeoutMillis: Long = WAIT_TIMEOUT_MS,
    condition: () -> Boolean
) {
    poll(what, timeoutMillis, idle = { waitForIdle() }) { if (condition()) Unit else null }
}

private fun <T : Any> poll(what: String, timeoutMillis: Long, idle: () -> Unit, block: () -> T?): T {
    val deadline = System.nanoTime() + timeoutMillis * NANOS_PER_MILLI
    while (true) {
        idle()
        block()?.let { return it }
        if (System.nanoTime() - deadline >= 0) throw AssertionError("$what : non atteinte après $timeoutMillis ms")
        LockSupport.parkNanos(POLL_NANOS)
    }
}

/**
 * Action par défaut entre deux essais. Sous Robolectric, le test tourne sur le fil principal : on y exécute les tâches postées (sinon elles n'avancent
 * jamais pendant l'attente). Hors Robolectric (tests JVM purs), `Looper` n'est pas disponible : rien à faire.
 */
fun mainLooperIdler(): () -> Unit {
    val onMainLooper = runCatching {
        Looper.getMainLooper() != null && Looper.myLooper() == Looper.getMainLooper()
    }.getOrDefault(false)
    return if (onMainLooper) {
        { ShadowLooper.idleMainLooper() }
    } else {
        {}
    }
}
