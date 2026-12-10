package app.fuel

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA du ticket 044 (ADR 007) : cas limites du filet de sécurité et du garde-fou, en complément des tests du dev. */
class BackgroundErrorsQaTest {
    private val reports = CopyOnWriteArrayList<String>()
    private val scope = appScopeOf(BackgroundErrors.handler { name, _ -> reports += name })

    @Test
    fun `many failures at once are all reported and the scope survives`() = runBlocking {
        val jobs = List(200) { index ->
            scope.launch(CoroutineName("tick-$index")) {
                if (index % 2 == 0) error("panne") else throw StackOverflowError()
            }
        }
        jobs.joinAll()

        assertEquals(200, reports.size)
        assertEquals(200, reports.toSet().size)
        assertTrue(scope.isActive)
    }

    @Test
    fun `scope cancelled while a receiver waits - finish once, nothing reported`() = runBlocking {
        val finishes = AtomicInteger()
        val started = CompletableDeferred<Unit>()
        val local = appScopeOf(BackgroundErrors.handler { name, _ -> reports += name })
        val job = local.launchUntilFinished("receiver-qa", finish = { finishes.incrementAndGet() }) {
            started.complete(Unit)
            awaitCancellation()
        }
        started.await()

        local.cancel()
        job.join()

        assertEquals(1, finishes.get())
        assertTrue(reports.isEmpty())
    }

    @Test
    fun `guard - multiline and whitespace forms, named arguments, launchUntilFinished`() {
        val sample = """
            fun f(container: AppContainer) {
                container.appScope
                    .launch { work() }
                container.appScope.launch(start = CoroutineStart.LAZY) { work() }
                container.appScope.launch(context = CoroutineName("ok")) { work() }
                container.appScope.launchUntilFinished("receiver-x", finish = {}) { work() }
            }
        """.trimIndent()

        val violations = BackgroundScopeRules.violations("Sample.kt", sample)

        assertEquals(violations.joinToString("\n"), 2, violations.size)
        assertTrue(violations.all { it.contains("sans CoroutineName") })
        assertFalse(violations.any { it.contains("Sample.kt:5") || it.contains("Sample.kt:6") })
    }
}
