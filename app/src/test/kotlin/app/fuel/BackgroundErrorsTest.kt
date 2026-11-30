package app.fuel

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 044 (ADR 007) : gestionnaire commun des erreurs de fond et cœur de `runAsync`, sans Android. */
class BackgroundErrorsTest {
    /** Signalement enregistreur (nom du traitement, erreur). */
    private class Recorder : BackgroundErrorReporter {
        val reports = CopyOnWriteArrayList<Pair<String, Throwable>>()

        override fun report(name: String, error: Throwable) {
            reports += name to error
        }
    }

    private val recorder = Recorder()
    private val scope = appScopeOf(BackgroundErrors.handler(recorder))

    @Test
    fun `CA1 - exception and Error are reported, the process survives and appScope keeps working`() = runBlocking {
        scope.launch(CoroutineName("first")) { throw IllegalStateException("panne") }.join()
        scope.launch(CoroutineName("second")) { throw AssertionError("panne") }.join()

        assertEquals(listOf("first", "second"), recorder.reports.map { it.first })
        assertTrue(recorder.reports[0].second is IllegalStateException)
        assertTrue(recorder.reports[1].second is AssertionError)

        var ran = false
        scope.launch(CoroutineName("next")) { ran = true }.join()
        assertTrue(ran)
        assertTrue(scope.isActive)
        assertEquals(2, recorder.reports.size)
    }

    @Test
    fun `CA2 - cancellation is not reported as an error`() = runBlocking {
        scope.launch(CoroutineName("cancelled")) { throw CancellationException("arrêt") }.join()
        val waiting = scope.launch(CoroutineName("waiting")) { awaitCancellation() }
        waiting.cancel()
        waiting.join()

        assertTrue(recorder.reports.isEmpty())
    }

    @Test
    fun `CA3 - full log output has the name, classes and frames, never any exception message (BUG-066)`() {
        val cause = java.io.IOException("fichier /data/clé abc123")
        val error = IllegalArgumentException("clé abc123, 48.85,2.35, 60 g/h", cause)
        error.addSuppressed(IllegalStateException("suppressed 48.85"))

        val output = BackgroundErrors.logText("receiver-taken", error)

        assertTrue(output.startsWith(BackgroundErrors.message("receiver-taken", error)))
        assertTrue(output.contains("java.lang.IllegalArgumentException"))
        assertTrue(output.contains("Suppressed: java.lang.IllegalStateException"))
        assertTrue(output.contains("Caused by: java.io.IOException"))
        assertTrue(output.contains("\tat app.fuel.BackgroundErrorsTest."))
        listOf("abc123", "48.85", "2.35", "60 g/h", "clé", "/data", "suppressed").forEach {
            assertFalse("« $it » journalisé :\n$output", output.contains(it))
        }
    }

    @Test
    fun `clean trace stops on a cause cycle and caps the frames`() {
        val first = IllegalStateException("a")
        val second = IllegalArgumentException("b", first)
        first.initCause(second)
        first.stackTrace = Array(BackgroundErrors.MAX_FRAMES + 5) { StackTraceElement("C", "m", "F.kt", it) }

        val output = BackgroundErrors.cleanTrace(first)

        assertTrue(output.contains("[cycle] java.lang.IllegalStateException"))
        assertTrue(output.contains("… 5 de plus"))
        assertEquals(BackgroundErrors.MAX_FRAMES, output.lines().count { it.contains("at C.m") })
    }

    @Test
    fun `unnamed launch is reported under the scope name, a context without name under a placeholder`() = runBlocking {
        scope.launch { error("panne") }.join()

        BackgroundErrors.handle(Job(), IllegalStateException(), recorder)

        assertEquals(listOf("app", BackgroundErrors.UNNAMED), recorder.reports.map { it.first })
    }

    @Test
    fun `CA4 - the handler never throws, even when the reporter, the log or the debug signal fail`() = runBlocking {
        val broken = BackgroundErrors.reporter(
            debug = true,
            signal = { throw IllegalStateException("toast impossible") },
            log = { _, _ -> throw OutOfMemoryError("journal impossible") }
        )
        broken.report("service-tick", IllegalStateException())

        // Signalement qui lève lui-même : avalé par le gestionnaire (sous JVM pure, même `Log.e` échoue).
        BackgroundErrors.handle(CoroutineName("x"), IllegalStateException()) { _, _ -> throw IllegalStateException() }

        val brokenScope = appScopeOf(BackgroundErrors.handler(broken))
        brokenScope.launch(CoroutineName("x")) { error("panne") }.join()
        var ran = false
        brokenScope.launch(CoroutineName("y")) { ran = true }.join()
        assertTrue(ran)
    }

    @Test
    fun `CA5 - debug logs and signals, release only logs`() {
        val logged = mutableListOf<String>()
        val signaled = mutableListOf<String>()
        val log: (String, Throwable) -> Unit = { name, _ -> logged += name }

        BackgroundErrors.reporter(debug = true, signal = { signaled += it }, log = log)
            .report("open-reschedule", IllegalStateException())
        BackgroundErrors.reporter(debug = false, signal = { signaled += it }, log = log)
            .report("service-restart", IllegalStateException())

        assertEquals(listOf("open-reschedule", "service-restart"), logged)
        assertEquals(listOf("open-reschedule"), signaled)
        assertEquals("Erreur en arrière-plan : open-reschedule", BackgroundErrors.debugText("open-reschedule"))
    }

    private fun runReceiver(block: suspend () -> Unit): Int = runBlocking {
        val finishes = AtomicInteger()
        scope.launchUntilFinished("receiver-test", finish = { finishes.incrementAndGet() }, block = block).join()
        finishes.get()
    }

    @Test
    fun `CA6 - finish is called exactly once on success, exception and Error, errors reach the reporter`() {
        assertEquals(1, runReceiver {})
        assertTrue(recorder.reports.isEmpty())

        assertEquals(1, runReceiver { throw IllegalStateException("panne") })
        assertEquals(1, runReceiver { throw AssertionError("panne") })

        assertEquals(listOf("receiver-test", "receiver-test"), recorder.reports.map { it.first })
        assertTrue(recorder.reports[0].second is IllegalStateException)
        assertTrue(recorder.reports[1].second is AssertionError)
    }

    @Test
    fun `CA6 - finish is called once on cancellation, even before the start, without any report`() = runBlocking {
        val finishes = AtomicInteger()
        val running = scope.launchUntilFinished("receiver-test", finish = { finishes.incrementAndGet() }) {
            awaitCancellation()
        }
        running.cancel()
        running.join()
        assertEquals(1, finishes.get())

        val cancelledScope = CoroutineScope(Job()).apply { cancel() }
        cancelledScope.launchUntilFinished("receiver-test", finish = { finishes.incrementAndGet() }) {
            error("jamais exécuté")
        }.join()
        assertEquals(2, finishes.get())
        assertTrue(recorder.reports.isEmpty())
    }

    @Test
    fun `finish failing is reported once and not called twice`() = runBlocking {
        val finishes = AtomicInteger()
        scope.launchUntilFinished("receiver-test", finish = {
            finishes.incrementAndGet()
            error("finish impossible")
        }) {}.join()

        assertEquals(1, finishes.get())
        assertEquals(1, recorder.reports.size)
    }
}
