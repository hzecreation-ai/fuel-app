package app.fuel.testing

import app.fuel.BackgroundErrorReporter
import app.fuel.FuelApplication
import java.lang.reflect.Method
import java.util.concurrent.CopyOnWriteArrayList
import org.robolectric.TestLifecycleApplication

/**
 * Signalement **strict** des erreurs de fond (ticket 044, ADR 007, CA10) : chaque erreur est retenue, puis
 * [assertNone] fait échouer le test. Aucune erreur de fond inattendue n'est masquée en CI par le filet de sécurité.
 */
class StrictBackgroundReporter : BackgroundErrorReporter {
    private val errors = CopyOnWriteArrayList<Pair<String, Throwable>>()

    override fun report(name: String, error: Throwable) {
        errors += name to error
    }

    fun size(): Int = errors.size

    /** Erreurs retenues, retirées de la liste : pour un test qui provoque volontairement une erreur de fond. */
    fun drain(): List<Pair<String, Throwable>> = errors.toList().also { errors.removeAll(it.toSet()) }

    fun assertNone() {
        val (name, error) = errors.firstOrNull() ?: return
        throw AssertionError("Erreur de fond inattendue dans « $name » (${errors.size} au total)", error)
    }
}

/**
 * Application des tests Robolectric (`robolectric.properties`) : l'appli réelle, mais le signalement des erreurs de
 * fond est strict ; une erreur survenue pendant un test le fait échouer à la fin (`afterTest`).
 */
class StrictFuelApplication :
    FuelApplication(),
    TestLifecycleApplication {
    val backgroundErrors = StrictBackgroundReporter()

    override fun createBackgroundReporter(): BackgroundErrorReporter = backgroundErrors

    /**
     * Ticket 126 : l'observateur du rappel de départ (collecteur sans fin) n'est pas lancé pour chaque test ; les tests
     * du rappel le lancent eux-mêmes (`DepartureReminders.observe`), et `DepartureObserverStartTest` vérifie que
     * l'appli réelle le lance.
     */
    override fun startDepartureObserver() = Unit

    override fun beforeTest(method: Method) = Unit

    override fun prepareTest(test: Any) = Unit

    override fun afterTest(method: Method) = backgroundErrors.assertNone()
}
