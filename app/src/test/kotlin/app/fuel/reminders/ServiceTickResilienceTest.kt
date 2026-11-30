package app.fuel.reminders

import app.fuel.BackgroundErrorReporter
import app.fuel.BackgroundErrors
import app.fuel.appScopeOf
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Ticket 044, CA7 : la minuterie du mode dégradé lance chaque tick sur `appScope` sous le nom `service-tick`. Si
 * `fireDue()` échoue à un tick, l'erreur est signalée et le tick suivant s'exécute quand même.
 */
class ServiceTickResilienceTest {
    @Test
    fun `a failing tick is reported and the next tick still runs`() = runBlocking {
        val reports = CopyOnWriteArrayList<String>()
        val scope = appScopeOf(BackgroundErrors.handler(BackgroundErrorReporter { name, _ -> reports += name }))
        val calls = AtomicInteger()
        // Contrôleur dont la première exécution échoue (base verrouillée, par exemple).
        val fireDue: suspend () -> Unit = { if (calls.incrementAndGet() == 1) error("base verrouillée") }

        repeat(3) { scope.launch(CoroutineName(LiveSessionService.TICK_NAME)) { fireDue() }.join() }

        assertEquals(3, calls.get())
        assertEquals(listOf("service-tick"), reports)
    }
}
